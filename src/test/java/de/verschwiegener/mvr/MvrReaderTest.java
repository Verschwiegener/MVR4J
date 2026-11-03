package de.verschwiegener.mvr;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.verschwiegener.mvr.model.MvrAddress;
import de.verschwiegener.mvr.model.MvrColor;
import de.verschwiegener.mvr.model.MvrFixture;
import de.verschwiegener.mvr.model.MvrFocusPoint;
import de.verschwiegener.mvr.model.MvrGeometry;
import de.verschwiegener.mvr.model.MvrGroupObject;
import de.verschwiegener.mvr.model.MvrLayer;
import de.verschwiegener.mvr.model.MvrMatrix;
import de.verschwiegener.mvr.model.MvrScene;
import de.verschwiegener.mvr.model.MvrSceneObject;

class MvrReaderTest {

	private static final MvrReader READER = MvrReader.create();

	private static MvrFile read(byte[] archive, Map<String, byte[]> files) throws IOException {
		return READER.read(new ByteArrayInputStream(archive), (name, data) -> files.put(name, data.readAllBytes()));
	}

	private static MvrFile read(byte[] archive) throws IOException {
		return read(archive, new LinkedHashMap<>());
	}

	private static MvrFixture fixture(MvrScene scene, String uuid) {
		return scene.fixtures().stream().map(placement -> (MvrFixture) placement.object())
				.filter(fixture -> fixture.uuid().equals(UUID.fromString(uuid))).findFirst().orElseThrow();
	}

	@Test
	void readsTheSceneAndHandsOverTheFiles() throws IOException {
		Map<String, byte[]> files = new LinkedHashMap<>();
		MvrFile file = read(TestMvr.archive(), files);

		assertEquals(List.of(TestMvr.SPOT_GDTF, "Robe@Wash.gdtf", "truss.3ds"), List.copyOf(files.keySet()));
		assertArrayEquals(TestMvr.SPOT_DATA, files.get(TestMvr.SPOT_GDTF));
		assertEquals(files.keySet(), file.resourceNames());
		assertEquals(List.of(), file.warnings());

		MvrScene scene = file.scene();
		assertEquals(1, scene.versionMajor());
		assertEquals(6, scene.versionMinor());
		assertEquals("Test", scene.provider());
		MvrLayer layer = scene.layers().get(0);
		assertEquals("Rig", layer.name());
		assertEquals(UUID.fromString(TestMvr.LAYER), layer.uuid());
		assertEquals(4, layer.children().size());
		assertInstanceOf(MvrGroupObject.class, layer.children().get(0));
		assertInstanceOf(MvrFocusPoint.class, layer.children().get(3));
	}

	@Test
	void readsAllFieldsOfAFixture() throws IOException {
		MvrFixture spot = fixture(read(TestMvr.archive()).scene(), TestMvr.SPOT);

		assertEquals("Spot 1", spot.name());
		assertEquals(TestMvr.SPOT_GDTF, spot.gdtfSpec());
		assertEquals("Standard", spot.gdtfMode());
		assertEquals("101", spot.fixtureId());
		assertEquals(101, spot.fixtureIdNumeric());
		assertEquals(3, spot.unitNumber());
		assertEquals(UUID.fromString(TestMvr.FOCUS), spot.focus());
		assertEquals(UUID.fromString(TestMvr.CLASS), spot.classing());
		assertEquals(new MvrColor(0.3127, 0.329, 100), spot.color());
		assertEquals(new MvrMatrix(0, 1, 0, -1, 0, 0, 0, 0, 1, 0, 500, 6000), spot.matrix());
		assertEquals(List.of(new MvrAddress(0, 513), MvrAddress.of(1, 2, 10)), spot.addresses().dmx());
		assertEquals(1, spot.addresses().networks().size());
		// not modelled, kept
		assertEquals(List.of("CastShadow", "Mappings"), spot.other().stream().map(raw -> raw.name()).toList());
	}

