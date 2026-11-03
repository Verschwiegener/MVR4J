package de.verschwiegener.mvr;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.w3c.dom.Attr;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import de.verschwiegener.mvr.model.MvrAddress;
import de.verschwiegener.mvr.model.MvrAddresses;
import de.verschwiegener.mvr.model.MvrAuxData;
import de.verschwiegener.mvr.model.MvrClass;
import de.verschwiegener.mvr.model.MvrColor;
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
 * Turns the DOM of a GeneralSceneDescription.xml into the model. Single values that can not be read (a broken
 * matrix, an invalid uuid) become warnings, so one bad object does not make a whole rig unreadable. Used once per
 * file.
 */
final class SceneParser {

	static final String ROOT = "GeneralSceneDescription";

	private final List<String> warnings = new ArrayList<>();

	List<String> warnings() {
		return warnings;
	}

	MvrScene parse(Element root) throws MvrException {
		if (!ROOT.equals(root.getTagName()))
			throw new MvrException(MvrReader.DESCRIPTION + " has no " + ROOT + " root element but " + root.getTagName());
		int major = integer(root.getAttribute("verMajor"), ROOT, "verMajor");
		int minor = integer(root.getAttribute("verMinor"), ROOT, "verMinor");
		RawXml userData = null;
		Element scene = null;
		for (Element child : children(root)) {
			switch (child.getTagName()) {
			case "UserData" -> userData = raw(child);
			case "Scene" -> scene = child;
			default -> warn(ROOT, "unknown element " + child.getTagName() + " left out");
			}
		}
		if (scene == null)
			throw new MvrException(MvrReader.DESCRIPTION + " has no Scene");

		List<MvrLayer> layers = new ArrayList<>();
		MvrAuxData aux = MvrAuxData.EMPTY;
		List<RawXml> other = new ArrayList<>();
		for (Element child : children(scene)) {
			switch (child.getTagName()) {
			case "Layers" -> {
				for (Element layer : children(child)) {
					if (layer.getTagName().equals("Layer"))
						layers.add(layer(layer, "Layer " + (layers.size() + 1)));
					else
						warn("Layers", "unknown element " + layer.getTagName() + " left out");
				}
			}
			case "AUXData" -> aux = auxData(child);
			default -> other.add(raw(child));
			}
		}
		return new MvrScene(major, minor, root.getAttribute("provider"), root.getAttribute("providerVersion"),
				userData, layers, aux, other);
	}

	private MvrLayer layer(Element element, String fallbackPath) {
		String where = describe("Layer", element, fallbackPath);
		UUID uuid = requiredUuid(element, where);
		MvrMatrix matrix = MvrMatrix.IDENTITY;
		List<MvrObject> children = List.of();
		List<RawXml> other = new ArrayList<>();
		for (Element child : children(element)) {
			switch (child.getTagName()) {
			case "Matrix" -> matrix = matrix(child, where);
			case "ChildList" -> children = childList(child, where);
			default -> other.add(raw(child));
			}
		}
		return new MvrLayer(uuid, element.getAttribute("name"), matrix, children,
				ElementOrder.sort(ElementOrder.LAYER, other));
	}

	private List<MvrObject> childList(Element list, String parent) {
		List<MvrObject> objects = new ArrayList<>();
		for (Element child : children(list)) {
			String fallback = parent + " > " + child.getTagName() + " " + (objects.size() + 1);
			String tag = child.getTagName();
			MvrObject object = switch (tag) {
			case "Fixture" -> fixture(child, describe(tag, child, fallback));
			case "GroupObject" -> group(child, describe(tag, child, fallback));
			case "FocusPoint" -> focusPoint(child, describe(tag, child, fallback));
			default -> MvrSceneObject.Type.ofElement(tag)
					.<MvrObject>map(type -> sceneObject(type, child, describe(tag, child, fallback)))
					.orElseGet(() -> unknown(child, describe(tag, child, fallback)));
			};
			objects.add(object);
		}
		return objects;
	}

