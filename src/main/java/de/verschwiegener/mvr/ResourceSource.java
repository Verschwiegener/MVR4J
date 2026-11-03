package de.verschwiegener.mvr;

import java.io.IOException;
import java.io.InputStream;

/**
 * Opens a file that is written into an MVR archive, e.g. from disk or a database. Opened only while writing, so
 * large files are never held in memory.
 */
@FunctionalInterface
public interface ResourceSource {

	/**
	 * @return The content, closed by the writer
	 */
	InputStream open() throws IOException;

}
