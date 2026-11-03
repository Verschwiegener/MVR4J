package de.verschwiegener.mvr.xchange;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A minimal WebSocket server for the tests: passes every text and binary message of a client on to all other
 * clients, like an MVR-xchange server in WebSocket mode
 */
final class TestRelay implements AutoCloseable {

	private static final String MAGIC = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

	private final ServerSocket server;
	private final List<Client> clients = new CopyOnWriteArrayList<>();

	TestRelay() throws IOException {
		server = new ServerSocket();
		server.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
		Thread.ofVirtual().start(this::accept);
	}

	URI uri() {
		return URI.create("ws://127.0.0.1:" + server.getLocalPort() + "/mvrxchange");
	}

	private void accept() {
		while (!server.isClosed()) {
			try {
				Socket socket = server.accept();
				Thread.ofVirtual().start(() -> serve(socket));
			} catch (IOException e) {
				return;
			}
		}
	}

	private void serve(Socket socket) {
		Client client = null;
		try (socket) {
			DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
			OutputStream out = socket.getOutputStream();
			String key = null;
			String line;
			while (!(line = readLine(in)).isEmpty()) {
				if (line.toLowerCase(Locale.ROOT).startsWith("sec-websocket-key:"))
					key = line.substring(line.indexOf(':') + 1).strip();
			}
			String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
					.digest((key + MAGIC).getBytes(StandardCharsets.ISO_8859_1)));
			out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
					+ "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
			out.flush();
			client = new Client(out);
			clients.add(client);
			ByteArrayOutputStream message = new ByteArrayOutputStream();
			int messageType = 0;
			while (true) {
				int first = in.readUnsignedByte();
				int second = in.readUnsignedByte();
				boolean fin = (first & 0x80) != 0;
				int opcode = first & 0x0f;
				long length = second & 0x7f;
				if (length == 126)
					length = in.readUnsignedShort();
				else if (length == 127)
					length = in.readLong();
				byte[] mask = new byte[4];
				if ((second & 0x80) != 0)
					in.readFully(mask);
				byte[] payload = new byte[(int) length];
				in.readFully(payload);
				for (int i = 0; i < payload.length; i++)
					payload[i] ^= mask[i % 4];
				if (opcode == 8) {
					client.send(8, new byte[0]);
					return;
				}
				if (opcode == 9) {
					client.send(10, payload);
					continue;
				}
				if (opcode == 1 || opcode == 2)
					messageType = opcode;
				if (opcode == 0 || opcode == 1 || opcode == 2) {
					message.write(payload);
					if (fin) {
						byte[] complete = message.toByteArray();
						message.reset();
						for (Client other : clients) {
							if (other != client)
								other.send(messageType, complete);
						}
					}
				}
			}
		} catch (Exception e) {
			// client gone
		} finally {
			if (client != null)
				clients.remove(client);
		}
	}

	private static String readLine(InputStream in) throws IOException {
		StringBuilder line = new StringBuilder();
		int c;
		while ((c = in.read()) >= 0 && c != '\n') {
			if (c != '\r')
				line.append((char) c);
		}
		return line.toString();
	}

	@Override
	public void close() throws IOException {
		server.close();
	}

	private static final class Client {

		private final OutputStream out;

		Client(OutputStream out) {
			this.out = out;
		}

		synchronized void send(int opcode, byte[] payload) throws IOException {
			out.write(0x80 | opcode);
			if (payload.length < 126) {
				out.write(payload.length);
			} else if (payload.length < 65536) {
				out.write(126);
				out.write(payload.length >>> 8);
				out.write(payload.length & 0xff);
			} else {
				out.write(127);
				for (int i = 7; i >= 0; i--)
					out.write((int) ((long) payload.length >>> (8 * i)) & 0xff);
			}
			out.write(payload);
			out.flush();
		}
	}

}
