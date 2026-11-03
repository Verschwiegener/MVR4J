package de.verschwiegener.mvr;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import de.verschwiegener.mvr.model.MvrAddress;
import de.verschwiegener.mvr.model.MvrAddresses;
import de.verschwiegener.mvr.model.MvrAuxData;
import de.verschwiegener.mvr.model.MvrClass;
import de.verschwiegener.mvr.model.MvrFixture;
import de.verschwiegener.mvr.model.MvrFocusPoint;
import de.verschwiegener.mvr.model.MvrGeometry;
import de.verschwiegener.mvr.model.MvrGroupObject;
import de.verschwiegener.mvr.model.MvrLayer;
import de.verschwiegener.mvr.model.MvrMatrix;
import de.verschwiegener.mvr.model.MvrObject;
import de.verschwiegener.mvr.model.MvrPosition;
import de.verschwiegener.mvr.model.MvrScene;
import de.verschwiegener.mvr.model.MvrSceneObject;
import de.verschwiegener.mvr.model.MvrSymdef;
import de.verschwiegener.mvr.model.MvrUnknownObject;
import de.verschwiegener.mvr.model.RawXml;

/**
 * Writes the model as GeneralSceneDescription.xml. Elements are written in the order of the MVR 1.6 schema
 * ({@link ElementOrder}), the kept elements ({@code other()}) at their place in that order, unknown ones at the
 * end.
 */
final class SceneWriter {

	/**
	 * Writes one element of an object, the known fields of the record
	 */
	@FunctionalInterface
	private interface Field {

		/**
		 * Writes the field stored under this element name, does nothing for other names
		 */
		void write(String element) throws IOException;

	}

	private final XmlOutput xml;

	SceneWriter(XmlOutput xml) {
		this.xml = xml;
	}

	void write(MvrScene scene) throws IOException {
		xml.declaration();
		xml.start(SceneParser.ROOT, "verMajor", Integer.toString(scene.versionMajor()), "verMinor",
				Integer.toString(scene.versionMinor()), "provider", scene.provider(), "providerVersion",
				scene.providerVersion());
		if (scene.userData() != null)
			xml.raw(scene.userData());
		xml.start("Scene");
		xml.start("Layers");
		for (MvrLayer layer : scene.layers())
			layer(layer);
		xml.end("Layers");
		if (!scene.auxData().isEmpty())
			auxData(scene.auxData());
		for (RawXml other : scene.other())
			xml.raw(other);
		xml.end("Scene");
		xml.end(SceneParser.ROOT);
		xml.flush();
	}

	private void layer(MvrLayer layer) throws IOException {
		xml.start("Layer", "uuid", uuid(layer.uuid()), "name", layer.name());
		elements(ElementOrder.LAYER, layer.other(), element -> {
			switch (element) {
			case "Matrix" -> matrix(layer.matrix());
			case "ChildList" -> childList(layer.children());
			default -> {
			}
			}
		});
		xml.end("Layer");
	}

	private void childList(List<MvrObject> children) throws IOException {
		if (children.isEmpty()) {
			xml.empty("ChildList");
			return;
		}
		xml.start("ChildList");
		for (MvrObject child : children)
			object(child);
		xml.end("ChildList");
	}

	private void object(MvrObject object) throws IOException {
		switch (object) {
		case MvrFixture fixture -> fixture(fixture);
		case MvrSceneObject sceneObject -> sceneObject(sceneObject);
		case MvrGroupObject group -> group(group);
		case MvrFocusPoint focus -> focusPoint(focus);
		case MvrUnknownObject unknown -> xml.raw(unknown.xml());
		}
	}

	private void group(MvrGroupObject group) throws IOException {
		xml.start("GroupObject", "uuid", uuid(group.uuid()), "name", group.name());
		elements(ElementOrder.GROUP, group.other(), element -> {
			switch (element) {
			case "Matrix" -> matrix(group.matrix());
			case "Classing" -> optional(element, group.classing());
			case "ChildList" -> childList(group.children());
			default -> {
			}
			}
		});
		xml.end("GroupObject");
	}

	private void focusPoint(MvrFocusPoint focus) throws IOException {
		xml.start("FocusPoint", "uuid", uuid(focus.uuid()), "name", focus.name());
		elements(ElementOrder.FOCUS_POINT, focus.other(), element -> {
			switch (element) {
			case "Matrix" -> matrix(focus.matrix());
			case "Classing" -> optional(element, focus.classing());
			case "Geometries" -> geometries("Geometries", focus.geometries());
			default -> {
			}
			}
		});
		xml.end("FocusPoint");
	}

	private void fixture(MvrFixture fixture) throws IOException {
		xml.start("Fixture", "uuid", uuid(fixture.uuid()), "name", fixture.name(), "multipatch",
				fixture.multipatch() == null ? null : uuid(fixture.multipatch()));
		elements(ElementOrder.FIXTURE, fixture.other(), element -> {
			switch (element) {
			case "Matrix" -> matrix(fixture.matrix());
			case "Classing" -> optional(element, fixture.classing());
			case "GDTFSpec" -> optional(element, fixture.gdtfSpec());
			case "GDTFMode" -> optional(element, fixture.gdtfMode());
			case "Focus" -> optional(element, fixture.focus());
			case "Position" -> optional(element, fixture.position());
			case "FixtureID" -> xml.text(element, fixture.fixtureId());
			case "FixtureIDNumeric" -> xml.text(element, Integer.toString(fixture.fixtureIdNumeric()));
			case "UnitNumber" -> xml.text(element, Integer.toString(fixture.unitNumber()));
			case "Addresses" -> addresses(fixture.addresses());
			case "Color" -> optional(element, fixture.color());
			case "CustomId" -> nonZero(element, fixture.customId());
			case "ChildList" -> childList(fixture.children());
			default -> {
			}
			}
		});
		xml.end("Fixture");
	}

