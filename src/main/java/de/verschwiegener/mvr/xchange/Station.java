package de.verschwiegener.mvr.xchange;

import java.net.InetSocketAddress;
import java.util.Objects;
import java.util.UUID;

/**
 * Another program in the MVR-xchange group
 *
 * @param name     Station name, empty if it is not known yet
 * @param provider Program, empty if not known
 * @param address  Server of the station in TCP mode, null if not known or in WebSocket mode
 */
public record Station(UUID uuid, String name, String provider, InetSocketAddress address) {

	public Station {
		Objects.requireNonNull(uuid, "uuid");
		name = Objects.requireNonNullElse(name, "");
		provider = Objects.requireNonNullElse(provider, "");
	}

}
