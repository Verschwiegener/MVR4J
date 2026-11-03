package de.verschwiegener.mvr.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Content of {@code <Addresses>}: the DMX addresses per break and the network settings
 *
 * @param networks {@code <Network>} elements, kept as they are
 */
public record MvrAddresses(List<MvrAddress> dmx, List<RawXml> networks) {

	public static final MvrAddresses NONE = new MvrAddresses(List.of(), List.of());

	public MvrAddresses {
		dmx = List.copyOf(dmx);
		networks = List.copyOf(networks);
	}

	public static MvrAddresses of(MvrAddress... dmx) {
		return new MvrAddresses(List.of(dmx), List.of());
	}

	public boolean isEmpty() {
		return dmx.isEmpty() && networks.isEmpty();
	}

	/**
	 * @return The address of a break, if the file has one for it
	 */
	public Optional<MvrAddress> forBreak(int dmxBreak) {
		return dmx.stream().filter(address -> address.dmxBreak() == dmxBreak).findFirst();
	}

	static MvrAddresses orNone(MvrAddresses addresses) {
		return Objects.requireNonNullElse(addresses, NONE);
	}

}
