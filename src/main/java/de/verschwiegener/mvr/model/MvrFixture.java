package de.verschwiegener.mvr.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A {@code <Fixture>}. Created with {@link #builder(UUID, String)} or changed with {@link #toBuilder()}.
 *
 * @param multipatch       Uuid of the fixture this one is an additional patch of, null if none
 * @param gdtfSpec         File name of the GDTF file as written in the file, null if none. Some programs leave
 *                         out the extension, {@link de.verschwiegener.mvr.MvrFile#resource(String)} finds the
 *                         file anyway.
 * @param gdtfMode         Name of the DMX mode, null if none
 * @param focus            Uuid of the {@link MvrFocusPoint}, null if none
 * @param position         Uuid of the {@link MvrPosition}, null if none
 * @param fixtureId        Fixture ID as text, empty if none
 * @param fixtureIdNumeric Fixture ID as number, 0 if none
 * @param color            Color of the fixture in the plan, null if none
 * @param other            Elements the library does not model (e.g. Protocols, Mappings, Gobo, CastShadow)
 */
public record MvrFixture(UUID uuid, String name, UUID multipatch, MvrMatrix matrix, UUID classing, String gdtfSpec,
		String gdtfMode, UUID focus, UUID position, String fixtureId, int fixtureIdNumeric, int unitNumber,
		int customId, MvrColor color, MvrAddresses addresses, List<MvrObject> children, List<RawXml> other)
		implements MvrObject {

	public MvrFixture {
		Objects.requireNonNull(uuid, "uuid");
		name = Objects.requireNonNullElse(name, "");
		matrix = Objects.requireNonNullElse(matrix, MvrMatrix.IDENTITY);
		fixtureId = Objects.requireNonNullElse(fixtureId, "");
		if (fixtureIdNumeric < 0 || unitNumber < 0)
			throw new IllegalArgumentException("FixtureIDNumeric and UnitNumber must not be negative");
		addresses = MvrAddresses.orNone(addresses);
		children = List.copyOf(children);
		other = List.copyOf(other);
	}

	public static Builder builder(UUID uuid, String name) {
		return new Builder(uuid, name);
	}

	public Builder toBuilder() {
		Builder builder = new Builder(uuid, name);
		builder.multipatch = multipatch;
		builder.matrix = matrix;
		builder.classing = classing;
		builder.gdtfSpec = gdtfSpec;
		builder.gdtfMode = gdtfMode;
		builder.focus = focus;
		builder.position = position;
		builder.fixtureId = fixtureId;
		builder.fixtureIdNumeric = fixtureIdNumeric;
		builder.unitNumber = unitNumber;
		builder.customId = customId;
		builder.color = color;
		builder.addresses = addresses;
		builder.children.addAll(children);
		builder.other.addAll(other);
		return builder;
	}

	public static final class Builder {

		private final UUID uuid;
		private final String name;
		private UUID multipatch;
		private MvrMatrix matrix = MvrMatrix.IDENTITY;
		private UUID classing;
		private String gdtfSpec;
		private String gdtfMode;
		private UUID focus;
		private UUID position;
		private String fixtureId = "";
		private int fixtureIdNumeric;
		private int unitNumber;
		private int customId;
		private MvrColor color;
		private MvrAddresses addresses = MvrAddresses.NONE;
		private final List<MvrObject> children = new ArrayList<>();
		private final List<RawXml> other = new ArrayList<>();

		private Builder(UUID uuid, String name) {
			this.uuid = uuid;
			this.name = name;
		}

		public Builder multipatch(UUID multipatch) {
			this.multipatch = multipatch;
			return this;
		}

		public Builder matrix(MvrMatrix matrix) {
			this.matrix = matrix;
			return this;
		}

		public Builder classing(UUID classing) {
			this.classing = classing;
			return this;
		}

		public Builder gdtf(String spec, String mode) {
			this.gdtfSpec = spec;
			this.gdtfMode = mode;
			return this;
		}

		public Builder focus(UUID focus) {
			this.focus = focus;
			return this;
		}

		public Builder position(UUID position) {
			this.position = position;
			return this;
		}

		/**
		 * Sets FixtureID and FixtureIDNumeric
		 */
		public Builder fixtureId(int number) {
			this.fixtureId = number > 0 ? Integer.toString(number) : "";
			this.fixtureIdNumeric = number;
			return this;
		}

		public Builder fixtureId(String fixtureId, int fixtureIdNumeric) {
			this.fixtureId = fixtureId;
			this.fixtureIdNumeric = fixtureIdNumeric;
			return this;
		}

		public Builder unitNumber(int unitNumber) {
			this.unitNumber = unitNumber;
			return this;
		}

		public Builder customId(int customId) {
			this.customId = customId;
			return this;
		}

		public Builder color(MvrColor color) {
			this.color = color;
			return this;
		}

		public Builder addresses(MvrAddresses addresses) {
			this.addresses = addresses;
			return this;
		}

		public Builder addresses(MvrAddress... addresses) {
			return addresses(MvrAddresses.of(addresses));
		}

		public Builder child(MvrObject child) {
			children.add(child);
			return this;
		}

		public Builder other(RawXml element) {
			other.add(element);
			return this;
		}

		public MvrFixture build() {
			return new MvrFixture(uuid, name, multipatch, matrix, classing, gdtfSpec, gdtfMode, focus, position,
					fixtureId, fixtureIdNumeric, unitNumber, customId, color, addresses, children, other);
		}
	}

}
