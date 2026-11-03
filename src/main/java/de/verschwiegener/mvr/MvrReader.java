package de.verschwiegener.mvr;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

import de.verschwiegener.mvr.model.MvrScene;

/**
 * Reads MVR files. Nothing is unpacked to disk and no global state (locale, system properties) is changed. A
 * reader is immutable and can be used by several threads at once.
 *
 * <pre>
 * // as stream: every embedded file is handed over while the archive is read
 * MvrFile file = MvrReader.create().read(in, (name, data) -&gt; store(name, data));
 * for (MvrScene.Placement placement : file.scene().fixtures())
 * 	System.out.println(placement.object().name() + " at " + placement.globalMatrix());
 *
 * // from disk: files are read when they are needed
 * try (MvrArchive archive = MvrReader.create().open(Path.of("Rig.mvr"))) {
 * 	InputStream gdtf = archive.openResource(archive.file().resource("Robe@Spiider").orElseThrow());
 * }
 * </pre>
 */
public final class MvrReader {

	public static final String DESCRIPTION = "GeneralSceneDescription.xml";
	/**
	 * Default limit for the unpacked size of an archive, protects against zip bombs
	 */
	public static final long DEFAULT_MAX_SIZE = 8L * 1024 * 1024 * 1024;
	/**
	 * The description is parsed in memory, larger files are refused
	 */
	public static final int MAX_DESCRIPTION_SIZE = 256 * 1024 * 1024;

	private final long maxSize;

	private MvrReader(long maxSize) {
		this.maxSize = maxSize;
	}

	public static MvrReader create() {
		return new MvrReader(DEFAULT_MAX_SIZE);
	}

	/**
	 * @param maxSize Maximum unpacked size of an archive in bytes
	 */
	public MvrReader withMaxSize(long maxSize) {
		if (maxSize < 1)
			throw new IllegalArgumentException("maxSize must be positive");
		return new MvrReader(maxSize);
	}

	/**
	 * Reads an MVR archive as stream, without holding it in memory. The embedded files are handed to the handler
	 * in the order of the archive, GeneralSceneDescription.xml may be anywhere in it. The stream is read to the end
	 * of the archive but not closed.
	 * <p>
	 * A stream can not read stored (uncompressed) entries with a data descriptor, which almost no program writes.
	 * {@link #open(Path)} reads them.
	 *
	 * @throws MvrException if the archive is no MVR file or its description can not be read
	 * @throws IOException  if the handler or the stream fail
	 */
	public MvrFile read(InputStream mvr, ResourceHandler resources) throws IOException {
		LimitedInputStream.Budget budget = new LimitedInputStream.Budget(maxSize);
		TreeSet<String> names = new TreeSet<>();
		List<String> warnings = new ArrayList<>();
		MvrScene scene = null;
		try {
			ZipInputStream zip = new ZipInputStream(new FilterInputStream(mvr) {
				@Override
				public void close() {
					// the caller owns the stream
				}
			});
			ZipEntry entry;
			while ((entry = zip.getNextEntry()) != null) {
				if (entry.isDirectory())
					continue;
				String name = ZipNames.normalize(entry.getName());
				InputStream data = new LimitedInputStream(zip, budget, name);
				if (name.equalsIgnoreCase(DESCRIPTION)) {
					if (scene != null)
						throw new MvrException("Archive contains " + DESCRIPTION + " twice");
					scene = parse(data, warnings);
				} else if (!ZipNames.isSafe(name)) {
					warnings.add("File " + entry.getName() + " left out, its name is not allowed");
				} else if (!names.add(name)) {
					warnings.add("File " + name + " is twice in the archive, the second one is left out");
				} else {
					resources.resource(name, data);
				}
			}
		} catch (ZipException e) {
			throw new MvrException("Broken MVR archive: " + e.getMessage(), e);
		} catch (IllegalArgumentException e) {
			// ZipInputStream throws it for file names that are no valid UTF-8
			throw new MvrException("Broken MVR archive: " + e.getMessage(), e);
		}
		if (scene == null)
			throw new MvrException("Not an MVR file: " + DESCRIPTION + " is missing");
		return new MvrFile(scene, names, warnings);
	}