	private MvrFixture fixture(Element element, String where) {
		MvrFixture.Builder fixture = MvrFixture.builder(requiredUuid(element, where), element.getAttribute("name"))
				.multipatch(optionalUuid(element.getAttribute("multipatch"), where, "multipatch"));
		String fixtureId = "";
		int fixtureIdNumeric = 0;
		String spec = null;
		String mode = null;
		List<RawXml> other = new ArrayList<>();
		for (Element child : children(element)) {
			switch (child.getTagName()) {
			case "Matrix" -> fixture.matrix(matrix(child, where));
			case "Classing" -> fixture.classing(optionalUuid(text(child), where, "Classing"));
			case "GDTFSpec" -> spec = blankToNull(text(child));
			case "GDTFMode" -> mode = blankToNull(text(child));
			case "Focus" -> fixture.focus(optionalUuid(text(child), where, "Focus"));
			case "Position" -> fixture.position(optionalUuid(text(child), where, "Position"));
			case "FixtureID" -> fixtureId = text(child);
			case "FixtureIDNumeric" -> fixtureIdNumeric = positive(text(child), where, "FixtureIDNumeric");
			case "UnitNumber" -> fixture.unitNumber(positive(text(child), where, "UnitNumber"));
			case "CustomId" -> fixture.customId(integer(text(child), where, "CustomId"));
			case "Color" -> fixture.color(color(child, where));
			case "Addresses" -> fixture.addresses(addresses(child, where));
			case "ChildList" -> childList(child, where).forEach(fixture::child);
			default -> other.add(raw(child));
			}
		}
		ElementOrder.sort(ElementOrder.FIXTURE, other).forEach(fixture::other);
		return fixture.gdtf(spec, mode).fixtureId(fixtureId, fixtureIdNumeric).build();
	}

	private MvrSceneObject sceneObject(MvrSceneObject.Type type, Element element, String where) {
		MvrSceneObject.Builder object = MvrSceneObject
				.builder(type, requiredUuid(element, where), element.getAttribute("name"))
				.multipatch(optionalUuid(element.getAttribute("multipatch"), where, "multipatch"));
		String fixtureId = "";
		int fixtureIdNumeric = 0;
		String spec = null;
		String mode = null;
		List<RawXml> other = new ArrayList<>();
		for (Element child : children(element)) {
			switch (child.getTagName()) {
			case "Matrix" -> object.matrix(matrix(child, where));
			case "Classing" -> object.classing(optionalUuid(text(child), where, "Classing"));
			case "Position" -> object.position(optionalUuid(text(child), where, "Position"));
			case "Geometries" -> geometries(child, where).forEach(object::geometry);
			case "GDTFSpec" -> spec = blankToNull(text(child));
			case "GDTFMode" -> mode = blankToNull(text(child));
			case "Addresses" -> object.addresses(addresses(child, where));
			case "FixtureID" -> fixtureId = text(child);
			case "FixtureIDNumeric" -> fixtureIdNumeric = positive(text(child), where, "FixtureIDNumeric");
			case "UnitNumber" -> object.unitNumber(positive(text(child), where, "UnitNumber"));
			case "CustomId" -> object.customId(integer(text(child), where, "CustomId"));
			case "ChildList" -> childList(child, where).forEach(object::child);
			default -> other.add(raw(child));
			}
		}
		ElementOrder.sort(ElementOrder.forType(type), other).forEach(object::other);
		return object.gdtf(spec, mode).fixtureId(fixtureId, fixtureIdNumeric).build();
	}

	private MvrGroupObject group(Element element, String where) {
		UUID uuid = requiredUuid(element, where);
		MvrMatrix matrix = MvrMatrix.IDENTITY;
		UUID classing = null;
		List<MvrObject> children = List.of();
		List<RawXml> other = new ArrayList<>();
		for (Element child : children(element)) {
			switch (child.getTagName()) {
			case "Matrix" -> matrix = matrix(child, where);
			case "Classing" -> classing = optionalUuid(text(child), where, "Classing");
			case "ChildList" -> children = childList(child, where);
			default -> other.add(raw(child));
			}
		}
		return new MvrGroupObject(uuid, element.getAttribute("name"), matrix, classing, children,
				ElementOrder.sort(ElementOrder.GROUP, other));
	}

