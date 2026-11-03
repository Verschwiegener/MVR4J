package de.verschwiegener.mvr;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import de.verschwiegener.mvr.model.MvrScene;

/**
 * Writes MVR files. Immutable and thread safe.
 *
 * <pre>
 * MvrWriter.create().write(scene, Map.of("Robe@Spiider.gdtf", () -&gt; Files.newInputStream(gdtf)), out);
 * </pre>
 */
public final class MvrWriter {

	/**
	 * Every entry gets the same time, so the same scene gives the same file
	 */
	private static final LocalDateTime ENTRY_TIME = LocalDateTime.of(2000, 1, 1, 0, 0);

	private MvrWriter() {
	}

	public static MvrWriter create() {
		return new MvrWriter();
	}

	/**
	 * Writes the archive: GeneralSceneDescription.xml first, then the files in the order of the map. The stream is
	 * not closed.
	 *
	 * @param resources Files for the archive by their path in it, e.g. the GDTF files the fixtures name in
	 *                  GDTFSpec and the models of Geometry3D. Each is opened once while it is written.
	 * @throws MvrException if a file name can not be used in an archive
	 */
	public void write(MvrScene scene, Map<String, ? extends ResourceSource> resources, OutputStream out)
			throws IOException {
		Objects.requireNonNull(scene, "scene");
		Set<String> names = new HashSet<>();
		names.add(MvrReader.DESCRIPTION.toLowerCase(Locale.ROOT));
		for (String name : resources.keySet()) {
			String normalized = ZipNames.normalize(name);
			if (!normalized.equals(name) || !ZipNames.isSafe(name))
				throw new MvrException("File name " + name + " can not be used in an MVR archive");
			if (!names.add(name.toLowerCase(Locale.ROOT)))
				throw new MvrException("File name " + name + " is used twice");
		}

		ZipOutputStream zip = new ZipOutputStream(new FilterOutputStream(out) {
			@Override
			public void write(byte[] buffer, int offset, int length) throws IOException {
				out.write(buffer, offset, length);
			}

			@Override
			public void close() throws IOException {
				// the caller owns the stream
				flush();
			}
		}, StandardCharsets.UTF_8);
		zip.putNextEntry(entry(MvrReader.DESCRIPTION));
		writeDescription(scene, zip);
		zip.closeEntry();
		for (Map.Entry<String, ? extends ResourceSource> resource : resources.entrySet()) {
			zip.putNextEntry(entry(resource.getKey()));
			try (InputStream in = resource.getValue().open()) {
				in.transferTo(zip);
			}
			zip.closeEntry();
		}
		zip.finish();
		zip.flush();
	}

	/**
	 * Writes only the GeneralSceneDescription.xml. The stream is not closed.
	 */
	public void writeDescription(MvrScene scene, OutputStream out) throws IOException {
		Writer writer = new OutputStreamWriter(new FilterOutputStream(out) {
			@Override
			public void write(byte[] buffer, int offset, int length) throws IOException {
				out.write(buffer, offset, length);
			}

			@Override
			public void close() throws IOException {
				flush();
			}
		}, StandardCharsets.UTF_8);
		new SceneWriter(new XmlOutput(writer)).write(scene);
		writer.flush();
	}

	private static ZipEntry entry(String name) {
		ZipEntry entry = new ZipEntry(name);
		entry.setTimeLocal(ENTRY_TIME);
		return entry;
	}

}
