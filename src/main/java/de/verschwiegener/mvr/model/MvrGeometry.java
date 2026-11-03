package de.verschwiegener.mvr.model;

import java.util.Objects;
import java.util.UUID;

/**
 * Geometry of a scene object, focus point or symbol definition: a 3D model file or a reference to a
 * {@link MvrSymdef}
 */
public sealed interface MvrGeometry {

	/**
	 * @return Position of the geometry in its object
	 */
	MvrMatrix matrix();

	/**
	 * @param fileName Name of the model file in the archive, e.g. "truss.3ds" or "truss.glb". 3DS files are in
	 *                 millimeters, glTF files in meters.
	 */
	record Geometry3D(String fileName, MvrMatrix matrix) implements MvrGeometry {

		public Geometry3D {
			Objects.requireNonNull(fileName, "fileName");
			matrix = Objects.requireNonNullElse(matrix, MvrMatrix.IDENTITY);
		}

		public Geometry3D(String fileName) {
			this(fileName, MvrMatrix.IDENTITY);
		}
	}

	/**
	 * @param symdef Uuid of the {@link MvrSymdef} in {@link MvrAuxData#symdefs()}
	 */
	record Symbol(UUID uuid, UUID symdef, MvrMatrix matrix) implements MvrGeometry {

		public Symbol {
			Objects.requireNonNull(uuid, "uuid");
			Objects.requireNonNull(symdef, "symdef");
			matrix = Objects.requireNonNullElse(matrix, MvrMatrix.IDENTITY);
		}
	}

}
