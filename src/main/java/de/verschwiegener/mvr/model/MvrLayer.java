package de.verschwiegener.mvr.model;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A {@code <Layer>} of the scene with its objects
 *
 * @param matrix Position of the layer, applies to all its objects. Identity in almost every file.
 */
public record MvrLayer(UUID uuid, String name, MvrMatrix matrix, List<MvrObject> children, List<RawXml> other) {

	public MvrLayer {
		Objects.requireNonNull(uuid, "uuid");
		name = Objects.requireNonNullElse(name, "");
		matrix = Objects.requireNonNullElse(matrix, MvrMatrix.IDENTITY);
		children = List.copyOf(children);
		other = List.copyOf(other);
	}

	public MvrLayer(UUID uuid, String name, List<MvrObject> children) {
		this(uuid, name, MvrMatrix.IDENTITY, children, List.of());
	}

}
