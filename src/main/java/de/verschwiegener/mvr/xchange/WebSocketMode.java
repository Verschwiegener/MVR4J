package de.verschwiegener.mvr.xchange;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import de.verschwiegener.mvr.MvrException;

/**
 * WebSocket mode: all stations connect to one server, which passes the messages on. Messages are text frames with
 * the JSON, a file is sent as binary message. Uses the WebSocket client of the JDK.
 * <p>
 * Binary messages carry no id, so only one download runs at a time.
 */
final class WebSocketMode implements Transport, WebSocket.Listener {

	private static final int CHUNK = 64 * 1024;
	private static final long SEND_TIMEOUT_S = 30;
	private static final long RECEIVE_TIMEOUT_S = 30;

	private final MvrExchange exchange;
	private final ExchangeConfig config;
	/**
	 * Handles the messages, the listener of the JDK must not block
	 */
	private final ExecutorService worker = Executors
			.newSingleThreadExecutor(Thread.ofVirtual().name("mvrx-ws-worker").factory());
	private final Object sending = new Object();
	private final Object downloading = new Object();
	private final StringBuilder text = new StringBuilder();
	private WebSocket socket;
	private volatile Download download;

	WebSocketMode(MvrExchange exchange) {
		this.exchange = exchange;
		this.config = exchange.config();
	}

	@Override
	public void start() throws IOException {
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
		try {
			socket = client.newWebSocketBuilder().buildAsync(config.server(), this).get(10, TimeUnit.SECONDS);
		} catch (ExecutionException e) {
			throw new MvrException("MVR-xchange server " + config.server() + " can not be reached: "
					+ e.getCause().getMessage(), e.getCause());
		} catch (TimeoutException e) {
			throw new MvrException("MVR-xchange server " + config.server() + " does not answer", e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new MvrException("Interrupted while connecting", e);
		}
		sendText(Messages.join(config, exchange.commits()));
	}

	@Override
	public void onOpen(WebSocket webSocket) {
		webSocket.request(1);
	}

	@Override
	public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
		text.append(data);
		if (last) {
			String json = text.toString();
			text.setLength(0);
			worker.execute(() -> handle(json));
		}
		webSocket.request(1);
		return null;
	}

