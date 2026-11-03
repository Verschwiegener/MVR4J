package de.verschwiegener.mvr.model;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class MvrMatrixTest {

	@Test
	void parsesTheFormatOfMvr() {
		assertEquals(new MvrMatrix(1, 0, 0, 0, 1, 0, 0, 0, 1, 975.153479, -422.2, 4348.75),
				MvrMatrix.parse("{1.000000,0.000000,0.000000}{0.000000,1.000000,0.000000}"
						+ "{0.000000,0.000000,1.000000}{975.153479,-422.200000,4348.750000}"));
		assertEquals(MvrMatrix.translation(1, 2, 3), MvrMatrix.parse(" { 1, 0, 0 } {0,1,0}{0,0,1}{1,2,3e0}"));
		assertEquals(MvrMatrix.IDENTITY, MvrMatrix.parse(""));
		// a fourth value per row is ignored
		assertEquals(MvrMatrix.translation(1, 2, 3), MvrMatrix.parse("{1,0,0,0}{0,1,0,0}{0,0,1,0}{1,2,3,1}"));
	}

	@Test
	void rejectsBrokenMatrices() {
		assertThrows(IllegalArgumentException.class, () -> MvrMatrix.parse("{1,0,0}{0,1,0}{0,0,1}"));
		assertThrows(IllegalArgumentException.class, () -> MvrMatrix.parse("{1,0}{0,1,0}{0,0,1}{0,0,0}"));
		assertThrows(IllegalArgumentException.class, () -> MvrMatrix.parse("{a,0,0}{0,1,0}{0,0,1}{0,0,0}"));
		assertThrows(IllegalArgumentException.class, () -> MvrMatrix.parse("{NaN,0,0}{0,1,0}{0,0,1}{0,0,0}"));
		assertThrows(IllegalArgumentException.class, () -> MvrMatrix.parse("{1,0,0}{0,1,0}{0,0,1}{0,0,0"));
	}

	@Test
	void writesWithoutExponentAndParsesBack() {
		MvrMatrix matrix = new MvrMatrix(0.5, -0.0, 1e-7, 0, 1, 0, 0, 0, 1, 1e20, 123.456, -7);
		assertEquals("{0.5,0,0.0000001}{0,1,0}{0,0,1}{100000000000000000000,123.456,-7}", matrix.toString());
		assertEquals(new MvrMatrix(0.5, 0, 1e-7, 0, 1, 0, 0, 0, 1, 1e20, 123.456, -7),
				MvrMatrix.parse(matrix.toString()));
	}

	@Test
	void childMatricesAreInTheCoordinatesOfTheParent() {
		// parent turned 90 degrees around z: its x axis points to global y
		MvrMatrix parent = new MvrMatrix(0, 1, 0, -1, 0, 0, 0, 0, 1, 1000, 0, 5000);
		MvrMatrix child = MvrMatrix.translation(100, 0, -200);

		MvrMatrix global = parent.multiply(child);

		assertEquals(new MvrMatrix(0, 1, 0, -1, 0, 0, 0, 0, 1, 1000, 100, 4800), global);
		assertArrayEquals(new double[] { 1000, 100, 4800 }, parent.apply(100, 0, -200));
		assertEquals(parent, MvrMatrix.IDENTITY.multiply(parent));
		assertEquals(parent, parent.multiply(MvrMatrix.IDENTITY));
	}

}
