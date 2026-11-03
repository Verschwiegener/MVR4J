package de.verschwiegener.mvr.model;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * An element in a ChildList the library does not know, e.g. an object type of a newer MVR version. Kept as it is
 * and written again unchanged. Its children are not part of {@link MvrScene#placements()}.
 */
public record MvrUnknownObject(UUID uuid, String name, RawXml xml) implements MvrObject {

	public MvrUnknownObject {
		Objects.requireNonNull(uuid, "uuid");
		name = Objects.requireNonNullElse(name, "");
		Objects.requireNonNull(xml, "xml");
	}

	@Override
	public MvrMatrix matrix() {
		return MvrMatrix.IDENTITY;
	}

	@Override
	public UUID classing() {
		return null;
	}

	@Override
	public List<MvrObject> children() {
		return List.of();
	}

	@Override
	public List<RawXml> other() {
		return List.of();
	}

}
