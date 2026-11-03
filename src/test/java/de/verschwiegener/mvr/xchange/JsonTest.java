package de.verschwiegener.mvr.xchange;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class JsonTest {

	@Test
	void writesAndParsesMessages() {
		Map<String, Object> message = new LinkedHashMap<>();
		message.put("Type", "MVR_COMMIT");
		message.put("FileSize", 123456789012L);
		message.put("OK", true);
		message.put("Comment", "Quote \" backslash \\ newline \n tab \t ü €");
		message.put("ForStationsUUID", List.of("A", "B"));
		message.put("Nothing", null);

		assertEquals(message, Json.parseObject(Json.write(message)));
	}

	@Test
	void readsWhatOtherProgramsWrite() {
		Map<String, Object> message = Json.parseObject("""
				{ "Type" : "MVR_JOIN_RET", "OK": "true", "verMajor": 1, "x": 1.5e2, "Commits": [ {"FileUUID": "a"} ],
				  "Name": "\\u00e4\\/" }""");
		assertEquals("MVR_JOIN_RET", message.get("Type"));
		assertEquals(1L, message.get("verMajor"));
		assertEquals(150.0, message.get("x"));
		assertEquals("ä/", message.get("Name"));
		assertEquals(List.of(Map.of("FileUUID", "a")), message.get("Commits"));
		assertEquals(true, Messages.ok(message));
	}

	@Test
	void rejectsBrokenJson() {
		assertThrows(IllegalArgumentException.class, () -> Json.parseObject("{\"a\": }"));
		assertThrows(IllegalArgumentException.class, () -> Json.parseObject("[1]"));
		assertThrows(IllegalArgumentException.class, () -> Json.parseObject("{\"a\": 1} x"));
		assertThrows(IllegalArgumentException.class, () -> Json.parseObject("{\"a\": \"open"));
	}

}
