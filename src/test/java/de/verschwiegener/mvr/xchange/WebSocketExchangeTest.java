package de.verschwiegener.mvr.xchange;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import de.verschwiegener.mvr.MvrException;

/**
 * Two stations behind a server that passes the messages on
 */
class WebSocketExchangeTest {

	private TestRelay relay;
	private MvrExchange first;
	private MvrExchange second;

	@BeforeEach
	void setUp() throws IOException {
		relay = new TestRelay();
	}

	@AfterEach
	void tearDown() throws IOException {
		if (first != null)
			first.close();
		if (second != null)
			second.close();
		relay.close();
	}

	@Test
	void stationsMeetThroughTheServer() throws IOException {
		// larger than one chunk, the file comes in several binary frames
		byte[] rig = new byte[300_000];
		new Random(1).nextBytes(rig);
		UUID firstUuid = UUID.randomUUID();
		UUID file = UUID.randomUUID();
		TcpExchangeTest.Recorder events = new TcpExchangeTest.Recorder();
		first = MvrExchange.start(ExchangeConfig.webSocket("First", firstUuid, "Test", relay.uri()),
				uuid -> uuid.equals(file) ? new ByteArrayInputStream(rig) : null, new TcpExchangeTest.Recorder());
		second = MvrExchange.start(ExchangeConfig.webSocket("Second", UUID.randomUUID(), "Test", relay.uri()),
				uuid -> null, events);

		// the join of the second station reaches the first one, its answer comes back
		TcpExchangeTest.await(() -> second.stations().size() == 1 && first.stations().size() == 1,
				"Stations did not meet");
		assertEquals("First", second.stations().get(0).name());

		first.commit(Commit.of(file, firstUuid, "Rig.mvr", "Through the server", rig.length));
		TcpExchangeTest.await(() -> events.commits.size() == 1, "Commit did not arrive");

		assertArrayEquals(rig, second.request(file, (data, size) -> data.readAllBytes()));
		assertArrayEquals(rig, second.request(file, (data, size) -> data.readAllBytes()), "second download");
	}

	@Test
	void refusedRequestFails() throws IOException {
		UUID firstUuid = UUID.randomUUID();
		UUID file = UUID.randomUUID();
		TcpExchangeTest.Recorder events = new TcpExchangeTest.Recorder();
		first = MvrExchange.start(ExchangeConfig.webSocket("First", firstUuid, "Test", relay.uri()), uuid -> null,
				new TcpExchangeTest.Recorder());
		second = MvrExchange.start(ExchangeConfig.webSocket("Second", UUID.randomUUID(), "Test", relay.uri()),
				uuid -> null, events);
		TcpExchangeTest.await(() -> first.stations().size() == 1, "Stations did not meet");
		first.commit(Commit.of(file, firstUuid, "Rig.mvr", "", 100));
		TcpExchangeTest.await(() -> events.commits.size() == 1, "Commit did not arrive");

		assertThrows(MvrException.class, () -> second.request(file, (data, size) -> data.readAllBytes()));
	}

	@Test
	void unreachableServerFailsAtStart() {
		assertThrows(MvrException.class, () -> MvrExchange.start(
				ExchangeConfig.webSocket("First", UUID.randomUUID(), "Test", URI.create("ws://127.0.0.1:1/x")),
				uuid -> null, new TcpExchangeTest.Recorder()));
	}

}
