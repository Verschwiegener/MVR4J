package de.verschwiegener.mvr.model;

import java.math.BigDecimal;

/**
 * Number format of MVR files: plain decimals without exponent, so strict readers and the schema accept them
 */
final class Numbers {

	private Numbers() {
	}

	static String format(double value) {
		if (value == 0)
			return "0"; // also -0.0
		if (value == Math.rint(value) && Math.abs(value) < 1e15)
			return Long.toString((long) value);
		return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
	}

}
