package de.verschwiegener.mvr.xchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The JSON messages of MVR-xchange. Reading is tolerant: programs write "OK" as boolean or text, uuids in upper or
 * lower case, numbers as numbers or text.
 */
final class Messages {

	static final String TYPE = "Type";
	static final String JOIN = "MVR_JOIN";
	static final String JOIN_RET = "MVR_JOIN_RET";
	static final String LEAVE = "MVR_LEAVE";
	static final String LEAVE_RET = "MVR_LEAVE_RET";
	static final String COMMIT = "MVR_COMMIT";
	static final String COMMIT_RET = "MVR_COMMIT_RET";
	static final String REQUEST = "MVR_REQUEST";
	static final String REQUEST_RET = "MVR_REQUEST_RET";
	static final String NEW_SESSION_HOST = "MVR_NEW_SESSION_HOST";
	static final String NEW_SESSION_HOST_RET = "MVR_NEW_SESSION_HOST_RET";

	static final int VERSION_MAJOR = 1;
	static final int VERSION_MINOR = 6;

	private Messages() {
	}

	static Map<String, Object> join(ExchangeConfig config, List<Commit> commits) {
		Map<String, Object> message = message(JOIN);
		station(message, config);
		message.put("Commits", commits(commits));
		return message;
	}

	static Map<String, Object> joinReturn(ExchangeConfig config, List<Commit> commits) {
		Map<String, Object> message = ok(JOIN_RET, true, "");
		station(message, config);
		message.put("Commits", commits(commits));
		return message;
	}

	static Map<String, Object> leave(UUID station) {
		Map<String, Object> message = message(LEAVE);
		message.put("FromStationUUID", uuid(station));
		return message;
	}

	static Map<String, Object> commit(Commit commit) {
		Map<String, Object> message = message(COMMIT);
		message.put("verMajor", commit.versionMajor());
		message.put("verMinor", commit.versionMinor());
		message.put("FileSize", commit.fileSize());
		message.put("FileUUID", uuid(commit.fileUuid()));
		message.put("StationUUID", uuid(commit.station()));
		message.put("ForStationsUUID", commit.forStations().stream().map(Messages::uuid).toList());
		message.put("Comment", commit.comment());
		message.put("FileName", commit.fileName());
		return message;
	}

	/**
	 * @param from Stations that may deliver the file
	 */
	static Map<String, Object> request(UUID fileUuid, List<UUID> from) {
		Map<String, Object> message = message(REQUEST);
		message.put("FileUUID", fileUuid == null ? "" : uuid(fileUuid));
		message.put("FromStationUUID", from.stream().map(Messages::uuid).toList());
		return message;
	}

	static Map<String, Object> ok(String type, boolean ok, String text) {
		Map<String, Object> message = message(type);
		message.put("OK", ok);
		message.put("Message", text);
		return message;
	}

	private static Map<String, Object> message(String type) {
		Map<String, Object> message = new LinkedHashMap<>();
		message.put(TYPE, type);
		return message;
	}

	private static void station(Map<String, Object> message, ExchangeConfig config) {
		message.put("Provider", config.provider());
		message.put("StationName", config.stationName());
		message.put("StationUUID", uuid(config.stationUuid()));
		message.put("verMajor", VERSION_MAJOR);
		message.put("verMinor", VERSION_MINOR);
	}

	private static List<Object> commits(List<Commit> commits) {
		return new ArrayList<>(commits.stream().map(Messages::commit).toList());
	}

	/**
	 * Upper case like most programs write it
	 */
	static String uuid(UUID uuid) {
		return uuid.toString().toUpperCase(Locale.ROOT);
	}

	static String type(Map<String, Object> message) {
		return text(message, TYPE);
	}

	static String text(Map<String, Object> message, String key) {
		Object value = message.get(key);
		return value == null ? "" : value.toString();
	}

	/**
	 * @return true for {@code true} and {@code "true"}, also without "OK" (some programs leave it out on success)
	 */
	static boolean ok(Map<String, Object> message) {
		Object value = message.get("OK");
		return value == null || Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(value.toString());
	}

	/**
	 * @return null if the value is missing or no uuid
	 */
	static UUID uuid(Map<String, Object> message, String key) {
		return parseUuid(message.get(key));
	}

	static UUID parseUuid(Object value) {
		if (value == null || value.toString().isBlank())
			return null;
		try {
			return UUID.fromString(value.toString().strip());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	static long number(Map<String, Object> message, String key, long fallback) {
		Object value = message.get(key);
		if (value instanceof Number number)
			return number.longValue();
		if (value != null) {
			try {
				return Long.parseLong(value.toString().strip());
			} catch (NumberFormatException e) {
				return fallback;
			}
		}
		return fallback;
	}

	static List<UUID> uuids(Map<String, Object> message, String key) {
		List<UUID> uuids = new ArrayList<>();
		Object value = message.get(key);
		if (value instanceof List<?> list) {
			for (Object item : list) {
				UUID uuid = parseUuid(item);
				if (uuid != null)
					uuids.add(uuid);
			}
		} else {
			UUID uuid = parseUuid(value);
			if (uuid != null)
				uuids.add(uuid);
		}
		return uuids;
	}

	/**
	 * @param station Used if the commit names no station, e.g. inside a JOIN_RET of that station
	 * @return null if the commit has no valid FileUUID
	 */
	static Commit parseCommit(Map<String, Object> message, UUID station) {
		UUID fileUuid = uuid(message, "FileUUID");
		UUID from = Objects.requireNonNullElse(uuid(message, "StationUUID"), station);
		if (fileUuid == null || from == null)
			return null;
		return new Commit(fileUuid, from, text(message, "FileName"), text(message, "Comment"),
				Math.max(0, number(message, "FileSize", 0)), (int) number(message, "verMajor", VERSION_MAJOR),
				(int) number(message, "verMinor", VERSION_MINOR), uuids(message, "ForStationsUUID"));
	}

	@SuppressWarnings("unchecked")
	static List<Commit> parseCommits(Map<String, Object> message, UUID station) {
		List<Commit> commits = new ArrayList<>();
		if (message.get("Commits") instanceof List<?> list) {
			for (Object item : list) {
				if (item instanceof Map<?, ?> map) {
					Commit commit = parseCommit((Map<String, Object>) map, station);
					if (commit != null)
						commits.add(commit);
				}
			}
		}
		return commits;
	}

}
