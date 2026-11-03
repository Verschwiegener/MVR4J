package de.verschwiegener.mvr.xchange;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A version of an MVR file a station offers
 *
 * @param fileUuid    Identity of this version, other stations request the file by it
 * @param station     Station that offers it
 * @param fileName    Suggested file name, e.g. "Rig.mvr", empty if none
 * @param comment     What changed, written by the user
 * @param fileSize    Size in bytes
 * @param forStations Stations the version is meant for, empty for all
 */
public record Commit(UUID fileUuid, UUID station, String fileName, String comment, long fileSize, int versionMajor,
		int versionMinor, List<UUID> forStations) {

	public Commit {
		Objects.requireNonNull(fileUuid, "fileUuid");
		Objects.requireNonNull(station, "station");
		fileName = Objects.requireNonNullElse(fileName, "");
		comment = Objects.requireNonNullElse(comment, "");
		if (fileSize < 0)
			throw new IllegalArgumentException("fileSize must not be negative");
		forStations = List.copyOf(forStations);
	}

	/**
	 * An MVR 1.6 file for all stations
	 */
	public static Commit of(UUID fileUuid, UUID station, String fileName, String comment, long fileSize) {
		return new Commit(fileUuid, station, fileName, comment, fileSize, 1, 6, List.of());
	}

	public boolean isFor(UUID station) {
		return forStations.isEmpty() || forStations.contains(station);
	}

}
