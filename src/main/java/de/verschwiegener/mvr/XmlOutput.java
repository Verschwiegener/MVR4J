package de.verschwiegener.mvr;

import java.io.IOException;
import java.io.Writer;

import de.verschwiegener.mvr.model.RawXml;

/**
 * Writes indented XML without a DOM. Attributes are given as name/value pairs, pairs with a null value are left
 * out. Characters XML 1.0 does not allow are dropped.
 */
final class XmlOutput {

	private static final String INDENT = "  ";

	private final Writer out;
	private int depth;

	XmlOutput(Writer out) {
		this.out = out;
	}

	void declaration() throws IOException {
		out.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n");
	}

	void start(String name, String... attributes) throws IOException {
		indent();
		out.write('<');
		out.write(name);
		attributes(attributes);
		out.write(">\n");
		depth++;
	}

	void end(String name) throws IOException {
		depth--;
		indent();
		out.write("</");
		out.write(name);
		out.write(">\n");
	}

	void empty(String name, String... attributes) throws IOException {
		indent();
		out.write('<');
		out.write(name);
		attributes(attributes);
		out.write("/>\n");
	}

	/**
	 * Element with text content, empty element if the text is empty
	 */
	void text(String name, String text, String... attributes) throws IOException {
		if (text.isEmpty()) {
			empty(name, attributes);
			return;
		}
		indent();
		out.write('<');
		out.write(name);
		attributes(attributes);
		out.write('>');
		out.write(escapeText(text));
		out.write("</");
		out.write(name);
		out.write(">\n");
	}

	void raw(RawXml xml) throws IOException {
		indent();
		out.write(xml.xml());
		out.write('\n');
	}

	void flush() throws IOException {
		out.flush();
	}

	private void attributes(String... attributes) throws IOException {
		if (attributes.length % 2 != 0)
			throw new IllegalArgumentException("Attributes must be name/value pairs");
		for (int i = 0; i < attributes.length; i += 2) {
			if (attributes[i + 1] == null)
				continue;
			out.write(' ');
			out.write(attributes[i]);
			out.write("=\"");
			out.write(escapeAttribute(attributes[i + 1]));
			out.write('"');
		}
	}

	private void indent() throws IOException {
		for (int i = 0; i < depth; i++)
			out.write(INDENT);
	}

	static String escapeText(String text) {
		return escape(text, false);
	}

	static String escapeAttribute(String text) {
		return escape(text, true);
	}

	private static String escape(String text, boolean attribute) {
		StringBuilder escaped = new StringBuilder(text.length() + 8);
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			switch (c) {
			case '&' -> escaped.append("&amp;");
			case '<' -> escaped.append("&lt;");
			case '>' -> escaped.append("&gt;");
			case '"' -> escaped.append(attribute ? "&quot;" : "\"");
			case '\n' -> escaped.append(attribute ? "&#10;" : "\n");
			case '\r' -> escaped.append("&#13;");
			case '\t' -> escaped.append(attribute ? "&#9;" : "\t");
			default -> {
				if (isAllowed(c, text, i))
					escaped.append(c);
			}
			}
		}
		return escaped.toString();
	}

	/**
	 * XML 1.0 forbids most control characters and unpaired surrogates
	 */
	private static boolean isAllowed(char c, String text, int index) {
		if (c < 0x20 || c == 0xfffe || c == 0xffff)
			return false;
		if (Character.isHighSurrogate(c))
			return index + 1 < text.length() && Character.isLowSurrogate(text.charAt(index + 1));
		if (Character.isLowSurrogate(c))
			return index > 0 && Character.isHighSurrogate(text.charAt(index - 1));
		return true;
	}

}
