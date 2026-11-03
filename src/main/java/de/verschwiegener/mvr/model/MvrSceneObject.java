package de.verschwiegener.mvr.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A {@code <SceneObject>}, {@code <Truss>}, {@code <Support>}, {@code <VideoScreen>} or {@code <Projector>}: an
 * object with its own geometry, optionally described by a GDTF file. Created with
 * {@link #builder(Type, UUID, String)} or changed with {@link #toBuilder()}.
 *
 * @param gdtfSpec File name of the GDTF file, null if none
 * @param gdtfMode Name of the DMX mode, null if none
 * @param position Uuid of the {@link MvrPosition} (Truss and Support), null if none
 * @param other    Elements the library does not model (e.g. Function, ChainLength, Sources, Projections)
 */
public record MvrSceneObject(Type type, UUID uuid, String name, UUID multipatch, MvrMatrix matrix, UUID classing,
		UUID position, List<MvrGeometry> geometries, String gdtfSpec, String gdtfMode, MvrAddresses addresses,
		String fixtureId, int fixtureIdNumeric, int unitNumber, int customId, List<MvrObject> children,
		List<RawXml> other) implements MvrObject {

	/**
	 * Element name and kind of the object
	 */
	public enum Type {

		SCENE_OBJECT("SceneObject"), TRUSS("Truss"), SUPPORT("Support"), VIDEO_SCREEN("VideoScreen"),
		PROJECTOR("Projector");

		private final String element;

		Type(String element) {
			this.element = element;
		}

		/**
		 * @return Name of the XML element, e.g. "Truss"
		 */
		public String element() {
			return element;
		}

		public static Optional<Type> ofElement(String element) {
			for (Type type : values()) {
				if (type.element.equals(element))
					return Optional.of(type);
			}
			return Optional.empty();
		}

		@Override
		public String toString() {
			return element;
		}
	}

	public MvrSceneObject {
		Objects.requireNonNull(type, "type");
		Objects.requireNonNull(uuid, "uuid");
		name = Objects.requireNonNullElse(name, "");
		matrix = Objects.requireNonNullElse(matrix, MvrMatrix.IDENTITY);
		geometries = List.copyOf(geometries);
		addresses = MvrAddresses.orNone(addresses);
		fixtureId = Objects.requireNonNullElse(fixtureId, "");
		if (fixtureIdNumeric < 0 || unitNumber < 0)
			throw new IllegalArgumentException("FixtureIDNumeric and UnitNumber must not be negative");
		children = List.copyOf(children);
		other = List.copyOf(other);
	}

	public static Builder builder(Type type, UUID uuid, String name) {
		return new Builder(type, uuid, name);
	}

	public Builder toBuilder() {
		Builder builder = new Builder(type, uuid, name);
		builder.multipatch = multipatch;
		builder.matrix = matrix;
		builder.classing = classing;
		builder.position = position;
		builder.geometries.addAll(geometries);
		builder.gdtfSpec = gdtfSpec;
		builder.gdtfMode = gdtfMode;
		builder.addresses = addresses;
		builder.fixtureId = fixtureId;
		builder.fixtureIdNumeric = fixtureIdNumeric;
		builder.unitNumber = unitNumber;
		builder.customId = customId;
		builder.children.addAll(children);
		builder.other.addAll(other);
		return builder;
	}

	public static final class Builder {

		private final Type type;
		private final UUID uuid;
		private final String name;
		private UUID multipatch;
		private MvrMatrix matrix = MvrMatrix.IDENTITY;
		private UUID classing;
		private UUID position;
		private final List<MvrGeometry> geometries = new ArrayList<>();
		private String gdtfSpec;
		private String gdtfMode;
		private MvrAddresses addresses = MvrAddresses.NONE;
		private String fixtureId = "";
		private int fixtureIdNumeric;
		private int unitNumber;
		private int customId;
		private final List<MvrObject> children = new ArrayList<>();
		private final List<RawXml> other = new ArrayList<>();

		private Builder(Type type, UUID uuid, String name) {
			this.type = type;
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

		public Builder position(UUID position) {
			this.position = position;
			return this;
		}

		public Builder geometry(MvrGeometry geometry) {
			geometries.add(geometry);
			return this;
		}

		public Builder gdtf(String spec, String mode) {
			this.gdtfSpec = spec;
			this.gdtfMode = mode;
			return this;
		}

		public Builder addresses(MvrAddresses addresses) {
			this.addresses = addresses;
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

		public Builder child(MvrObject child) {
			children.add(child);
			return this;
		}

		public Builder other(RawXml element) {
			other.add(element);
			return this;
		}

		public MvrSceneObject build() {
			return new MvrSceneObject(type, uuid, name, multipatch, matrix, classing, position, geometries, gdtfSpec,
					gdtfMode, addresses, fixtureId, fixtureIdNumeric, unitNumber, customId, children, other);
		}
	}

}
