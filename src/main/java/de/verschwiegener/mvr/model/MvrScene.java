package de.verschwiegener.mvr.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Content of {@code GeneralSceneDescription.xml}: layers with their objects and the AUXData. Immutable, safe to
 * share between threads.
 *
 * @param provider        Program that wrote the file, empty if unknown
 * @param providerVersion Version of that program, empty if unknown
 * @param userData        The {@code <UserData>} element of other programs, null if none. Kept unchanged.
 * @param other           Elements in {@code <Scene>} the library does not model
 */
public record MvrScene(int versionMajor, int versionMinor, String provider, String providerVersion,
		RawXml userData, List<MvrLayer> layers, MvrAuxData auxData, List<RawXml> other) {

	/**
	 * MVR version the library writes for new scenes
	 */
	public static final int VERSION_MAJOR = 1;
	public static final int VERSION_MINOR = 6;

	/**
	 * Where an object is in the scene
	 *
	 * @param parent       Object whose ChildList contains the object, null for objects directly in the layer
	 * @param globalMatrix Position in scene coordinates: the matrices of the layer, all parents and the object
	 *                     multiplied
	 */
	public record Placement(MvrLayer layer, MvrObject parent, MvrObject object, MvrMatrix globalMatrix) {
	}

	public MvrScene {
		if (versionMajor < 0 || versionMinor < 0)
			throw new IllegalArgumentException("Version must not be negative");
		provider = Objects.requireNonNullElse(provider, "");
		providerVersion = Objects.requireNonNullElse(providerVersion, "");
		layers = List.copyOf(layers);
		auxData = Objects.requireNonNullElse(auxData, MvrAuxData.EMPTY);
		other = List.copyOf(other);
	}

	/**
	 * @return A new MVR 1.6 scene
	 */
	public static MvrScene of(String provider, String providerVersion, List<MvrLayer> layers, MvrAuxData auxData) {
		return new MvrScene(VERSION_MAJOR, VERSION_MINOR, provider, providerVersion, null, layers, auxData, List.of());
	}

	/**
	 * @return All objects of all layers, depth first in file order, with their position in scene coordinates.
	 *         Groups are included as well as their children.
	 */
	public List<Placement> placements() {
		List<Placement> placements = new ArrayList<>();
		for (MvrLayer layer : layers)
			collect(layer, null, layer.matrix(), layer.children(), placements);
		return placements;
	}

	/**
	 * @return All fixtures, also those in groups or in the ChildList of other objects
	 */
	public List<Placement> fixtures() {
		return placements().stream().filter(placement -> placement.object() instanceof MvrFixture).toList();
	}

	public Optional<MvrSymdef> symdef(UUID uuid) {
		return auxData.symdefs().stream().filter(symdef -> symdef.uuid().equals(uuid)).findFirst();
	}

	public Optional<MvrClass> classing(UUID uuid) {
		return auxData.classes().stream().filter(classing -> classing.uuid().equals(uuid)).findFirst();
	}

	public Optional<MvrPosition> position(UUID uuid) {
		return auxData.positions().stream().filter(position -> position.uuid().equals(uuid)).findFirst();
	}

	private static void collect(MvrLayer layer, MvrObject parent, MvrMatrix parentMatrix, List<MvrObject> objects,
			List<Placement> placements) {
		for (MvrObject object : objects) {
			MvrMatrix global = parentMatrix.multiply(object.matrix());
			placements.add(new Placement(layer, parent, object, global));
			collect(layer, object, global, object.children(), placements);
		}
	}

}
