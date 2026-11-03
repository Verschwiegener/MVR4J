package de.verschwiegener.mvr.model;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A {@code <Symdef>}: geometry defined once and used by {@link MvrGeometry.Symbol}s, e.g. one truss segment used
 * many times
 *
 * @param geometries Content of its ChildList, may contain further symbols
 */
public record MvrSymdef(UUID uuid, String name, List<MvrGeometry> geometries, List<RawXml> other) {

	public MvrSymdef {
		Objects.requireNonNull(uuid, "uuid");
		name = Objects.requireNonNullElse(name, "");
		geometries = List.copyOf(geometries);
		other = List.copyOf(other);
	}

	public MvrSymdef(UUID uuid, String name, List<MvrGeometry> geometries) {
		this(uuid, name, geometries, List.of());
	}

}
