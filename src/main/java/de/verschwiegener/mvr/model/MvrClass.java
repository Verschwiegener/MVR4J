package de.verschwiegener.mvr.model;

import java.util.Objects;
import java.util.UUID;

/**
 * A {@code <Class>}: logical grouping across layers, mostly used for visibility. Objects refer to it with
 * {@link MvrObject#classing()}.
 */
public record MvrClass(UUID uuid, String name) {

	public MvrClass {
		Objects.requireNonNull(uuid, "uuid");
		name = Objects.requireNonNullElse(name, "");
	}

}
