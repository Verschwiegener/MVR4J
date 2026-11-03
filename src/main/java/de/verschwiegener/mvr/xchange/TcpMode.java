package de.verschwiegener.mvr.xchange;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import de.verschwiegener.mvr.MvrException;

/**
 * TCP mode: every station runs a server and announces it by mDNS. A message is one connection: connect, send the
 * request, read the answer, close. A requested file comes back as packet of type 1.
 */
final class TcpMode implements Transport {

	private static final int CONNECT_TIMEOUT_MS = 3000;
	private static final int READ_TIMEOUT_MS = 15_000;
	private static final long PEER_RETRY_MS = 5000;

	private final MvrExchange exchange;
	private final ExchangeConfig config;
	/**
	 * Servers mDNS found, by station
	 */
	private final Map<UUID, InetSocketAddress> discovered = new ConcurrentHashMap<>();
	/**
	 * Stations being joined right now, so a station mDNS reports twice is joined once
	 */
	private final Map<UUID, Boolean> joining = new ConcurrentHashMap<>();
	/**
	 * Stations whose join failed, with the time, tried again after {@link #JOIN_RETRY_MS} and reported once
	 */
	private final Map<UUID, Long> failed = new ConcurrentHashMap<>();
	private static final long JOIN_RETRY_MS = 30_000;
	private final List<Thread> threads = new ArrayList<>();
	private ServerSocket server;
	private MdnsDiscovery mdns;

	TcpMode(MvrExchange exchange) {
		this.exchange = exchange;
		this.config = exchange.config();
	}

	@Override
	public void start() throws IOException {
		server = new ServerSocket();
		server.setReuseAddress(true);
		server.bind(new InetSocketAddress(config.networkInterface(), config.port()));
		threads.add(Thread.ofVirtual().name("mvrx-tcp-accept").start(this::accept));
		if (config.discovery()) {
			NetworkInterface networkInterface = MdnsDiscovery.pickInterface(config.networkInterface());
			Inet4Address address = MdnsDiscovery.ipv4(networkInterface);
			if (address == null)
				throw new MvrException(networkInterface.getName() + " has no IPv4 address for mDNS");
			MdnsDiscovery.Advertisement advertisement = new MdnsDiscovery.Advertisement(config.group(),
					hostName(), server.getLocalPort(),
					Map.of("StationName", config.stationName(), "StationUUID", Messages.uuid(config.stationUuid())),
					address);
			mdns = MdnsDiscovery.start(networkInterface, advertisement, config.stationUuid(),
					new MdnsDiscovery.Listener() {
						@Override
						public void found(MdnsDiscovery.Found station) {
							discoveredStation(station);
						}

						@Override
						public void lost(UUID station) {
							discovered.remove(station);
							exchange.stationGone(station);
						}
					});
		}
		for (InetSocketAddress peer : config.peers())
			threads.add(Thread.ofVirtual().name("mvrx-tcp-peer").start(() -> joinPeer(peer)));
	}

	/**
	 * @return The port of the own server
	 */
	int port() {
		return server.getLocalPort();
	}

