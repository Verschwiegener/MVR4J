package de.verschwiegener.mvr;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Counts what is read against a limit shared by all files of an archive, protects against zip bombs. Closing it
 * does not close the underlying stream, unless asked to.
 */
final class LimitedInputStream extends FilterInputStream {

	/**
	 * Bytes left for the whole archive. Used by one reading thread.
	 */
	static final class Budget {

		private final long limit;
		private long left;

		Budget(long limit) {
			this.limit = limit;
			this.left = limit;
		}

		void consume(long bytes, String name) throws MvrException {
			left -= bytes;
			if (left < 0)
				throw new MvrException("Archive is larger than " + limit + " bytes unpacked (at " + name + ")");
		}
	}

	private final Budget budget;
	private final String name;
	private final boolean closeUnderlying;

	LimitedInputStream(InputStream in, Budget budget, String name) {
		this(in, budget, name, false);
	}

	/**
	 * @param closeUnderlying true if closing this stream closes the underlying one, e.g. a single entry of a zip
	 *                        file
	 */
	LimitedInputStream(InputStream in, Budget budget, String name, boolean closeUnderlying) {
		super(in);
		this.budget = budget;
		this.name = name;
		this.closeUnderlying = closeUnderlying;
	}

	@Override
	public int read() throws IOException {
		int b = super.read();
		if (b >= 0)
			budget.consume(1, name);
		return b;
	}

	@Override
	public int read(byte[] buffer, int offset, int length) throws IOException {
		int n = super.read(buffer, offset, length);
		if (n > 0)
			budget.consume(n, name);
		return n;
	}

	@Override
	public long skip(long n) throws IOException {
		long skipped = super.skip(n);
		if (skipped > 0)
			budget.consume(skipped, name);
		return skipped;
	}

	@Override
	public void close() throws IOException {
		// otherwise the archive stays open, it belongs to the reader
		if (closeUnderlying)
			in.close();
	}

	@Override
	public boolean markSupported() {
		return false;
	}

}