	private MvrFocusPoint focusPoint(Element element, String where) {
		UUID uuid = requiredUuid(element, where);
		MvrMatrix matrix = MvrMatrix.IDENTITY;
		UUID classing = null;
		List<MvrGeometry> geometries = List.of();
		List<RawXml> other = new ArrayList<>();
		for (Element child : children(element)) {
			switch (child.getTagName()) {
			case "Matrix" -> matrix = matrix(child, where);
			case "Classing" -> classing = optionalUuid(text(child), where, "Classing");
			case "Geometries" -> geometries = geometries(child, where);
			default -> other.add(raw(child));
			}
		}
		return new MvrFocusPoint(uuid, element.getAttribute("name"), matrix, classing, geometries,
				ElementOrder.sort(ElementOrder.FOCUS_POINT, other));
	}

	private MvrUnknownObject unknown(Element element, String where) {
		warn(where, "unknown object type, kept unchanged");
		return new MvrUnknownObject(requiredUuid(element, where), element.getAttribute("name"), raw(element));
	}

	private MvrAuxData auxData(Element element) {
		List<MvrClass> classes = new ArrayList<>();
		List<MvrSymdef> symdefs = new ArrayList<>();
		List<MvrPosition> positions = new ArrayList<>();
		List<RawXml> other = new ArrayList<>();
		for (Element child : children(element)) {
			String where = describe(child.getTagName(), child, "AUXData > " + child.getTagName());
			switch (child.getTagName()) {
			case "Class" -> classes.add(new MvrClass(requiredUuid(child, where), child.getAttribute("name")));
			case "Position" -> positions.add(new MvrPosition(requiredUuid(child, where), child.getAttribute("name")));
			case "Symdef" -> symdefs.add(symdef(child, where));
			default -> other.add(raw(child));
			}
		}
		return new MvrAuxData(classes, symdefs, positions, other);
	}

	private MvrSymdef symdef(Element element, String where) {
		UUID uuid = requiredUuid(element, where);
		List<MvrGeometry> geometries = List.of();
		List<RawXml> other = new ArrayList<>();
		for (Element child : children(element)) {
			if (child.getTagName().equals("ChildList"))
				geometries = geometries(child, where);
			else
				other.add(raw(child));
		}
		return new MvrSymdef(uuid, element.getAttribute("name"), geometries, other);
	}

	/**
	 * Content of Geometries or the ChildList of a Symdef
	 */
	private List<MvrGeometry> geometries(Element element, String where) {
		List<MvrGeometry> geometries = new ArrayList<>();
		for (Element child : children(element)) {
			MvrMatrix matrix = MvrMatrix.IDENTITY;
			for (Element matrixElement : children(child)) {
				if (matrixElement.getTagName().equals("Matrix"))
					matrix = matrix(matrixElement, where + " > " + child.getTagName());
			}
			switch (child.getTagName()) {
			case "Geometry3D" -> {
				String fileName = child.getAttribute("fileName").strip();
				if (fileName.isEmpty())
					warn(where, "Geometry3D without fileName left out");
				else
					geometries.add(new MvrGeometry.Geometry3D(fileName, matrix));
			}
			case "Symbol" -> {
				UUID symdef = optionalUuid(child.getAttribute("symdef"), where, "Symbol symdef");
				if (symdef == null)
					warn(where, "Symbol without symdef left out");
				else
					geometries.add(new MvrGeometry.Symbol(requiredUuid(child, where + " > Symbol"), symdef, matrix));
			}
			default -> warn(where, "unknown geometry " + child.getTagName() + " left out");
			}
		}
		return geometries;
	}

	private MvrAddresses addresses(Element element, String where) {
		List<MvrAddress> dmx = new ArrayList<>();
		List<RawXml> networks = new ArrayList<>();
		for (Element child : children(element)) {
			if (child.getTagName().equals("Address")) {
				try {
					String breakText = child.getAttribute("break").strip();
					int dmxBreak = breakText.isEmpty() ? 0 : Integer.parseInt(breakText);
					MvrAddress address = MvrAddress.parse(dmxBreak, text(child));
					if (dmx.stream().anyMatch(existing -> existing.dmxBreak() == address.dmxBreak()))
						warn(where, "second address for break " + address.dmxBreak() + " left out");
					else
						dmx.add(address);
				} catch (IllegalArgumentException e) {
					warn(where, "address left out, " + e.getMessage());
				}
			} else {
				networks.add(raw(child));
			}
		}
		return new MvrAddresses(dmx, networks);
	}