	/**
	 * Unique per station: name and the start of the uuid, only characters host names allow
	 */
	private String hostName() {
		String name = config.stationName().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]+", "-")
				.replaceAll("^-+|-+$", "");
		if (name.isEmpty())
			name = "station";
		if (name.length() > 40)
			name = name.substring(0, 40);
		return name + "-" + config.stationUuid().toString().substring(0, 8) + ".local";
	}

	private void discoveredStation(MdnsDiscovery.Found station) {
		if (!station.group().equalsIgnoreCase(config.group()) || exchange.isClosed())
			return;
		discovered.put(station.station(), station.address());
		if (exchange.isKnown(station.station())) {
			exchange.stationSeen(station.station(), station.name(), station.address());
			return;
		}
		Long failedAt = failed.get(station.station());
		if (failedAt != null && System.currentTimeMillis() - failedAt < JOIN_RETRY_MS)
			return;
		if (joining.putIfAbsent(station.station(), Boolean.TRUE) != null)
			return;
		Thread.ofVirtual().name("mvrx-tcp-join").start(() -> {
			try {
				join(station.address());
				failed.remove(station.station());
			} catch (IOException e) {
				if (failed.put(station.station(), System.currentTimeMillis()) == null)
					exchange.problem("Station " + station.name() + " at " + station.address()
							+ " can not be joined: " + e.getMessage());
			} finally {
				joining.remove(station.station());
			}
		});
	}

	/**
	 * Configured stations are tried until they answer, they may start later than this one
	 */
	private void joinPeer(InetSocketAddress peer) {
		while (!exchange.isClosed()) {
			try {
				join(peer);
				return;
			} catch (IOException e) {
				sleep(PEER_RETRY_MS);
			}
		}
	}

	private void join(InetSocketAddress address) throws IOException {
		Map<String, Object> answer = send(address, Messages.join(config, exchange.commits()));
		if (!Messages.JOIN_RET.equals(Messages.type(answer)))
			throw new MvrException("Unexpected answer " + Messages.type(answer));
		if (!Messages.ok(answer))
			throw new MvrException("Join refused: " + Messages.text(answer, "Message"));
		exchange.stationJoined(answer, address);
	}

	@Override
	public void announce(Commit commit) {
		for (Station station : exchange.stations()) {
			if (station.address() == null || !commit.isFor(station.uuid()))
				continue;
			Thread.ofVirtual().name("mvrx-tcp-commit").start(() -> {
				try {
					Map<String, Object> answer = send(station.address(), Messages.commit(commit));
					if (!Messages.ok(answer))
						exchange.problem(station.name() + " refused the commit: " + Messages.text(answer, "Message"));
				} catch (IOException e) {
					exchange.problem("Commit can not be sent to " + station.name() + ": " + e.getMessage());
				}
			});
		}
	}

	@Override
	public <T> T request(Station from, UUID fileUuid, long size, FileReceiver<T> receiver) throws IOException {
		InetSocketAddress address = from.address() != null ? from.address() : discovered.get(from.uuid());
		if (address == null)
			throw new MvrException("Address of station " + from.name() + " is not known");
		try (Socket socket = connect(address)) {
			OutputStream out = new BufferedOutputStream(socket.getOutputStream());
			DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
			Packet.writeJson(out, Messages.request(fileUuid, List.of(from.uuid())));
			Packet.Header header = Packet.readHeader(in);
			if (header == null)
				throw new MvrException(from.name() + " closed the connection without an answer");
			if (header.type() == Packet.TYPE_JSON) {
				Map<String, Object> answer = Packet.readJson(in, header);
				throw new MvrException(from.name() + " does not deliver the file: " + Messages.text(answer, "Message"));
			}
			return receiver.receive(new Limited(in, header.length()), header.length());
		}
	}

	/**
	 * One message, one connection
	 */
	private Map<String, Object> send(InetSocketAddress address, Map<String, Object> message) throws IOException {
		try (Socket socket = connect(address)) {
			OutputStream out = new BufferedOutputStream(socket.getOutputStream());
			DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
			Packet.writeJson(out, message);
			Packet.Header header = Packet.readHeader(in);
			if (header == null)
				throw new MvrException("Connection closed without an answer");
			if (header.type() != Packet.TYPE_JSON)
				throw new MvrException("Unexpected file as answer");
			return Packet.readJson(in, header);
		}
	}

	private static Socket connect(InetSocketAddress address) throws IOException {
		Socket socket = new Socket();
		try {
			socket.connect(address, CONNECT_TIMEOUT_MS);
			socket.setSoTimeout(READ_TIMEOUT_MS);
			return socket;
		} catch (IOException e) {
			socket.close();
			throw e;
		}
	}

	private void accept() {
		while (!server.isClosed()) {
			try {
				Socket socket = server.accept();
				Thread.ofVirtual().name("mvrx-tcp-connection").start(() -> serve(socket));
			} catch (IOException e) {
				if (!server.isClosed())
					sleep(100);
			}
		}
	}

	/**
	 * Answers every message of the connection until the other side closes it
	 */
	private void serve(Socket socket) {
		try (socket) {
			socket.setSoTimeout(60_000);
			DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
			OutputStream out = new BufferedOutputStream(socket.getOutputStream());
			Packet.Header header;
			while ((header = Packet.readHeader(in)) != null) {
				if (header.type() != Packet.TYPE_JSON) {
					Packet.skip(in, header.length());
					continue;
				}
				Map<String, Object> message = Packet.readJson(in, header);
				if (Messages.REQUEST.equals(Messages.type(message))) {
					deliver(message, out);
					continue;
				}
				UUID station = Messages.uuid(message, "StationUUID");
				Map<String, Object> answer = exchange.handle(message, addressOf(station, socket.getInetAddress()));
				if (answer != null)
					Packet.writeJson(out, answer);
			}
		} catch (IOException e) {
			// the other side went away, nothing to answer
		}
	}

	/**
	 * The server of a station that sent a message: from mDNS, or a configured peer at the same address. The
	 * connection itself comes from a random port.
	 */
	private InetSocketAddress addressOf(UUID station, java.net.InetAddress from) {
		InetSocketAddress found = station == null ? null : discovered.get(station);
		if (found != null)
			return found;
		return config.peers().stream().filter(peer -> from.equals(peer.getAddress())).findFirst().orElse(null);
	}

	private void deliver(Map<String, Object> request, OutputStream out) throws IOException {
		Commit commit = exchange.ownCommit(Messages.uuid(request, "FileUUID"));
		InputStream content = commit == null ? null : exchange.open(commit);
		if (content == null) {
			Packet.writeJson(out, Messages.ok(Messages.REQUEST_RET, false, "File is not available"));
			return;
		}
		try (content) {
			Packet.writeFile(out, commit.fileSize(), content);
		}
	}

	@Override
	public void close() {
		List<Thread> leaving = new ArrayList<>();
		for (Station station : exchange.stations()) {
			if (station.address() != null)
				leaving.add(Thread.ofVirtual().start(() -> {
					try {
						send(station.address(), Messages.leave(config.stationUuid()));
					} catch (IOException e) {
						// gone already
					}
				}));
		}
		for (Thread thread : leaving)
			join(thread, CONNECT_TIMEOUT_MS + 1000);
		if (mdns != null)
			mdns.close();
		if (server != null) {
			try {
				server.close();
			} catch (IOException e) {
				// closing anyway
			}
		}
		for (Thread thread : threads)
			join(thread, 1000);
	}

	private static void join(Thread thread, long millis) {
		try {
			thread.join(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * The payload of one packet, closing it leaves the socket to its owner
	 */
	private static final class Limited extends FilterInputStream {

		private long left;

		Limited(InputStream in, long length) {
			super(in);
			this.left = length;
		}

		@Override
		public int read() throws IOException {
			if (left <= 0)
				return -1;
			int b = super.read();
			if (b >= 0)
				left--;
			return b;
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			if (left <= 0)
				return -1;
			int n = super.read(buffer, offset, (int) Math.min(length, left));
			if (n > 0)
				left -= n;
			return n;
		}

		@Override
		public long skip(long n) throws IOException {
			long skipped = super.skip(Math.min(n, left));
			left -= skipped;
			return skipped;
		}

		@Override
		public int available() throws IOException {
			return (int) Math.min(super.available(), left);
		}

		@Override
		public void close() {
		}

		@Override
		public boolean markSupported() {
			return false;
		}
	}

}
