package de.verschwiegener.mvr;

import java.io.IOException;
import java.io.InputStream;

/**
 * Receives the files of an MVR archive while it is read as stream, see
 * {@link MvrReader#read(InputStream, ResourceHandler)}
 */
@FunctionalInterface
public interface ResourceHandler {

	/**
	 * Called once per file in the order of the archive, on the thread that reads. GeneralSceneDescription.xml is
	 * not passed here.
	 *
	 * @param name Path in the archive, e.g. "Robe@Robin Spiider.gdtf" or "truss.3ds"
	 * @param data Content of the file. It is only valid during the call, what is not read is skipped. Closing it
	 *             does not close the archive.
	 */
	void resource(String name, InputStream data) throws IOException;

	/**
	 * @return A handler that skips all files
	 */
	static ResourceHandler ignore() {
		return (name, data) -> {
		};
	}

}
