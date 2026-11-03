package de.verschwiegener.mvr.xchange;

import java.io.IOException;
import java.io.InputStream;

/**
 * Takes a requested file while it arrives, see {@link MvrExchange#request}
 */
@FunctionalInterface
public interface FileReceiver<T> {

	/**
	 * @param data Content, ends after {@code size} bytes. Valid only during the call.
	 */
	T receive(InputStream data, long size) throws IOException;

}
