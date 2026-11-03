package de.verschwiegener.mvr;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.NoSuchFileException;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import de.verschwiegener.mvr.model.MvrScene;

/**
 * An MVR file on disk, opened with {@link MvrReader#open(java.nio.file.Path)}. The scene is read, the other files
 * are unpacked when they are opened. Safe to use from several threads, until it is closed.
 */
public final class MvrArchive implements Closeable {

	private final MvrFile file;
	private final ZipFile zip;
	private final Map<String, ZipEntry> entries;
	private final long maxSize;

	MvrArchive(MvrFile file, ZipFile zip, Map<String, ZipEntry> entries, long maxSize) {
		this.file = file;
		this.zip = zip;
		this.entries = Map.copyOf(entries);
		this.maxSize = maxSize;
	}

	/**
	 * @return The scene, the names of the other files and the warnings
	 */
	public MvrFile file() {
		return file;
	}

	public MvrScene scene() {
		return file.scene();
	}

	public boolean hasResource(String name) {
		return entries.containsKey(name);
	}

	/**
	 * @param name A name of {@link MvrFile#resourceNames()}
	 * @throws NoSuchFileException if the archive has no such file
	 */
	public InputStream openResource(String name) throws IOException {
		ZipEntry entry = entries.get(name);
		if (entry == null)
			throw new NoSuchFileException(name);
		long limit = entry.getSize() >= 0 ? Math.min(entry.getSize(), maxSize) : maxSize;
		return new LimitedInputStream(zip.getInputStream(entry), new LimitedInputStream.Budget(limit), name, true);
	}

	@Override
	public void close() throws IOException {
		zip.close();
	}

	@Override
	public String toString() {
		return "MvrArchive[" + zip.getName() + ", " + entries.size() + " files]";
	}

}