	@Test
	void placementsMultiplyTheMatricesOfAllParents() throws IOException {
		MvrScene scene = read(TestMvr.archive()).scene();

		Map<UUID, MvrScene.Placement> fixtures = new LinkedHashMap<>();
		scene.fixtures().forEach(placement -> fixtures.put(placement.object().uuid(), placement));
		assertEquals(List.of(UUID.fromString(TestMvr.SPOT), UUID.fromString(TestMvr.WASH),
				UUID.fromString(TestMvr.CHILD)), List.copyOf(fixtures.keySet()));

		// group offset 1000 in x, the rotation of the spot stays
		assertEquals(new MvrMatrix(0, 1, 0, -1, 0, 0, 0, 0, 1, 1000, 500, 6000),
				fixtures.get(UUID.fromString(TestMvr.SPOT)).globalMatrix());
		assertEquals(MvrMatrix.translation(100, 0, 4800), fixtures.get(UUID.fromString(TestMvr.CHILD)).globalMatrix());
		assertInstanceOf(MvrSceneObject.class, fixtures.get(UUID.fromString(TestMvr.CHILD)).parent());
		assertNull(fixtures.get(UUID.fromString(TestMvr.WASH)).parent());
	}

	@Test
	void readsSceneObjectsAndAuxData() throws IOException {
		MvrScene scene = read(TestMvr.archive()).scene();

		MvrSceneObject truss = (MvrSceneObject) scene.layers().get(0).children().get(2);
		assertEquals(MvrSceneObject.Type.TRUSS, truss.type());
		MvrGeometry.Symbol symbol = assertInstanceOf(MvrGeometry.Symbol.class, truss.geometries().get(0));
		assertEquals(List.of(new MvrGeometry.Geometry3D("truss.3ds")),
				scene.symdef(symbol.symdef()).orElseThrow().geometries());
		assertEquals("Lights", scene.classing(UUID.fromString(TestMvr.CLASS)).orElseThrow().name());
		assertEquals("MappingDefinition", scene.auxData().other().get(0).name());
		assertTrue(scene.userData().xml().contains("<Setting key=\"a\">b &amp; c</Setting>"),
				scene.userData().xml());
	}

	@Test
	void findsFilesWrittenWithoutExtensionOrInOtherCase() throws IOException {
		MvrFile file = read(TestMvr.archive());
		MvrFixture wash = fixture(file.scene(), TestMvr.WASH);

		assertEquals("Robe@Wash", wash.gdtfSpec());
		assertEquals(Optional.of("Robe@Wash.gdtf"), file.resource(wash.gdtfSpec()));
		assertEquals(Optional.of(TestMvr.SPOT_GDTF), file.resource("robe@spot.GDTF"));
		assertEquals(Optional.empty(), file.resource("Missing.gdtf"));
		assertEquals(Optional.empty(), file.resource(null));
		assertEquals("Robe@Wash.gdtf", MvrFile.gdtfFileName("Robe@Wash"));
		assertEquals("Robe@Wash.GDTF", MvrFile.gdtfFileName("Robe@Wash.GDTF"));
	}

	@Test
	void addressZeroMeansNotPatched() throws IOException {
		MvrFixture wash = fixture(read(TestMvr.archive()).scene(), TestMvr.WASH);

		MvrAddress address = wash.addresses().dmx().get(0);
		assertFalse(address.isPatched());
		assertEquals(0, address.universe());
		assertEquals("A", wash.fixtureId());
	}

	@Test
	void addressesInBothNotations() {
		assertEquals(new MvrAddress(0, 513), MvrAddress.parse(0, "513"));
		assertEquals(new MvrAddress(0, 513), MvrAddress.parse(0, "2.1"));
		assertEquals(2, MvrAddress.parse(0, "1024").universe());
		assertEquals(512, MvrAddress.parse(0, "1024").address());
		assertThrows(IllegalArgumentException.class, () -> MvrAddress.parse(0, "1.513"));
		assertThrows(IllegalArgumentException.class, () -> MvrAddress.parse(0, "x"));
	}

	@Test
	void openReadsTheSameAsTheStream(@TempDir Path dir) throws IOException {
		Path path = dir.resolve("Rig.mvr");
		Files.write(path, TestMvr.archive());

		try (MvrArchive archive = READER.open(path)) {
			assertEquals(read(TestMvr.archive()), archive.file());
			try (InputStream in = archive.openResource(TestMvr.SPOT_GDTF)) {
				assertArrayEquals(TestMvr.SPOT_DATA, in.readAllBytes());
			}
			assertThrows(java.nio.file.NoSuchFileException.class, () -> archive.openResource("x.gdtf"));
		}
	}

