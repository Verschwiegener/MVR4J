package de.verschwiegener.mvr.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Matrix as MVR stores it: {@code {ux,uy,uz}{vx,vy,vz}{wx,wy,wz}{ox,oy,oz}}. u, v and w are the axes of the object,
 * o is its offset in millimeters, Z points up. A point p of the object is at {@code u*p.x + v*p.y + w*p.z + o} in
 * the coordinates of its parent. Immutable.
 */
public record MvrMatrix(double ux, double uy, double uz, double vx, double vy, double vz, double wx, double wy,
		double wz, double ox, double oy, double oz) {

	public static final MvrMatrix IDENTITY = new MvrMatrix(1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0);

	/**
	 * -0 becomes 0, both are written as "0" and a matrix should equal itself after writing and reading
	 *
	 * @throws IllegalArgumentException if a value is not finite
	 */
	public MvrMatrix {
		for (double value : new double[] { ux, uy, uz, vx, vy, vz, wx, wy, wz, ox, oy, oz }) {
			if (!Double.isFinite(value))
				throw new IllegalArgumentException("Matrix values must be finite");
		}
		ux += 0.0;
		uy += 0.0;
		uz += 0.0;
		vx += 0.0;
		vy += 0.0;
		vz += 0.0;
		wx += 0.0;
		wy += 0.0;
		wz += 0.0;
		ox += 0.0;
		oy += 0.0;
		oz += 0.0;
	}

	/**
	 * @return Matrix without rotation at the given offset in millimeters
	 */
	public static MvrMatrix translation(double x, double y, double z) {
		return new MvrMatrix(1, 0, 0, 0, 1, 0, 0, 0, 1, x, y, z);
	}

	/**
	 * @param text Matrix as in the file, e.g. {@code "{1,0,0}{0,1,0}{0,0,1}{100,0,5000}"}. Rows with a fourth value
	 *             are accepted, the fourth value is ignored.
	 * @return {@link #IDENTITY} if the text is null or blank
	 * @throws IllegalArgumentException if the text is no matrix
	 */
	public static MvrMatrix parse(String text) {
		if (text == null || text.isBlank())
			return IDENTITY;
		List<double[]> rows = new ArrayList<>();
		int start = text.indexOf('{');
		while (start >= 0) {
			int end = text.indexOf('}', start);
			if (end < 0)
				throw new IllegalArgumentException("Unclosed row in matrix " + text);
			String[] parts = text.substring(start + 1, end).split(",");
			if (parts.length < 3)
				throw new IllegalArgumentException("Matrix row with less than 3 values: " + text);
			double[] row = new double[3];
			try {
				for (int i = 0; i < 3; i++)
					row[i] = Double.parseDouble(parts[i].strip());
			} catch (NumberFormatException e) {
				throw new IllegalArgumentException("Not a number in matrix " + text, e);
			}
			rows.add(row);
			start = text.indexOf('{', end);
		}
		if (rows.size() != 4)
			throw new IllegalArgumentException("Matrix needs 4 rows: " + text);
		double[] u = rows.get(0), v = rows.get(1), w = rows.get(2), o = rows.get(3);
		return new MvrMatrix(u[0], u[1], u[2], v[0], v[1], v[2], w[0], w[1], w[2], o[0], o[1], o[2]);
	}

	/**
	 * @param child Matrix of an object inside the object with this matrix
	 * @return The matrix of the child in the coordinates of this object's parent
	 */
	public MvrMatrix multiply(MvrMatrix child) {
		double[] u = rotate(child.ux, child.uy, child.uz);
		double[] v = rotate(child.vx, child.vy, child.vz);
		double[] w = rotate(child.wx, child.wy, child.wz);
		double[] o = apply(child.ox, child.oy, child.oz);
		return new MvrMatrix(u[0], u[1], u[2], v[0], v[1], v[2], w[0], w[1], w[2], o[0], o[1], o[2]);
	}

	/**
	 * @return The point of the object in the coordinates of its parent, in millimeters
	 */
	public double[] apply(double x, double y, double z) {
		double[] rotated = rotate(x, y, z);
		return new double[] { rotated[0] + ox, rotated[1] + oy, rotated[2] + oz };
	}

	private double[] rotate(double x, double y, double z) {
		return new double[] { ux * x + vx * y + wx * z, uy * x + vy * y + wy * z, uz * x + vz * y + wz * z };
	}

	public boolean isIdentity() {
		return equals(IDENTITY);
	}

	/**
	 * @return The matrix as MVR writes it, without exponents
	 */
	@Override
	public String toString() {
		return "{" + Numbers.format(ux) + "," + Numbers.format(uy) + "," + Numbers.format(uz) + "}{"
				+ Numbers.format(vx) + "," + Numbers.format(vy) + "," + Numbers.format(vz) + "}{" + Numbers.format(wx)
				+ "," + Numbers.format(wy) + "," + Numbers.format(wz) + "}{" + Numbers.format(ox) + ","
				+ Numbers.format(oy) + "," + Numbers.format(oz) + "}";
	}

}
