package de.verschwiegener.mvr.model;

import java.util.Objects;
import java.util.UUID;

/**
 * A {@code <Position>}: a named place like "Truss 1", fixtures and trusses refer to it by uuid
 */
public record MvrPosition(UUID uuid, String name) {

	public MvrPosition {
		Objects.requireNonNull(uuid, "uuid");
		name = Objects.requireNonNullElse(name, "");
	}

}