	@Test
	void brokenValuesBecomeWarnings() throws IOException {
		String xml = """
				<GeneralSceneDescription verMajor="1" verMinor="6">
				  <Scene><Layers><Layer name="L" uuid="not-a-uuid"><ChildList>
				    <Fixture name="F" uuid="22222222-2222-2222-2222-222222222222">
				      <Matrix>{1,0}{0,1,0}</Matrix>
				      <FixtureIDNumeric>x</FixtureIDNumeric>
				      <Addresses><Address break="0">abc</Address></Addresses>
				      <Focus>nope</Focus>
				    </Fixture>
				    <Rigging name="New" uuid="33333333-3333-3333-3333-333333333333"><Anything/></Rigging>
				  </ChildList></Layer></Layers></Scene>
				</GeneralSceneDescription>
				""";
		MvrFile file = read(TestMvr.description(xml));

		assertEquals(6, file.warnings().size(), String.join("\n", file.warnings()));
		MvrLayer layer = file.scene().layers().get(0);
		// a generated uuid stays the same on every read
		assertEquals(layer.uuid(), read(TestMvr.description(xml)).scene().layers().get(0).uuid());
		MvrFixture fixture = (MvrFixture) layer.children().get(0);
		assertEquals(MvrMatrix.IDENTITY, fixture.matrix());
		assertEquals(0, fixture.fixtureIdNumeric());
		assertTrue(fixture.addresses().dmx().isEmpty());
		assertNull(fixture.focus());
		assertTrue(file.warnings().get(1).startsWith("Fixture \"F\": "), file.warnings().get(1));
	}

	@Test
	void trailingNulBytesAreIgnored() throws IOException {
		byte[] xml = ("<GeneralSceneDescription verMajor=\"1\" verMinor=\"5\"><Scene><Layers/></Scene>"
				+ "</GeneralSceneDescription>\0").getBytes(StandardCharsets.UTF_8);
		MvrFile file = read(TestMvr.zip(Map.of(MvrReader.DESCRIPTION, xml)));

		assertEquals(5, file.scene().versionMinor());
		assertTrue(file.scene().layers().isEmpty());
	}

	@Test
	void invalidFilesFailWithAClearMessage() {
		MvrException missing = assertThrows(MvrException.class,
				() -> read(TestMvr.zip(Map.of("a.gdtf", new byte[] { 1 }))));
		assertTrue(missing.getMessage().contains("GeneralSceneDescription.xml is missing"), missing.getMessage());

		MvrException noZip = assertThrows(MvrException.class, () -> read("hello".getBytes(StandardCharsets.UTF_8)));
		assertTrue(noZip.getMessage().startsWith("Not an MVR file"), noZip.getMessage());

		MvrException broken = assertThrows(MvrException.class,
				() -> read(TestMvr.description("<GeneralSceneDescription>\n<Scene>")));
		assertTrue(broken.getMessage().startsWith("GeneralSceneDescription.xml line"), broken.getMessage());

		MvrException wrongRoot = assertThrows(MvrException.class, () -> read(TestMvr.description("<GDTF/>")));
		assertTrue(wrongRoot.getMessage().contains("root element"), wrongRoot.getMessage());
	}

	@Test
	void doctypesAreRefused() {
		String xml = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>"
				+ "<GeneralSceneDescription verMajor=\"1\" verMinor=\"6\"><Scene><Layers/></Scene>"
				+ "</GeneralSceneDescription>";
		assertThrows(MvrException.class, () -> read(TestMvr.description(xml)));
	}

	@Test
	void unsafeNamesAreLeftOut() throws IOException {
		Map<String, byte[]> entries = new LinkedHashMap<>();
		entries.put("../evil.gdtf", new byte[] { 1 });
		entries.put(MvrReader.DESCRIPTION, TestMvr.SCENE.getBytes(StandardCharsets.UTF_8));
		Map<String, byte[]> files = new LinkedHashMap<>();

		MvrFile file = read(TestMvr.zip(entries), files);

		assertTrue(files.isEmpty());
		assertEquals(1, file.warnings().size());
	}

	@Test
	void sizeLimitStopsZipBombs() {
		byte[] archive = TestMvr.archive();
		MvrException e = assertThrows(MvrException.class, () -> MvrReader.create().withMaxSize(5)
				.read(new ByteArrayInputStream(archive), (name, data) -> data.transferTo(java.io.OutputStream.nullOutputStream())));
		assertTrue(e.getMessage().contains("larger than 5 bytes"), e.getMessage());
	}

	@Test
	void theStreamIsNotClosed() throws IOException {
		boolean[] closed = { false };
		InputStream in = new ByteArrayInputStream(TestMvr.archive()) {
			@Override
			public void close() {
				closed[0] = true;
			}
		};
		READER.read(in, (name, data) -> data.close());
		assertFalse(closed[0]);
	}

}