	private MvrMatrix matrix(Element element, String where) {
		try {
			return MvrMatrix.parse(text(element));
		} catch (IllegalArgumentException e) {
			warn(where, e.getMessage() + ", using the identity");
			return MvrMatrix.IDENTITY;
		}
	}

	private MvrColor color(Element element, String where) {
		String text = text(element);
		if (text.isEmpty())
			return null;
		try {
			return MvrColor.parse(text);
		} catch (IllegalArgumentException e) {
			warn(where, e.getMessage() + ", left out");
			return null;
		}
	}

	/**
	 * Objects without valid uuid get one derived from their place in the file, so the same file gives the same
	 * uuids every time it is read
	 */
	private UUID requiredUuid(Element element, String where) {
		String text = element.getAttribute("uuid").strip();
		if (!text.isEmpty()) {
			try {
				return UUID.fromString(text);
			} catch (IllegalArgumentException e) {
				// handled below
			}
		}
		warn(where, text.isEmpty() ? "no uuid, generated one" : "invalid uuid " + text + ", generated one");
		return UUID.nameUUIDFromBytes(("mvr:" + where).getBytes(StandardCharsets.UTF_8));
	}

	private UUID optionalUuid(String text, String where, String field) {
		String value = text == null ? "" : text.strip();
		if (value.isEmpty())
			return null;
		try {
			return UUID.fromString(value);
		} catch (IllegalArgumentException e) {
			warn(where, field + ": invalid uuid " + value + " left out");
			return null;
		}
	}

	private int integer(String text, String where, String field) {
		String value = text.strip();
		if (value.isEmpty())
			return 0;
		try {
			return Integer.parseInt(value);
		} catch (NumberFormatException e) {
			warn(where, field + ": not a number: " + value);
			return 0;
		}
	}

	private int positive(String text, String where, String field) {
		int value = integer(text, where, field);
		if (value >= 0)
			return value;
		warn(where, field + " must not be negative: " + value);
		return 0;
	}

	private void warn(String where, String message) {
		warnings.add(where + ": " + message);
	}

	/**
	 * @return e.g. {@code Fixture "Spot 1"}, or the fallback for elements without name
	 */
	private static String describe(String tag, Element element, String fallback) {
		String name = element.getAttribute("name");
		return name.isBlank() ? fallback : tag + " \"" + name + "\"";
	}

	private static String blankToNull(String text) {
		return text.isBlank() ? null : text;
	}

	private static String text(Element element) {
		return element.getTextContent().strip();
	}

	static List<Element> children(Element element) {
		List<Element> children = new ArrayList<>();
		NodeList nodes = element.getChildNodes();
		for (int i = 0; i < nodes.getLength(); i++) {
			if (nodes.item(i) instanceof Element child)
				children.add(child);
		}
		return children;
	}

	/**
	 * Compact and stable: no whitespace between elements, attributes sorted by name, no comments
	 */
	static RawXml raw(Element element) {
		StringBuilder xml = new StringBuilder();
		serialize(element, xml);
		return new RawXml(xml.toString());
	}

	private static void serialize(Element element, StringBuilder xml) {
		xml.append('<').append(element.getTagName());
		NamedNodeMap attributes = element.getAttributes();
		List<Attr> sorted = new ArrayList<>();
		for (int i = 0; i < attributes.getLength(); i++)
			sorted.add((Attr) attributes.item(i));
		sorted.sort((a, b) -> a.getName().compareTo(b.getName()));
		for (Attr attribute : sorted)
			xml.append(' ').append(attribute.getName()).append("=\"")
					.append(XmlOutput.escapeAttribute(attribute.getValue())).append('"');
		StringBuilder content = new StringBuilder();
		NodeList nodes = element.getChildNodes();
		for (int i = 0; i < nodes.getLength(); i++) {
			Node node = nodes.item(i);
			if (node instanceof Element child)
				serialize(child, content);
			else if ((node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE)
					&& !node.getNodeValue().isBlank())
				content.append(XmlOutput.escapeText(node.getNodeValue()));
		}
		if (content.isEmpty())
			xml.append("/>");
		else
			xml.append('>').append(content).append("</").append(element.getTagName()).append('>');
	}

}
