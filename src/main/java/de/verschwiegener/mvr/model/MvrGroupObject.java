package de.verschwiegener.mvr.model;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A {@code <GroupObject>}: groups objects, its matrix applies to all children
 */
public record MvrGroupObject(UUID uuid, String name, MvrMatrix matrix, UUID classing, List<MvrObject> children,
		List<RawXml> other) implements MvrObject {

	public MvrGroupObject {
		Objects.requireNonNull(uuid, "uuid");
		name = Objects.requireNonNullElse(name, "");
		matrix = Objects.requireNonNullElse(matrix, MvrMatrix.IDENTITY);
		children = List.copyOf(children);
		other = List.copyOf(other);
	}

	public MvrGroupObject(UUID uuid, String name, MvrMatrix matrix, List<MvrObject> children) {
		this(uuid, name, matrix, null, children, List.of());
	}

}
