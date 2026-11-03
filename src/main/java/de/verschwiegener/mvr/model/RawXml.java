package de.verschwiegener.mvr.model;

import java.util.Objects;

/**
 * An XML element the library does not model in detail, kept as text so it is written again unchanged: UserData,
 * mappings, connections, elements of newer MVR versions. The reader stores it compact (no whitespace between
 * elements, attributes sorted by name), so the same content gives the same text.
 *
 * @param xml The element including its children, e.g. {@code <Gobo rotation="32.5">image.png</Gobo>}
 */
public record RawXml(String xml) {

	public RawXml {
		Objects.requireNonNull(xml, "xml");
		if (!xml.startsWith("<") || !xml.endsWith(">"))
			throw new IllegalArgumentException("Not an XML element: " + xml);
	}

	/**
	 * @return Name of the element, e.g. "Gobo"
	 */
	public String name() {
		int end = 1;
		while (end < xml.length() && !isEnd(xml.charAt(end)))
			end++;
		return xml.substring(1, end);
	}

	private static boolean isEnd(char c) {
		return Character.isWhitespace(c) || c == '>' || c == '/';
	}

	@Override
	public String toString() {
		return xml;
	}

}
