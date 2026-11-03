package de.verschwiegener.mvr.xchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The JSON MVR-xchange needs: objects become {@code Map<String, Object>}, arrays {@code List<Object>}, numbers
 * {@code Long} or {@code Double}, plus {@code String}, {@code Boolean} and null
 */
final class Json {

	private static final int MAX_DEPTH = 64;

	private final String text;
	private int position;

	private Json(String text) {
		this.text = text;
	}

	/**
	 * @throws IllegalArgumentException if the text is no JSON object
	 */
	@SuppressWarnings("unchecked")
	static Map<String, Object> parseObject(String text) {
		Json json = new Json(text);
		json.skipWhitespace();
		Object value = json.value(0);
		json.skipWhitespace();
		if (json.position != text.length())
			throw json.error("Text after the JSON value");
		if (!(value instanceof Map<?, ?> map))
			throw new IllegalArgumentException("Not a JSON object");
		return (Map<String, Object>) map;
	}

	static String write(Object value) {
		StringBuilder out = new StringBuilder();
		write(value, out);
		return out.toString();
	}

	private Object value(int depth) {
		if (depth > MAX_DEPTH)
			throw error("Nested too deep");
		if (position >= text.length())
			throw error("Unexpected end");
		char c = text.charAt(position);
		return switch (c) {
		case '{' -> object(depth);
		case '[' -> array(depth);
		case '"' -> string();
		case 't' -> literal("true", Boolean.TRUE);
		case 'f' -> literal("false", Boolean.FALSE);
		case 'n' -> literal("null", null);
		default -> number();
		};
	}

	private Map<String, Object> object(int depth) {
		Map<String, Object> map = new LinkedHashMap<>();
		position++;
		skipWhitespace();
		if (peek('}')) {
			position++;
			return map;
		}
		while (true) {
			skipWhitespace();
			if (!peek('"'))
				throw error("Expected a key");
			String key = string();
			skipWhitespace();
			expect(':');
			skipWhitespace();
			map.put(key, value(depth + 1));
			skipWhitespace();
			if (peek(',')) {
				position++;
				continue;
			}
			expect('}');
			return map;
		}
	}

	private List<Object> array(int depth) {
		List<Object> list = new ArrayList<>();
		position++;
		skipWhitespace();
		if (peek(']')) {
			position++;
			return list;
		}
		while (true) {
			skipWhitespace();
			list.add(value(depth + 1));
			skipWhitespace();
			if (peek(',')) {
				position++;
				continue;
			}
			expect(']');
			return list;
		}
	}

	private String string() {
		position++;
		StringBuilder out = new StringBuilder();
		while (true) {
			if (position >= text.length())
				throw error("Unclosed string");
			char c = text.charAt(position++);
			if (c == '"')
				return out.toString();
			if (c != '\\') {
				out.append(c);
				continue;
			}
			if (position >= text.length())
				throw error("Unclosed string");
			char escaped = text.charAt(position++);
			switch (escaped) {
			case '"', '\\', '/' -> out.append(escaped);
			case 'b' -> out.append('\b');
			case 'f' -> out.append('\f');
			case 'n' -> out.append('\n');
			case 'r' -> out.append('\r');
			case 't' -> out.append('\t');
			case 'u' -> {
				if (position + 4 > text.length())
					throw error("Broken unicode escape");
				try {
					out.append((char) Integer.parseInt(text.substring(position, position + 4), 16));
				} catch (NumberFormatException e) {
					throw error("Broken unicode escape");
				}
				position += 4;
			}
			default -> throw error("Unknown escape \\" + escaped);
			}
		}
	}

	private Object number() {
		int start = position;
		while (position < text.length() && "+-0123456789.eE".indexOf(text.charAt(position)) >= 0)
			position++;
		String number = text.substring(start, position);
		if (number.isEmpty())
			throw error("Unexpected character " + text.charAt(start));
		try {
			if (number.indexOf('.') < 0 && number.indexOf('e') < 0 && number.indexOf('E') < 0)
				return Long.parseLong(number);
			return Double.parseDouble(number);
		} catch (NumberFormatException e) {
			throw error("Not a number: " + number);
		}
	}

	private Object literal(String literal, Object value) {
		if (!text.startsWith(literal, position))
			throw error("Unexpected character " + text.charAt(position));
		position += literal.length();
		return value;
	}

	private boolean peek(char c) {
		return position < text.length() && text.charAt(position) == c;
	}

	private void expect(char c) {
		if (!peek(c))
			throw error("Expected " + c);
		position++;
	}

	private void skipWhitespace() {
		while (position < text.length() && Character.isWhitespace(text.charAt(position)))
			position++;
	}

	private IllegalArgumentException error(String message) {
		return new IllegalArgumentException(message + " at position " + position + " of JSON");
	}

	private static void write(Object value, StringBuilder out) {
		switch (value) {
		case null -> out.append("null");
		case String string -> string(string, out);
		case Boolean bool -> out.append(bool);
		case Integer number -> out.append(number);
		case Long number -> out.append(number);
		case Number number -> {
			double d = number.doubleValue();
			if (!Double.isFinite(d))
				throw new IllegalArgumentException("JSON has no " + d);
			out.append(d == Math.rint(d) && Math.abs(d) < 1e15 ? Long.toString((long) d) : Double.toString(d));
		}
		case Map<?, ?> map -> {
			out.append('{');
			boolean first = true;
			for (Map.Entry<?, ?> entry : map.entrySet()) {
				if (!first)
					out.append(',');
				first = false;
				string(String.valueOf(entry.getKey()), out);
				out.append(':');
				write(entry.getValue(), out);
			}
			out.append('}');
		}
		case Iterable<?> list -> {
			out.append('[');
			boolean first = true;
			for (Object item : list) {
				if (!first)
					out.append(',');
				first = false;
				write(item, out);
			}
			out.append(']');
		}
		default -> string(value.toString(), out);
		}
	}

	private static void string(String text, StringBuilder out) {
		out.append('"');
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			switch (c) {
			case '"' -> out.append("\\\"");
			case '\\' -> out.append("\\\\");
			case '\n' -> out.append("\\n");
			case '\r' -> out.append("\\r");
			case '\t' -> out.append("\\t");
			default -> {
				if (c < 0x20)
					out.append(String.format("\\u%04x", (int) c));
				else
					out.append(c);
			}
			}
		}
		out.append('"');
	}

}
