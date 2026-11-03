package de.verschwiegener.mvr.xchange;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import de.verschwiegener.mvr.MvrException;

/**
 * Takes part in MVR-xchange as a station: finds the other stations of the group, offers own versions of an MVR
 * file (commits), receives their offers and downloads files on request. Without dependencies: mDNS, TCP and
 * WebSocket are done with the JDK.
 *
 * <pre>
 * MvrExchange exchange = MvrExchange.start(ExchangeConfig.tcp("FOH", uuid, "ZeusLightingX", "default"),
 * 		fileUuid -&gt; Files.newInputStream(fileOf(fileUuid)), new ExchangeListener() {
 * 			public void commitReceived(Station from, Commit commit) { ... }
 * 		});
 * exchange.commit(Commit.of(UUID.randomUUID(), uuid, "Rig.mvr", "New truss", Files.size(rig)));
 * Path file = exchange.request(commit.fileUuid(), (data, size) -&gt; { Files.copy(data, target); return target; });
 * exchange.close();
 * </pre>
 *
 * The exchange owns its threads and stops them in {@link #close()}. All methods are thread safe. Files go as
 * streams in both directions and are never held in memory.
 */
public final class MvrExchange implements AutoCloseable {

	private final ExchangeConfig config;
	private final FileProvider files;
	private final ExchangeListener listener;
	/**
	 * Delivers the events one after another
	 */
	private final ExecutorService events = Executors
			.newSingleThreadExecutor(Thread.ofVirtual().name("mvrx-events").factory());
	private final Map<UUID, Station> stations = new ConcurrentHashMap<>();
	private final Map<UUID, Commit> received = new ConcurrentHashMap<>();
	private final List<Commit> own = new CopyOnWriteArrayList<>();
	private Transport transport;
	private volatile boolean closed;

	private MvrExchange(ExchangeConfig config, FileProvider files, ExchangeListener listener) {
		this.config = Objects.requireNonNull(config, "config");
		this.files = Objects.requireNonNull(files, "files");
		this.listener = Objects.requireNonNull(listener, "listener");
	}

	/**
	 * Joins the network: in TCP mode starts the own server and mDNS and joins the stations found, in WebSocket
	 * mode connects to the server
	 *
	 * @param files    Delivers the own files when another station requests them
	 * @param listener Called on a thread of the library, must not block
	 * @throws IOException if the server port, mDNS or the WebSocket server can not be opened
	 */
	public static MvrExchange start(ExchangeConfig config, FileProvider files, ExchangeListener listener)
			throws IOException {
		MvrExchange exchange = new MvrExchange(config, files, listener);
		exchange.transport = config.mode() == ExchangeConfig.Mode.TCP ? new TcpMode(exchange)
				: new WebSocketMode(exchange);
		try {
			exchange.transport.start();
		} catch (IOException | RuntimeException e) {
			exchange.close();
			throw e;
		}
		return exchange;
	}

	public ExchangeConfig config() {
		return config;
	}

	/**
	 * @return The stations of the group this station knows, sorted by name
	 */
	public List<Station> stations() {
		return stations.values().stream().sorted(Comparator.comparing(Station::name)).toList();
	}

	/**
	 * @return The own commits, oldest first
	 */
	public List<Commit> commits() {
		return List.copyOf(own);
	}

	/**
	 * @return The commits other stations offered
	 */
	public List<Commit> received() {
		return List.copyOf(received.values());
	}

	/**
	 * Offers a new version of the own file. The file must be available through the {@link FileProvider} from now
	 * on. The stations are told in the background, a station that can not be reached is reported as problem.
	 *
	 * @throws IllegalArgumentException if the commit is not of this station
	 */
	public void commit(Commit commit) {
		if (!commit.station().equals(config.stationUuid()))
			throw new IllegalArgumentException("Commit belongs to another station");
		requireOpen();
		own.add(commit);
		transport.announce(commit);
	}

	/**
	 * Downloads a file another station offered. Blocks until the file is received, call it on a thread of your
	 * own.
	 *
	 * @param fileUuid {@link Commit#fileUuid()} of a received commit
	 * @return What the receiver returned
	 * @throws MvrException if no station offered the file or the station refuses it
	 * @throws IOException  if the transfer fails
	 */
	public <T> T request(UUID fileUuid, FileReceiver<T> receiver) throws IOException {
		Commit commit = received.get(fileUuid);
		if (commit == null)
			throw new MvrException("No station offers the file " + fileUuid);
		Station from = stations.getOrDefault(commit.station(), new Station(commit.station(), "", "", null));
		return transport.request(from, fileUuid, commit.fileSize(), receiver);
	}