	@Override
	public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
		byte[] bytes = new byte[data.remaining()];
		data.get(bytes);
		Download current = download;
		if (current == null)
			webSocket.request(1); // nobody asked for it
		else
			current.chunk(bytes); // the download asks for more when it took the chunk
		return null;
	}

	@Override
	public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
		if (!exchange.isClosed())
			exchange.problem("MVR-xchange server closed the connection: " + statusCode + " " + reason);
		Download current = download;
		if (current != null)
			current.fail("Connection closed");
		return null;
	}

	@Override
	public void onError(WebSocket webSocket, Throwable error) {
		exchange.problem("MVR-xchange connection failed: " + error.getMessage());
		Download current = download;
		if (current != null)
			current.fail(String.valueOf(error.getMessage()));
	}

	private void handle(String json) {
		Map<String, Object> message;
		try {
			message = Json.parseObject(json);
		} catch (IllegalArgumentException e) {
			exchange.problem("Broken message from the server: " + e.getMessage());
			return;
		}
		try {
			switch (Messages.type(message)) {
			case Messages.JOIN_RET -> {
				if (Messages.ok(message))
					exchange.stationJoined(message, null);
				else
					exchange.problem("Server refused to join: " + Messages.text(message, "Message"));
			}
			case Messages.REQUEST -> deliver(message);
			case Messages.REQUEST_RET -> {
				Download current = download;
				if (current != null && !Messages.ok(message))
					current.fail(Messages.text(message, "Message"));
			}
			case Messages.COMMIT_RET, Messages.LEAVE_RET, Messages.NEW_SESSION_HOST_RET -> {
				if (!Messages.ok(message))
					exchange.problem(Messages.type(message) + ": " + Messages.text(message, "Message"));
			}
			default -> {
				Map<String, Object> answer = exchange.handle(message, null);
				if (answer != null)
					sendText(answer);
			}
			}
		} catch (IOException e) {
			exchange.problem("MVR-xchange message can not be answered: " + e.getMessage());
		}
	}

	private void deliver(Map<String, Object> request) throws IOException {
		Commit commit = exchange.ownCommit(Messages.uuid(request, "FileUUID"));
		InputStream content = commit == null ? null : exchange.open(commit);
		if (content == null) {
			sendText(Messages.ok(Messages.REQUEST_RET, false, "File is not available"));
			return;
		}
		try (content) {
			synchronized (sending) {
				byte[] buffer = new byte[CHUNK];
				long left = commit.fileSize();
				do {
					int n = left == 0 ? 0 : content.read(buffer, 0, (int) Math.min(buffer.length, left));
					if (n < 0)
						throw new MvrException("File ended before its announced size");
					left -= n;
					await(socket.sendBinary(ByteBuffer.wrap(buffer, 0, n), left == 0));
				} while (left > 0);
			}
		}
	}

	@Override
	public void announce(Commit commit) {
		worker.execute(() -> {
			try {
				sendText(Messages.commit(commit));
			} catch (IOException e) {
				exchange.problem("Commit can not be sent: " + e.getMessage());
			}
		});
	}

	@Override
	public <T> T request(Station from, UUID fileUuid, long size, FileReceiver<T> receiver) throws IOException {
		synchronized (downloading) {
			Download current = new Download(size);
			download = current;
			try {
				sendText(Messages.request(fileUuid, List.of(from.uuid())));
				return receiver.receive(current, size);
			} finally {
				download = null;
			}
		}
	}

	private void sendText(Map<String, Object> message) throws IOException {
		synchronized (sending) {
			await(socket.sendText(Json.write(message), true));
		}
	}

	private static void await(java.util.concurrent.CompletableFuture<WebSocket> sent) throws IOException {
		try {
			sent.get(SEND_TIMEOUT_S, TimeUnit.SECONDS);
		} catch (ExecutionException e) {
			throw new MvrException("Sending failed: " + e.getCause().getMessage(), e.getCause());
		} catch (TimeoutException e) {
			throw new MvrException("Sending timed out", e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new MvrException("Interrupted while sending", e);
		}
	}

	@Override
	public void close() {
		if (socket != null) {
			try {
				sendText(Messages.leave(config.stationUuid()));
				socket.sendClose(WebSocket.NORMAL_CLOSURE, "").get(1, TimeUnit.SECONDS);
			} catch (IOException | ExecutionException | TimeoutException e) {
				// leaving anyway
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			socket.abort();
		}
		worker.shutdownNow();
	}

	/**
	 * The binary messages of one requested file as stream. Asks the socket for the next message when a chunk is
	 * taken, so a slow receiver slows the transfer instead of filling the memory.
	 */
	private final class Download extends InputStream {

		private final LinkedBlockingQueue<Object> chunks = new LinkedBlockingQueue<>();
		private long left;
		private byte[] current = new byte[0];
		private int position;

		Download(long size) {
			this.left = size;
		}

		void chunk(byte[] bytes) {
			chunks.add(bytes);
		}

		void fail(String message) {
			chunks.add(new MvrException("Download failed: " + message));
		}

		@Override
		public int read() throws IOException {
			byte[] one = new byte[1];
			return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			if (left <= 0)
				return -1;
			while (position >= current.length) {
				Object next;
				try {
					next = chunks.poll(RECEIVE_TIMEOUT_S, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					throw new MvrException("Interrupted while downloading", e);
				}
				if (next == null)
					throw new MvrException("Download timed out, " + left + " bytes missing");
				if (next instanceof MvrException failure)
					throw failure;
				current = (byte[]) next;
				position = 0;
				socket.request(1);
			}
			int n = (int) Math.min(Math.min(length, current.length - position), left);
			System.arraycopy(current, position, buffer, offset, n);
			position += n;
			left -= n;
			return n;
		}
	}

}
