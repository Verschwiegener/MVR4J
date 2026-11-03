package de.verschwiegener.mvr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Reads real files, e.g. exports of Vectorworks, grandMA3 or BlenderDMX. Skipped unless the system property
 * {@code mvr.samples} names a folder with .mvr files: {@code mvn test -Dmvr.samples=/path/to/mvrs}
 * <p>
 * Every file must be read the same way as stream and from disk, and give the same scene after writing it again.
 */
class RealFilesTest {

	@Test
	void readsRealFiles() throws IOException {
		String folder = System.getProperty("mvr.samples", "");
		Assumptions.assumeTrue(!folder.isBlank() && Files.isDirectory(Path.of(folder)), "No mvr.samples folder");
		List<Path> files;
		try (Stream<Path> paths = Files.list(Path.of(folder))) {
			files = paths.filter(path -> path.toString().toLowerCase().endsWith(".mvr")).sorted().toList();
		}
		assertFalse(files.isEmpty(), "No .mvr files in " + folder);

		List<String> failures = new ArrayList<>();
		int fixtures = 0;
		int warnings = 0;
		for (Path path : files) {
			try {
				MvrFile streamed;
				try (InputStream in = Files.newInputStream(path)) {
					streamed = MvrReader.create().read(in,
							(name, data) -> data.transferTo(OutputStream.nullOutputStream()));
				}
				try (MvrArchive archive = MvrReader.create().open(path)) {
					assertEquals(streamed, archive.file(), "stream and disk differ");
					roundTrip(archive);
				}
				fixtures += streamed.scene().fixtures().size();
				warnings += streamed.warnings().size();
				streamed.warnings().stream().limit(3).forEach(w -> System.out.println(path.getFileName() + ": " + w));
			} catch (IOException | AssertionError | RuntimeException e) {
				failures.add(path.getFileName() + ": " + e);
			}
		}
		System.out.println(files.size() + " MVR files, " + fixtures + " fixtures, " + warnings + " warnings");
		if (!failures.isEmpty())
			fail(failures.size() + " of " + files.size() + " files failed:\n" + String.join("\n", failures));
	}

	private static void roundTrip(MvrArchive archive) throws IOException {
		Map<String, ResourceSource> resources = new LinkedHashMap<>();
		for (String name : archive.file().resourceNames())
			resources.put(name, () -> archive.openResource(name));
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		MvrWriter.create().write(archive.scene(), resources, out);
		MvrFile again = MvrReader.create().read(new ByteArrayInputStream(out.toByteArray()), (name, data) -> {
			if (!archive.hasResource(name))
				throw new UncheckedIOException(new IOException("Unexpected file " + name));
		});
		assertEquals(archive.scene(), again.scene(), "round trip changed the scene");
		assertEquals(archive.file().resourceNames(), again.resourceNames());
	}

}
