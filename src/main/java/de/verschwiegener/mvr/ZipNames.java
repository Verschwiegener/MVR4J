package de.verschwiegener.mvr;

/**
 * Paths inside archives
 */
final class ZipNames {

	private ZipNames() {
	}

	/**
	 * Archives from Windows may use backslashes or start with "./"
	 */
	static String normalize(String name) {
		String path = name.replace('\\', '/');
		while (path.startsWith("./") || path.startsWith("/"))
			path = path.substring(path.startsWith("./") ? 2 : 1);
		return path;
	}

	/**
	 * @return false for names that could leave a folder when the archive is unpacked, e.g. "../x"
	 */
	static boolean isSafe(String normalized) {
		if (normalized.isEmpty() || normalized.indexOf(':') >= 0 || normalized.chars().anyMatch(c -> c < 0x20))
			return false;
		for (String part : normalized.split("/")) {
			if (part.equals(".."))
				return false;
		}
		return true;
	}

}
