package de.verschwiegener.mvr;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;

import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

import de.verschwiegener.mvr.model.MvrAddress;
import de.verschwiegener.mvr.model.MvrAuxData;
import de.verschwiegener.mvr.model.MvrColor;
import de.verschwiegener.mvr.model.MvrFixture;
import de.verschwiegener.mvr.model.MvrFocusPoint;
import de.verschwiegener.mvr.model.MvrGeometry;
import de.verschwiegener.mvr.model.MvrGroupObject;
import de.verschwiegener.mvr.model.MvrLayer;
import de.verschwiegener.mvr.model.MvrMatrix;
import de.verschwiegener.mvr.model.MvrScene;
import de.verschwiegener.mvr.model.MvrSceneObject;

class MvrWriterTest {

	private static final MvrReader READER = MvrReader.create();
	private static final MvrWriter WRITER = MvrWriter.create();

	private static byte[] write(MvrScene scene, Map<String, byte[]> files) throws IOException {
		Map<String, ResourceSource> resources = new LinkedHashMap<>();
		files.forEach((name, data) -> resources.put(name, () -> new ByteArrayInputStream(data)));
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		WRITER.write(scene, resources, out);
		return out.toByteArray();
	}

	private static MvrFile read(byte[] archive, Map<String, byte[]> files) throws IOException {
		return READER.read(new ByteArrayInputStream(archive), (name, data) -> files.put(name, data.readAllBytes()));
	}

	/**
	 * Read, write and read again gives the same model, including everything the library only keeps
	 */
	@Test
	void roundTripKeepsEverything() throws IOException {
		Map<String, byte[]> files = new LinkedHashMap<>();
		MvrFile original = read(TestMvr.archive(), files);

		Map<String, byte[]> written = new LinkedHashMap<>();
		MvrFile again = read(write(original.scene(), files), written);

		assertEquals(original.scene(), again.scene());
		assertEquals(List.of(), again.warnings());
		assertEquals(files.keySet(), written.keySet());
		assertArrayEquals(TestMvr.SPOT_DATA, written.get(TestMvr.SPOT_GDTF));
	}

	@Test
	void sameSceneGivesTheSameFile() throws IOException {
		MvrScene scene = read(TestMvr.archive(), new LinkedHashMap<>()).scene();
		Map<String, byte[]> files = Map.of("a.gdtf", new byte[] { 1, 2, 3 });

		assertArrayEquals(write(scene, files), write(scene, files));
	}

	@Test
	void writtenFileFollowsTheSchema() throws IOException, SAXException {
		UUID focus = UUID.randomUUID();
		MvrFixture spot = MvrFixture.builder(UUID.randomUUID(), "Spot <1> & \"2\"")
				.matrix(new MvrMatrix(0, 1, 0, -1, 0, 0, 0, 0, 1, 1234.5, -0.000001, 6000)).gdtf("Robe@Spot.gdtf", "Std")
				.fixtureId(7).focus(focus).color(MvrColor.WHITE).addresses(new MvrAddress(0, 1), MvrAddress.of(1, 3, 1))
				.build();
		MvrSceneObject truss = MvrSceneObject.builder(MvrSceneObject.Type.TRUSS, UUID.randomUUID(), "Truss")
				.matrix(MvrMatrix.translation(0, 0, 5000)).geometry(new MvrGeometry.Geometry3D("truss.3ds"))
				.child(spot).build();
		MvrGroupObject group = new MvrGroupObject(UUID.randomUUID(), "Group", MvrMatrix.IDENTITY, List.of(truss));
		MvrLayer layer = new MvrLayer(UUID.randomUUID(), "Layer",
				List.of(group, new MvrFocusPoint(focus, "Focus", MvrMatrix.translation(0, 3000, 0))));
		MvrScene scene = MvrScene.of("ZeusLightingX", "0.1", List.of(layer), MvrAuxData.EMPTY);

		ByteArrayOutputStream xml = new ByteArrayOutputStream();
		WRITER.writeDescription(scene, xml);
		URL schema = getClass().getResource("/mvr.xsd");
		SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI).newSchema(schema).newValidator()
				.validate(new StreamSource(new ByteArrayInputStream(xml.toByteArray())));

		String text = xml.toString(StandardCharsets.UTF_8);
		assertTrue(text.contains("{0,1,0}{-1,0,0}{0,0,1}{1234.5,-0.000001,6000}"), text);
		assertEquals(scene, READER.readDescription(new ByteArrayInputStream(xml.toByteArray())).scene());
	}

	@Test
	void unusableFileNamesAreRefused() {
		MvrScene scene = MvrScene.of("Test", "1", List.of(), MvrAuxData.EMPTY);
		assertThrows(MvrException.class, () -> write(scene, Map.of("../x.gdtf", new byte[0])));
		assertThrows(MvrException.class, () -> write(scene, Map.of(MvrReader.DESCRIPTION, new byte[0])));
		assertThrows(MvrException.class, () -> write(scene, Map.of("a\\b.gdtf", new byte[0])));
	}

	@Test
	void theStreamIsNotClosed() throws IOException {
		boolean[] closed = { false };
		ByteArrayOutputStream out = new ByteArrayOutputStream() {
			@Override
			public void close() {
				closed[0] = true;
			}
		};
		WRITER.write(MvrScene.of("Test", "1", List.of(), MvrAuxData.EMPTY), Map.of(), out);
		assertFalse(closed[0]);
		assertEquals(0, read(out.toByteArray(), new LinkedHashMap<>()).scene().layers().size());
	}

}
