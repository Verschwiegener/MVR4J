package de.verschwiegener.mvr.model;

/**
 * Color in CIE 1931 xyY as MVR stores it, e.g. {@code "0.3127,0.3290,100"}. Y goes from 0 to 100.
 */
public record MvrColor(double x, double y, double Y) {

	/**
	 * D65 white, the default of MVR
	 */
	public static final MvrColor WHITE = new MvrColor(0.3127, 0.3290, 100);

	public MvrColor {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(Y))
			throw new IllegalArgumentException("Color values must be finite");
		// -0 becomes 0, like in MvrMatrix
		x += 0.0;
		y += 0.0;
		Y += 0.0;
	}

	/**
	 * @throws IllegalArgumentException if the text is not three numbers separated by commas
	 */
	public static MvrColor parse(String text) {
		String[] parts = text.split(",");
		if (parts.length != 3)
			throw new IllegalArgumentException("Color needs 3 values: " + text);
		try {
			return new MvrColor(Double.parseDouble(parts[0].strip()), Double.parseDouble(parts[1].strip()),
					Double.parseDouble(parts[2].strip()));
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Not a number in color " + text, e);
		}
	}

	/**
	 * @return The color as MVR writes it
	 */
	@Override
	public String toString() {
		return Numbers.format(x) + "," + Numbers.format(y) + "," + Numbers.format(Y);
	}

}
