package de.verschwiegener.mvr;

import java.io.IOException;

/**
 * An MVR file can not be read or written. The message names the element or line the problem occurs in, e.g.
 * "GeneralSceneDescription.xml line 12: ...".
 */
public class MvrException extends IOException {

	private static final long serialVersionUID = 1L;

	public MvrException(String message) {
		super(message);
	}

	public MvrException(String message, Throwable cause) {
		super(message, cause);
	}

}