	/**
	 * Opens an MVR file on disk. The scene is read right away, the other files when they are opened. Close the
	 * archive when it is no longer needed.
	 *
	 * @throws MvrException if the file is no MVR file or its description can not be read
	 */
	public MvrArchive open(Path file) throws IOException {
		ZipFile zip;
		try {
			zip = new ZipFile(file.toFile());
		} catch (ZipException e) {
			throw new MvrException(file.getFileName() + " is no zip archive: " + e.getMessage(), e);
		}
		try {
			Map<String, ZipEntry> entries = new LinkedHashMap<>();
			List<String> warnings = new ArrayList<>();
			ZipEntry description = null;
			long total = 0;
			Enumeration<? extends ZipEntry> all = zip.entries();
			while (all.hasMoreElements()) {
				ZipEntry entry = all.nextElement();
				if (entry.isDirectory())
					continue;
				total += Math.max(0, entry.getSize());
				if (total > maxSize)
					throw new MvrException("Archive is larger than " + maxSize + " bytes unpacked");
				String name = ZipNames.normalize(entry.getName());
				if (name.equalsIgnoreCase(DESCRIPTION))
					description = entry;
				else if (!ZipNames.isSafe(name))
					warnings.add("File " + entry.getName() + " left out, its name is not allowed");
				else if (entries.putIfAbsent(name, entry) != null)
					warnings.add("File " + name + " is twice in the archive, the second one is left out");
			}
			if (description == null)
				throw new MvrException("Not an MVR file: " + DESCRIPTION + " is missing");
			LimitedInputStream.Budget budget = new LimitedInputStream.Budget(maxSize);
			MvrScene scene;
			try (InputStream in = new LimitedInputStream(zip.getInputStream(description), budget, DESCRIPTION, true)) {
				scene = parse(in, warnings);
			}
			return new MvrArchive(new MvrFile(scene, new TreeSet<>(entries.keySet()), warnings), zip, entries, maxSize);
		} catch (IOException | RuntimeException e) {
			zip.close();
			if (e instanceof IOException io && !(e instanceof MvrException))
				throw new MvrException(file.getFileName() + " can not be read: " + e.getMessage(), e);
			throw e;
		}
	}

	/**
	 * Reads only a GeneralSceneDescription.xml, without the other files of an archive. The stream is not closed.
	 */
	public MvrFile readDescription(InputStream xml) throws IOException {
		List<String> warnings = new ArrayList<>();
		MvrScene scene = parse(xml, warnings);
		return new MvrFile(scene, new TreeSet<>(), warnings);
	}

	private static MvrScene parse(InputStream xml, List<String> warnings) throws IOException {
		byte[] data = xml.readNBytes(MAX_DESCRIPTION_SIZE + 1);
		if (data.length > MAX_DESCRIPTION_SIZE)
			throw new MvrException(DESCRIPTION + " is larger than " + MAX_DESCRIPTION_SIZE + " bytes");
		Document document;
		try {
			document = builder().parse(new ByteArrayInputStream(trimEnd(data)));
		} catch (SAXParseException e) {
			throw new MvrException(DESCRIPTION + " line " + e.getLineNumber() + ": " + e.getMessage(), e);
		} catch (SAXException | ParserConfigurationException e) {
			throw new MvrException(DESCRIPTION + " can not be read: " + e.getMessage(), e);
		}
		SceneParser parser = new SceneParser();
		MvrScene scene = parser.parse(document.getDocumentElement());
		warnings.addAll(parser.warnings());
		return scene;
	}

	/**
	 * Parser without DOCTYPE and external entities, files come from users and the network. A new one per file,
	 * builders are not thread safe.
	 */
	private static DocumentBuilder builder() throws ParserConfigurationException {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(false);
		factory.setXIncludeAware(false);
		factory.setExpandEntityReferences(false);
		factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
		factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
		factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
		factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
		DocumentBuilder builder = factory.newDocumentBuilder();
		// the default handler prints to stderr
		builder.setErrorHandler(new ErrorHandler() {
			@Override
			public void warning(SAXParseException exception) {
			}

			@Override
			public void error(SAXParseException exception) throws SAXException {
				throw exception;
			}

			@Override
			public void fatalError(SAXParseException exception) throws SAXException {
				throw exception;
			}
		});
		return builder;
	}

	/**
	 * Some exporters write a NUL byte or other padding after the root element, which XML does not allow
	 */
	private static byte[] trimEnd(byte[] xml) {
		int end = xml.length;
		while (end > 0 && (xml[end - 1] == 0 || Character.isWhitespace(xml[end - 1])))
			end--;
		return end == xml.length ? xml : Arrays.copyOf(xml, end);
	}

}
