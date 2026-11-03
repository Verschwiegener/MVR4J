package de.verschwiegener.mvr.xchange;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * How a station takes part in MVR-xchange. Create it with {@link #tcp} or {@link #webSocket} and change it with the
 * {@code with} methods.
 *
 * @param stationName      Name other stations show, e.g. "ZeusLightingX FOH"
 * @param stationUuid      Identity of the station, should stay the same over restarts
 * @param provider         Name of the program
 * @param group            MVR-xchange group (TCP mode): only stations of the same group see each other
 * @param mode             TCP (stations in the local network find each other by mDNS) or WebSocket (all stations
 *                         talk to one server)
 * @param networkInterface Address of the network interface for mDNS and the server, null to pick one
 * @param port             Port of the own server in TCP mode, 0 for any free one
 * @param discovery        TCP mode: find stations by mDNS and announce the own one
 * @param peers            TCP mode: stations to join directly, also without mDNS (networks without multicast)
 * @param server           WebSocket mode: the server, e.g. {@code ws://192.168.1.10:8080/mvrxchange}
 */
public record ExchangeConfig(String stationName, UUID stationUuid, String provider, String providerVersion,
		String group, Mode mode, InetAddress networkInterface, int port, boolean discovery,
		List<InetSocketAddress> peers, URI server) {

	public enum Mode {
		TCP, WEBSOCKET
	}

	public static final String DEFAULT_GROUP = "default";

	public ExchangeConfig {
		requireText(stationName, "stationName");
		Objects.requireNonNull(stationUuid, "stationUuid");
		requireText(provider, "provider");
		providerVersion = Objects.requireNonNullElse(providerVersion, "");
		requireText(group, "group");
		Objects.requireNonNull(mode, "mode");
		if (port < 0 || port > 65535)
			throw new IllegalArgumentException("Invalid port " + port);
		peers = List.copyOf(peers);
		if (mode == Mode.WEBSOCKET) {
			Objects.requireNonNull(server, "server is needed in WebSocket mode");
			String scheme = String.valueOf(server.getScheme()).toLowerCase(java.util.Locale.ROOT);
			if (!scheme.equals("ws") && !scheme.equals("wss"))
				throw new IllegalArgumentException("WebSocket server needs ws:// or wss://: " + server);
		}
	}

	/**
	 * TCP mode with mDNS discovery on a free port
	 */
	public static ExchangeConfig tcp(String stationName, UUID stationUuid, String provider, String group) {
		return new ExchangeConfig(stationName, stationUuid, provider, "", group, Mode.TCP, null, 0, true, List.of(),
				null);
	}

	public static ExchangeConfig webSocket(String stationName, UUID stationUuid, String provider, URI server) {
		return new ExchangeConfig(stationName, stationUuid, provider, "", DEFAULT_GROUP, Mode.WEBSOCKET, null, 0,
				false, List.of(), server);
	}

	public ExchangeConfig withProviderVersion(String providerVersion) {
		return new ExchangeConfig(stationName, stationUuid, provider, providerVersion, group, mode, networkInterface,
				port, discovery, peers, server);
	}

	public ExchangeConfig withNetworkInterface(InetAddress networkInterface) {
		return new ExchangeConfig(stationName, stationUuid, provider, providerVersion, group, mode, networkInterface,
				port, discovery, peers, server);
	}

	public ExchangeConfig withPort(int port) {
		return new ExchangeConfig(stationName, stationUuid, provider, providerVersion, group, mode, networkInterface,
				port, discovery, peers, server);
	}

	public ExchangeConfig withDiscovery(boolean discovery) {
		return new ExchangeConfig(stationName, stationUuid, provider, providerVersion, group, mode, networkInterface,
				port, discovery, peers, server);
	}

	public ExchangeConfig withPeers(List<InetSocketAddress> peers) {
		return new ExchangeConfig(stationName, stationUuid, provider, providerVersion, group, mode, networkInterface,
				port, discovery, peers, server);
	}

	private static void requireText(String value, String name) {
		if (value == null || value.isBlank())
			throw new IllegalArgumentException(name + " must not be blank");
	}

}
