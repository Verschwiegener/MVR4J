package de.verschwiegener.mvr;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A scene with every case the reader has to handle, and a way to pack it as archive
 */
final class TestMvr {

	static final String LAYER = "11111111-1111-1111-1111-111111111111";
	static final String SPOT = "22222222-2222-2222-2222-222222222222";
	static final String WASH = "33333333-3333-3333-3333-333333333333";
	static final String GROUP = "44444444-4444-4444-4444-444444444444";
	static final String TRUSS = "55555555-5555-5555-5555-555555555555";
	static final String FOCUS = "66666666-6666-6666-6666-666666666666";
	static final String SYMDEF = "77777777-7777-7777-7777-777777777777";
	static final String CLASS = "88888888-8888-8888-8888-888888888888";
	static final String CHILD = "99999999-9999-9999-9999-999999999999";
	static final String SPOT_GDTF = "Robe@Spot.gdtf";
	static final byte[] SPOT_DATA = "spot".getBytes(StandardCharsets.UTF_8);
	static final byte[] TRUSS_MODEL = "3ds".getBytes(StandardCharsets.UTF_8);

	/**
	 * Wash without extension in GDTFSpec and with universe.address, spot inside a moved group, a truss with a
	 * fixture in its ChildList, kept elements in UserData, Mappings, Network and AUXData
	 */
	static final String SCENE = """
			<?xml version="1.0" encoding="UTF-8"?>
			<GeneralSceneDescription verMajor="1" verMinor="6" provider="Test" providerVersion="1.0">
			  <UserData>
			    <Data provider="Other" ver="2"><Setting key="a">b &amp; c</Setting></Data>
			  </UserData>
			  <Scene>
			    <Layers>
			      <Layer name="Rig" uuid="%s">
			        <ChildList>
			          <GroupObject name="Front" uuid="%s">
			            <Matrix>{1,0,0}{0,1,0}{0,0,1}{1000,0,0}</Matrix>
			            <ChildList>
			              <Fixture name="Spot 1" uuid="%s">
			                <Matrix>{0,1,0}{-1,0,0}{0,0,1}{0,500,6000}</Matrix>
			                <GDTFSpec>%s</GDTFSpec>
			                <GDTFMode>Standard</GDTFMode>
			                <Focus>%s</Focus>
			                <FixtureID>101</FixtureID>
			                <FixtureIDNumeric>101</FixtureIDNumeric>
			                <UnitNumber>3</UnitNumber>
			                <Classing>%s</Classing>
			                <Addresses>
			                  <Address break="0">513</Address>
			                  <Address break="1">2.10</Address>
			                  <Network geometry="Ethernet" ipv4="10.0.0.1"/>
			                </Addresses>
			                <Color>0.3127,0.329,100</Color>
			                <CastShadow>false</CastShadow>
			                <Mappings><Mapping linkedDef="%s"><ux>10</ux></Mapping></Mappings>
			              </Fixture>
			            </ChildList>
			          </GroupObject>
			          <Fixture name="Wash" uuid="%s">
			            <GDTFSpec>Robe@Wash</GDTFSpec>
			            <GDTFMode>Mode 1</GDTFMode>
			            <FixtureID>A</FixtureID>
			            <FixtureIDNumeric>0</FixtureIDNumeric>
			            <Addresses><Address>0</Address></Addresses>
			          </Fixture>
			          <Truss name="Truss" uuid="%s">
			            <Matrix>{1,0,0}{0,1,0}{0,0,1}{0,0,5000}</Matrix>
			            <Geometries>
			              <Symbol uuid="%s" symdef="%s"/>
			            </Geometries>
			            <ChildList>
			              <Fixture name="On truss" uuid="%s">
			                <Matrix>{1,0,0}{0,1,0}{0,0,1}{100,0,-200}</Matrix>
			                <GDTFSpec>%s</GDTFSpec>
			                <GDTFMode>Standard</GDTFMode>
			              </Fixture>
			            </ChildList>
			          </Truss>
			          <FocusPoint name="Center" uuid="%s">
			            <Matrix>{1,0,0}{0,1,0}{0,0,1}{0,3000,0}</Matrix>
			          </FocusPoint>
			        </ChildList>
			      </Layer>
			    </Layers>
			    <AUXData>
			      <Class name="Lights" uuid="%s"/>
			      <Symdef name="Truss 3m" uuid="%s">
			        <ChildList><Geometry3D fileName="truss.3ds"/></ChildList>
			      </Symdef>
			      <MappingDefinition name="Screen" uuid="%s"><SizeX>1920</SizeX></MappingDefinition>
			    </AUXData>
			  </Scene>
			</GeneralSceneDescription>
			""".formatted(LAYER, GROUP, SPOT, SPOT_GDTF, FOCUS, CLASS, SYMDEF, WASH, TRUSS,
			"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", SYMDEF, CHILD, SPOT_GDTF, FOCUS, CLASS, SYMDEF, SYMDEF);

	private TestMvr() {
	}

	/**
	 * The scene with the GDTF file and the truss model, the description after the other files like some
	 * programs write it
	 */
	static byte[] archive() {
		Map<String, byte[]> files = new LinkedHashMap<>();
		files.put(SPOT_GDTF, SPOT_DATA);
		files.put("Robe@Wash.gdtf", "wash".getBytes(StandardCharsets.UTF_8));
		files.put("truss.3ds", TRUSS_MODEL);
		files.put(MvrReader.DESCRIPTION, SCENE.getBytes(StandardCharsets.UTF_8));
		return zip(files);
	}

	static byte[] zip(Map<String, byte[]> files) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
			for (Map.Entry<String, byte[]> file : files.entrySet()) {
				zip.putNextEntry(new ZipEntry(file.getKey()));
				zip.write(file.getValue());
				zip.closeEntry();
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return bytes.toByteArray();
	}

	static byte[] description(String xml) {
		return zip(Map.of(MvrReader.DESCRIPTION, xml.getBytes(StandardCharsets.UTF_8)));
	}

}