	private void sceneObject(MvrSceneObject object) throws IOException {
		String tag = object.type().element();
		List<String> order = ElementOrder.forType(object.type());
		xml.start(tag, "uuid", uuid(object.uuid()), "name", object.name(), "multipatch",
				object.multipatch() == null ? null : uuid(object.multipatch()));
		elements(order, object.other(), element -> {
			switch (element) {
			case "Matrix" -> matrix(object.matrix());
			case "Classing" -> optional(element, object.classing());
			case "Position" -> optional(element, object.position());
			case "Geometries" -> geometries("Geometries", object.geometries());
			case "GDTFSpec" -> optional(element, object.gdtfSpec());
			case "GDTFMode" -> optional(element, object.gdtfMode());
			case "Addresses" -> addresses(object.addresses());
			case "FixtureID" -> xml.text(element, object.fixtureId());
			case "FixtureIDNumeric" -> xml.text(element, Integer.toString(object.fixtureIdNumeric()));
			case "UnitNumber" -> nonZero(element, object.unitNumber());
			case "CustomId" -> nonZero(element, object.customId());
			case "ChildList" -> childList(object.children());
			default -> {
			}
			}
		});
		xml.end(tag);
	}

	private void auxData(MvrAuxData aux) throws IOException {
		xml.start("AUXData");
		for (MvrClass classing : aux.classes())
			xml.empty("Class", "uuid", uuid(classing.uuid()), "name", classing.name());
		for (MvrSymdef symdef : aux.symdefs()) {
			xml.start("Symdef", "uuid", uuid(symdef.uuid()), "name", symdef.name());
			geometries("ChildList", symdef.geometries());
			for (RawXml other : symdef.other())
				xml.raw(other);
			xml.end("Symdef");
		}
		for (MvrPosition position : aux.positions())
			xml.empty("Position", "uuid", uuid(position.uuid()), "name", position.name());
		for (RawXml other : aux.other())
			xml.raw(other);
		xml.end("AUXData");
	}

	private void geometries(String tag, List<MvrGeometry> geometries) throws IOException {
		if (geometries.isEmpty()) {
			xml.empty(tag);
			return;
		}
		xml.start(tag);
		// the schema wants all Geometry3D before the symbols
		for (MvrGeometry geometry : geometries) {
			if (geometry instanceof MvrGeometry.Geometry3D model)
				geometry("Geometry3D", model.matrix(), "fileName", model.fileName());
		}
		for (MvrGeometry geometry : geometries) {
			if (geometry instanceof MvrGeometry.Symbol symbol)
				geometry("Symbol", symbol.matrix(), "uuid", uuid(symbol.uuid()), "symdef", uuid(symbol.symdef()));
		}
		xml.end(tag);
	}

	private void geometry(String tag, MvrMatrix matrix, String... attributes) throws IOException {
		if (matrix.isIdentity()) {
			xml.empty(tag, attributes);
			return;
		}
		xml.start(tag, attributes);
		matrix(matrix);
		xml.end(tag);
	}

	private void addresses(MvrAddresses addresses) throws IOException {
		if (addresses.isEmpty())
			return;
		xml.start("Addresses");
		for (MvrAddress address : addresses.dmx())
			xml.text("Address", Integer.toString(address.absolute()), "break", Integer.toString(address.dmxBreak()));
		for (RawXml network : addresses.networks())
			xml.raw(network);
		xml.end("Addresses");
	}

	/**
	 * The identity is left out, it is the default
	 */
	private void matrix(MvrMatrix matrix) throws IOException {
		if (!matrix.isIdentity())
			xml.text("Matrix", matrix.toString());
	}

	private void optional(String element, Object value) throws IOException {
		if (value != null)
			xml.text(element, value instanceof UUID uuid ? uuid(uuid) : value.toString());
	}

	/**
	 * Optional numbers are left out if they are 0, their default
	 */
	private void nonZero(String element, int value) throws IOException {
		if (value != 0)
			xml.text(element, Integer.toString(value));
	}

	/**
	 * Writes the elements of an object in the given order: known fields through the callback, kept elements of
	 * the same name after it, kept elements the order does not name at the end
	 */
	private void elements(List<String> order, List<RawXml> other, Field fields) throws IOException {
		Set<String> named = new HashSet<>(order);
		for (String element : order) {
			fields.write(element);
			for (RawXml raw : other) {
				if (raw.name().equals(element))
					xml.raw(raw);
			}
		}
		// same order as ElementOrder.sort gives them, so reading the file again gives the same list
		for (RawXml raw : other) {
			if (!named.contains(raw.name()))
				xml.raw(raw);
		}
	}

	/**
	 * Upper case like most programs write them
	 */
	private static String uuid(UUID uuid) {
		return uuid.toString().toUpperCase(Locale.ROOT);
	}

}