	/**
	 * Stops: leaves the group, says goodbye on mDNS and ends all threads
	 */
	@Override
	public void close() {
		if (closed)
			return;
		closed = true;
		if (transport != null)
			transport.close();
		events.shutdown();
		try {
			events.awaitTermination(1, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	boolean isClosed() {
		return closed;
	}

	private void requireOpen() {
		if (closed)
			throw new IllegalStateException("MVR-xchange is closed");
	}

	// ----- used by the transports -----

	boolean isKnown(UUID station) {
		return stations.containsKey(station);
	}

	/**
	 * Answers JOIN, LEAVE, COMMIT and NEW_SESSION_HOST. REQUEST is answered by the transport, it sends a file.
	 *
	 * @param address Server of the sending station if known (TCP mode)
	 * @return The answer, null if there is none
	 */
	Map<String, Object> handle(Map<String, Object> message, InetSocketAddress address) {
		String type = Messages.type(message);
		switch (type) {
		case Messages.JOIN -> {
			stationJoined(message, address);
			return Messages.joinReturn(config, own);
		}
		case Messages.LEAVE -> {
			UUID station = Objects.requireNonNullElse(Messages.uuid(message, "FromStationUUID"),
					Objects.requireNonNullElse(Messages.uuid(message, "StationUUID"), new UUID(0, 0)));
			stationGone(station);
			return Messages.ok(Messages.LEAVE_RET, true, "");
		}
		case Messages.COMMIT -> {
			Commit commit = Messages.parseCommit(message, null);
			if (commit == null)
				return Messages.ok(Messages.COMMIT_RET, false, "Commit without FileUUID or StationUUID");
			Station station = stations.computeIfAbsent(commit.station(), uuid -> {
				Station unknown = new Station(uuid, "", "", null);
				fire(() -> listener.stationJoined(unknown));
				return unknown;
			});
			commitReceived(station, commit);
			return Messages.ok(Messages.COMMIT_RET, true, "");
		}
		case Messages.NEW_SESSION_HOST -> {
			return Messages.ok(Messages.NEW_SESSION_HOST_RET, false, "Not supported");
		}
		default -> {
			return null;
		}
		}
	}

	/**
	 * A station joined us, or answered our JOIN with JOIN_RET
	 */
	void stationJoined(Map<String, Object> message, InetSocketAddress address) {
		UUID uuid = Messages.uuid(message, "StationUUID");
		if (uuid == null || uuid.equals(config.stationUuid()))
			return;
		Station previous = stations.get(uuid);
		Station station = new Station(uuid, Messages.text(message, "StationName"), Messages.text(message, "Provider"),
				address != null ? address : previous != null ? previous.address() : null);
		stations.put(uuid, station);
		if (previous == null)
			fire(() -> listener.stationJoined(station));
		for (Commit commit : Messages.parseCommits(message, uuid))
			commitReceived(station, commit);
	}

	/**
	 * mDNS saw the station at this address
	 */
	void stationSeen(UUID uuid, String name, InetSocketAddress address) {
		stations.computeIfPresent(uuid, (id, station) -> new Station(id,
				station.name().isEmpty() ? name : station.name(), station.provider(), address));
	}

	void stationGone(UUID uuid) {
		Station station = stations.remove(uuid);
		if (station != null)
			fire(() -> listener.stationLeft(station));
	}

	private void commitReceived(Station station, Commit commit) {
		if (!commit.isFor(config.stationUuid()))
			return;
		if (received.put(commit.fileUuid(), commit) == null)
			fire(() -> listener.commitReceived(station, commit));
	}

	/**
	 * @param fileUuid Null for the newest own commit, some programs request it like that
	 * @return Null if there is no such own commit
	 */
	Commit ownCommit(UUID fileUuid) {
		if (fileUuid == null)
			return own.isEmpty() ? null : own.get(own.size() - 1);
		return own.stream().filter(commit -> commit.fileUuid().equals(fileUuid)).findFirst().orElse(null);
	}

	/**
	 * @return Null if the provider no longer has the file
	 */
	InputStream open(Commit commit) throws IOException {
		return files.open(commit.fileUuid());
	}

	void problem(String message) {
		if (!closed)
			fire(() -> listener.problem(message));
	}

	private void fire(Runnable event) {
		try {
			events.execute(() -> {
				try {
					event.run();
				} catch (RuntimeException e) {
					// a broken listener must not stop the events
				}
			});
		} catch (java.util.concurrent.RejectedExecutionException e) {
			// closed
		}
	}

}
