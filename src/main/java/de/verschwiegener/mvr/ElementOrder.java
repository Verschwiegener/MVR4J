package de.verschwiegener.mvr;

import java.util.Comparator;
import java.util.List;

import de.verschwiegener.mvr.model.MvrSceneObject;
import de.verschwiegener.mvr.model.RawXml;

/**
 * Order of the child elements per object type, as in the MVR 1.6 schema. The writer follows it, the reader sorts
 * the kept elements by it, so reading a written file gives the same model.
 */
final class ElementOrder {

	static final List<String> FIXTURE = List.of("Matrix", "Classing", "GDTFSpec", "GDTFMode", "Focus",
			"CastShadow", "DMXInvertPan", "DMXInvertTilt", "Position", "Function", "FixtureID", "FixtureIDNumeric",
			"UnitNumber", "ChildPosition", "Addresses", "Protocols", "Alignments", "CustomCommands", "Overwrites",
			"Connections", "Color", "CustomIdType", "CustomId", "Mappings", "Gobo", "ChildList");
	static final List<String> SCENE_OBJECT = List.of("Matrix", "Classing", "Geometries", "GDTFSpec",
			"GDTFMode", "CastShadow", "Addresses", "Alignments", "CustomCommands", "Overwrites", "Connections",
			"FixtureID", "FixtureIDNumeric", "UnitNumber", "CustomId", "CustomIdType", "ChildList");
	static final List<String> TRUSS = List.of("Matrix", "Classing", "Position", "Geometries", "Function",
			"GDTFSpec", "GDTFMode", "CastShadow", "Addresses", "Alignments", "CustomCommands", "Overwrites",
			"Connections", "ChildPosition", "ChildList", "FixtureID", "FixtureIDNumeric", "UnitNumber",
			"CustomIdType", "CustomId");
	static final List<String> SUPPORT = List.of("Matrix", "Classing", "Position", "Geometries", "Function",
			"ChainLength", "GDTFSpec", "GDTFMode", "CastShadow", "Addresses", "Alignments", "CustomCommands",
			"Overwrites", "Connections", "FixtureID", "FixtureIDNumeric", "UnitNumber", "CustomIdType", "CustomId",
			"ChildList");
	static final List<String> VIDEO_SCREEN = List.of("Matrix", "Classing", "Geometries", "Sources",
			"Function", "GDTFSpec", "GDTFMode", "CastShadow", "Addresses", "Alignments", "CustomCommands",
			"Overwrites", "Connections", "ChildList", "FixtureID", "FixtureIDNumeric", "UnitNumber", "CustomIdType",
			"CustomId");
	static final List<String> PROJECTOR = List.of("Matrix", "Classing", "Geometries", "Projections",
			"GDTFSpec", "GDTFMode", "CastShadow", "Addresses", "Alignments", "CustomCommands", "Overwrites",
			"Connections", "ChildList", "FixtureID", "FixtureIDNumeric", "UnitNumber", "CustomIdType", "CustomId");
	static final List<String> GROUP = List.of("Matrix", "Classing", "ChildList");
	static final List<String> FOCUS_POINT = List.of("Matrix", "Classing", "Geometries");
	static final List<String> LAYER = List.of("Matrix", "ChildList");

	private ElementOrder() {
	}

	static List<String> forType(MvrSceneObject.Type type) {
		return switch (type) {
		case SCENE_OBJECT -> SCENE_OBJECT;
		case TRUSS -> TRUSS;
		case SUPPORT -> SUPPORT;
		case VIDEO_SCREEN -> VIDEO_SCREEN;
		case PROJECTOR -> PROJECTOR;
		};
	}

	/**
	 * @return The elements in the order the writer writes them: by their place in the order, elements the order
	 *         does not name at the end in their original order
	 */
	static List<RawXml> sort(List<String> order, List<RawXml> elements) {
		return elements.stream().sorted(Comparator.comparingInt(raw -> {
			int index = order.indexOf(raw.name());
			return index < 0 ? Integer.MAX_VALUE : index;
		})).toList();
	}

}
