package de.verschwiegener.mvr.xchange;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

/**
 * Delivers the own files when another station requests them. Called on a thread of the library.
 */
@FunctionalInterface
public interface FileProvider {

	/**
	 * @param fileUuid {@link Commit#fileUuid()} of an own commit
	 * @return The content, exactly {@link Commit#fileSize()} bytes, closed by the library. Null if the file is no
	 *         longer available.
	 */
	InputStream open(UUID fileUuid) throws IOException;

}
