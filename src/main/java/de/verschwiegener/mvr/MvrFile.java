package de.verschwiegener.mvr;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;

import de.verschwiegener.mvr.model.MvrScene;

/**
 * Result of reading an MVR file: the scene, the names of the other files in the archive and the problems that were
 * tolerated. Immutable.
 *
 * @param resourceNames Paths of all files except GeneralSceneDescription.xml
 * @param warnings      Problems that were tolerated while reading, e.g. a broken matrix or an unknown element.
 *                      Empty for a clean file.
 */
public record MvrFile(MvrScene scene, SortedSet<String> resourceNames, List<String> warnings) {

	private static final String GDTF_EXTENSION = ".gdtf";

	public MvrFile {
		Objects.requireNonNull(scene, "scene");
		resourceNames = Collections.unmodifiableSortedSet(new TreeSet<>(resourceNames));
		warnings = List.copyOf(warnings);
	}

	/**
	 * Finds the file a GDTFSpec or Geometry3D refers to. Programs write these names differently: with or without
	 * the extension ".gdtf", with other upper and lower case, or with a folder.
	 *
	 * @return The name in {@link #resourceNames()}, empty if the archive has no such file
	 */
	public Optional<String> resource(String reference) {
		if (reference == null || reference.isBlank())
			return Optional.empty();
		String name = ZipNames.normalize(reference.strip());
		for (String candidate : List.of(name, name + GDTF_EXTENSION)) {
			if (resourceNames.contains(candidate))
				return Optional.of(candidate);
		}
		for (String candidate : List.of(name, name + GDTF_EXTENSION)) {
			for (String resource : resourceNames) {
				if (resource.equalsIgnoreCase(candidate) || fileName(resource).equalsIgnoreCase(candidate))
					return Optional.of(resource);
			}
		}
		return Optional.empty();
	}

	/**
	 * @return The name a GDTFSpec most likely means if the file is not in the archive: with the extension ".gdtf"
	 */
	public static String gdtfFileName(String gdtfSpec) {
		String name = ZipNames.normalize(gdtfSpec.strip());
		return name.toLowerCase(Locale.ROOT).endsWith(GDTF_EXTENSION) ? name : name + GDTF_EXTENSION;
	}

	private static String fileName(String path) {
		return path.substring(path.lastIndexOf('/') + 1);
	}

}
