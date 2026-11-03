package de.verschwiegener.mvr.model;

import java.util.List;
import java.util.UUID;

/**
 * An object in a {@code ChildList}: fixture, scene object (also truss, support, video screen, projector), group or
 * focus point. Immutable.
 */
public sealed interface MvrObject permits MvrFixture, MvrSceneObject, MvrGroupObject, MvrFocusPoint, MvrUnknownObject {

	UUID uuid();

	/**
	 * @return Name, empty if the file has none
	 */
	String name();

	/**
	 * @return Position relative to the parent object or layer
	 */
	MvrMatrix matrix();

	/**
	 * @return Uuid of the {@link MvrClass}, null if none
	 */
	UUID classing();

	/**
	 * @return Objects in the ChildList of this object, positioned relative to it
	 */
	List<MvrObject> children();

	/**
	 * @return Elements the library does not model, written again unchanged, e.g. Alignments, Connections,
	 *         Mappings, Gobo, Sources, Projections
	 */
	List<RawXml> other();

}
