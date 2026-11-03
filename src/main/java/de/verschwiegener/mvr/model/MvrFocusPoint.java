package de.verschwiegener.mvr.model;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A {@code <FocusPoint>}, the point fixtures with {@link MvrFixture#focus()} aim at
 */
public record MvrFocusPoint(UUID uuid, String name, MvrMatrix matrix, UUID classing, List<MvrGeometry> geometries,
		List<RawXml> other) implements MvrObject {

	public MvrFocusPoint {
		Objects.requireNonNull(uuid, "uuid");
		name = Objects.requireNonNullElse(name, "");
		matrix = Objects.requireNonNullElse(matrix, MvrMatrix.IDENTITY);
		geometries = List.copyOf(geometries);
		other = List.copyOf(other);
	}

	public MvrFocusPoint(UUID uuid, String name, MvrMatrix matrix) {
		this(uuid, name, matrix, null, List.of(), List.of());
	}

	@Override
	public List<MvrObject> children() {
		return List.of();
	}

}
