package de.verschwiegener.mvr.model;

/**
 * DMX address of one DMX break, as MVR stores it.
 *
 * @param dmxBreak Break as in MVR, starting at 0. Break 0 is the first DMX break of the GDTF mode
 *                 ({@code DMXBreak="1"} in GDTF).
 * @param absolute Address over all universes: universe 1 address 1 is 1, universe 2 address 1 is 513. 0 means not
 *                 patched, some programs write it for fixtures without address.
 */
public record MvrAddress(int dmxBreak, int absolute) {

	public static final int UNIVERSE_SIZE = 512;

	public MvrAddress {
		if (dmxBreak < 0)
			throw new IllegalArgumentException("DMX break must not be negative: " + dmxBreak);
		if (absolute < 0)
			throw new IllegalArgumentException("Address must not be negative: " + absolute);
	}

	/**
	 * @param universe Universe, starting at 1
	 * @param address  Address in the universe, 1 to 512
	 */
	public static MvrAddress of(int dmxBreak, int universe, int address) {
		if (universe < 1)
			throw new IllegalArgumentException("Universe starts at 1: " + universe);
		if (address < 1 || address > UNIVERSE_SIZE)
			throw new IllegalArgumentException("Address must be 1 to 512: " + address);
		long absolute = (long) (universe - 1) * UNIVERSE_SIZE + address;
		if (absolute > Integer.MAX_VALUE)
			throw new IllegalArgumentException("Universe too large: " + universe);
		return new MvrAddress(dmxBreak, (int) absolute);
	}

	/**
	 * @param text Address as in the file: absolute ({@code "513"}) or universe and address ({@code "2.1"})
	 * @throws IllegalArgumentException if the text is no address
	 */
	public static MvrAddress parse(int dmxBreak, String text) {
		String value = text.strip();
		try {
			int dot = value.indexOf('.');
			if (dot < 0)
				return new MvrAddress(dmxBreak, Integer.parseInt(value));
			int universe = Integer.parseInt(value.substring(0, dot));
			int address = Integer.parseInt(value.substring(dot + 1));
			if (universe == 0 && address == 0)
				return new MvrAddress(dmxBreak, 0);
			return of(dmxBreak, universe, address);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Not a DMX address: " + text, e);
		}
	}

	public boolean isPatched() {
		return absolute > 0;
	}

	/**
	 * @return Universe starting at 1, 0 if not patched
	 */
	public int universe() {
		return isPatched() ? (absolute - 1) / UNIVERSE_SIZE + 1 : 0;
	}

	/**
	 * @return Address in the universe from 1 to 512, 0 if not patched
	 */
	public int address() {
		return isPatched() ? (absolute - 1) % UNIVERSE_SIZE + 1 : 0;
	}

}
