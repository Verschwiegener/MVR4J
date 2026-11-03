package de.verschwiegener.mvr.xchange;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DnsTest {

	@Test
	void responseSurvivesEncodingAndDecoding() throws Exception {
		Inet4Address address = (Inet4Address) InetAddress.getByName("192.168.1.20");
		String service = "default." + MdnsDiscovery.SERVICE;
		Dns.Message message = new Dns.Message(0, true, List.of(),
				List.of(new Dns.Ptr(MdnsDiscovery.SERVICE, 120, service)),
				List.of(new Dns.Srv(service, 120, 4567, "foh-1234.local"),
						new Dns.Txt(service, 120, Map.of("StationUUID", "ABC", "StationName", "FOH")),
						new Dns.A("foh-1234.local", 120, address, true)));

		Dns.Message decoded = Dns.decode(Dns.encode(message), Dns.encode(message).length);

		assertTrue(decoded.response());
		assertEquals(message.answers(), decoded.answers());
		assertEquals(message.additionals(), decoded.additionals());
	}

	@Test
	void readsCompressedNames() {
		// query for _mvrxchange._tcp.local PTR, then an answer whose name points back to offset 12
		byte[] data = { 0, 0, (byte) 0x84, 0, 0, 1, 0, 1, 0, 0, 0, 0,
				11, '_', 'm', 'v', 'r', 'x', 'c', 'h', 'a', 'n', 'g', 'e', 4, '_', 't', 'c', 'p', 5, 'l', 'o', 'c',
				'a', 'l', 0, 0, 12, 0, 1,
				(byte) 0xc0, 12, 0, 12, 0, 1, 0, 0, 0, 120, 0, 10, 7, 'd', 'e', 'f', 'a', 'u', 'l', 't', (byte) 0xc0,
				12 };

		Dns.Message message = Dns.decode(data, data.length);

		assertEquals(MdnsDiscovery.SERVICE, message.questions().get(0).name());
		assertEquals(new Dns.Ptr(MdnsDiscovery.SERVICE, 120, "default." + MdnsDiscovery.SERVICE),
				message.answers().get(0));
	}

	@Test
	void brokenMessagesAreRefused() {
		byte[] loop = { 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, (byte) 0xc0, 12, 0, 12, 0, 1 };
		assertThrows(IllegalArgumentException.class, () -> Dns.decode(loop, loop.length));
		assertThrows(IllegalArgumentException.class, () -> Dns.decode(new byte[5], 5));
	}

	@Test
	void groupIsTheLabelBeforeTheService() {
		assertEquals("default", MdnsDiscovery.group("default._mvrxchange._tcp.local"));
		assertEquals("Stage", MdnsDiscovery.group("FOH.Stage._mvrxchange._tcp.local."));
		assertEquals("a.b", MdnsDiscovery.group("a\\.b._mvrxchange._tcp.local"));
		assertEquals("Stage", MdnsDiscovery.group("Stage #2._mvrxchange._tcp.local"));
		assertEquals("Stage", MdnsDiscovery.group("Stage (3)._mvrxchange._tcp.local"));
	}

}
