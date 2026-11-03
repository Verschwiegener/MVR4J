package de.verschwiegener.mvr.xchange;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Two stations that find each other by mDNS on the real network interface. Needs multicast, so it only runs with
 * {@code -Dmvrx.mdns=true}.
 */
class MdnsExchangeTest {

	private MvrExchange first;
	private MvrExchange second;

	@AfterEach
	void tearDown() {
		if (first != null)
			first.close();
		if (second != null)
			second.close();
	}

	@Test
	void stationsFindEachOther() throws IOException {
		Assumptions.assumeTrue(Boolean.getBoolean("mvrx.mdns"), "mDNS test needs -Dmvrx.mdns=true");
		// a group of its own, other stations in the network stay out
		String group = "test-" + UUID.randomUUID().toString().substring(0, 8);
		TcpExchangeTest.Recorder events = new TcpExchangeTest.Recorder();
		first = MvrExchange.start(ExchangeConfig.tcp("First Station", UUID.randomUUID(), "Test", group), uuid -> null,
				new TcpExchangeTest.Recorder());
		second = MvrExchange.start(ExchangeConfig.tcp("Second Station", UUID.randomUUID(), "Test", group),
				uuid -> null, events);

		TcpExchangeTest.await(() -> first.stations().size() == 1 && second.stations().size() == 1,
				"Stations did not find each other");
		assertEquals("First Station", second.stations().get(0).name());

		first.close();
		first = null;
		// goodbye on mDNS or MVR_LEAVE
		TcpExchangeTest.await(() -> second.stations().isEmpty(), "Station did not leave");
	}

}
