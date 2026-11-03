package de.verschwiegener.mvr.xchange;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import de.verschwiegener.mvr.MvrException;

/**
 * Two stations on localhost that know each other's port, without mDNS
 */
class TcpExchangeTest {

	static final byte[] RIG = "MVR content".getBytes();

	private MvrExchange first;
	private MvrExchange second;

	@AfterEach
	void tearDown() {
		if (first != null)
			first.close();
		if (second != null)
			second.close();
	}

	static int freePort() throws IOException {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		}
	}

	static void await(BooleanSupplier condition, String message) {
		long end = System.currentTimeMillis() + 10_000;
		while (!condition.getAsBoolean()) {
			if (System.currentTimeMillis() > end)
				throw new AssertionError(message);
			try {
				Thread.sleep(20);
			} catch (InterruptedException e) {
				throw new AssertionError(e);
			}
		}
	}

	private static ExchangeConfig config(String name, UUID uuid, int port, int peer) {
		InetAddress loopback = InetAddress.getLoopbackAddress();
		return ExchangeConfig.tcp(name, uuid, "Test", "default").withDiscovery(false).withNetworkInterface(loopback)
				.withPort(port).withPeers(List.of(new InetSocketAddress(loopback, peer)));
	}

	@Test
	void stationsJoinOfferAndDeliverFiles() throws IOException {
		UUID firstUuid = UUID.randomUUID();
		UUID secondUuid = UUID.randomUUID();
		int firstPort = freePort();
		int secondPort = freePort();
		Recorder secondEvents = new Recorder();
		Map<UUID, byte[]> files = new ConcurrentHashMap<>();
		first = MvrExchange.start(config("First", firstUuid, firstPort, secondPort),
				uuid -> files.containsKey(uuid) ? new ByteArrayInputStream(files.get(uuid)) : null, new Recorder());
		second = MvrExchange.start(config("Second", secondUuid, secondPort, firstPort), uuid -> null, secondEvents);

		await(() -> first.stations().size() == 1 && second.stations().size() == 1, "Stations did not join");
		Station seen = second.stations().get(0);
		assertEquals("First", seen.name());
		assertEquals("Test", seen.provider());
		assertEquals(firstPort, seen.address().getPort());

		UUID file = UUID.randomUUID();
		files.put(file, RIG);
		first.commit(Commit.of(file, firstUuid, "Rig.mvr", "New truss", RIG.length));
		await(() -> !secondEvents.commits.isEmpty(), "Commit did not arrive");
		Commit received = secondEvents.commits.get(0);
		assertEquals("New truss", received.comment());
		assertEquals("Rig.mvr", received.fileName());
		assertEquals(RIG.length, received.fileSize());

		byte[] content = second.request(file, (data, size) -> data.readAllBytes());
		assertArrayEquals(RIG, content);
	}

	@Test
	void stationThatJoinsLaterGetsTheOffers() throws IOException {
		UUID firstUuid = UUID.randomUUID();
		int firstPort = freePort();
		int secondPort = freePort();
		UUID file = UUID.randomUUID();
		first = MvrExchange.start(config("First", firstUuid, firstPort, secondPort),
				uuid -> new ByteArrayInputStream(RIG), new Recorder());
		first.commit(Commit.of(file, firstUuid, "Rig.mvr", "Before", RIG.length));

		Recorder events = new Recorder();
		second = MvrExchange.start(config("Second", UUID.randomUUID(), secondPort, firstPort), uuid -> null, events);

		await(() -> events.commits.size() == 1, "Offers of the join answer missing");
		assertEquals(file, events.commits.get(0).fileUuid());
	}

	@Test
	void unavailableFilesAreRefused() throws IOException {
		UUID firstUuid = UUID.randomUUID();
		int firstPort = freePort();
		int secondPort = freePort();
		UUID file = UUID.randomUUID();
		first = MvrExchange.start(config("First", firstUuid, firstPort, secondPort), uuid -> null, new Recorder());
		Recorder events = new Recorder();
		second = MvrExchange.start(config("Second", UUID.randomUUID(), secondPort, firstPort), uuid -> null, events);
		first.commit(Commit.of(file, firstUuid, "Rig.mvr", "Gone", 10));
		await(() -> events.commits.size() == 1, "Commit did not arrive");

		MvrException refused = assertThrows(MvrException.class, () -> second.request(file, (data, size) -> null));
		assertTrue(refused.getMessage().contains("does not deliver"), refused.getMessage());
		assertThrows(MvrException.class, () -> second.request(UUID.randomUUID(), (data, size) -> null));
	}

	@Test
	void closingLeavesTheGroup() throws IOException {
		int firstPort = freePort();
		int secondPort = freePort();
		Recorder events = new Recorder();
		first = MvrExchange.start(config("First", UUID.randomUUID(), firstPort, secondPort), uuid -> null,
				new Recorder());
		second = MvrExchange.start(config("Second", UUID.randomUUID(), secondPort, firstPort), uuid -> null, events);
		await(() -> second.stations().size() == 1, "Stations did not join");

		first.close();

		await(() -> second.stations().isEmpty() && events.left.size() == 1, "Leave did not arrive");
	}

	@Test
	void commitsOfOtherStationsAreRefused() throws IOException {
		first = MvrExchange.start(config("First", UUID.randomUUID(), freePort(), freePort()), uuid -> null,
				new Recorder());
		assertThrows(IllegalArgumentException.class,
				() -> first.commit(Commit.of(UUID.randomUUID(), UUID.randomUUID(), "x.mvr", "", 1)));
	}

	static final class Recorder implements ExchangeListener {

		final List<Commit> commits = new java.util.concurrent.CopyOnWriteArrayList<>();
		final List<Station> left = new java.util.concurrent.CopyOnWriteArrayList<>();

		@Override
		public void commitReceived(Station from, Commit commit) {
			commits.add(commit);
		}

		@Override
		public void stationLeft(Station station) {
			left.add(station);
		}
	}

}
