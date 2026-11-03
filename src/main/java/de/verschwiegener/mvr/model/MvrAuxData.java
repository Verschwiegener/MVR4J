package de.verschwiegener.mvr.model;

import java.util.List;

/**
 * Content of {@code <AUXData>}: definitions the objects refer to by uuid
 *
 * @param other Elements the library does not model, e.g. MappingDefinition
 */
public record MvrAuxData(List<MvrClass> classes, List<MvrSymdef> symdefs, List<MvrPosition> positions,
		List<RawXml> other) {

	public static final MvrAuxData EMPTY = new MvrAuxData(List.of(), List.of(), List.of(), List.of());

	public MvrAuxData {
		classes = List.copyOf(classes);
		symdefs = List.copyOf(symdefs);
		positions = List.copyOf(positions);
		other = List.copyOf(other);
	}

	public boolean isEmpty() {
		return classes.isEmpty() && symdefs.isEmpty() && positions.isEmpty() && other.isEmpty();
	}

}
