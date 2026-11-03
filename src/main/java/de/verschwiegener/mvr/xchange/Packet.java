package de.verschwiegener.mvr.xchange;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import de.verschwiegener.mvr.MvrException;

/**
 * Framing of the TCP mode: a header of 28 bytes (big endian) and the payload.
 *
 * <pre>
 * int  MVR_PACKAGE_HEADER  778682
 * int  MVR_PACKAGE_VERSION 1
 * int  MVR_PACKAGE_NUMBER  0
 * int  MVR_PACKAGE_COUNT   1
 * int  MVR_PACKAGE_TYPE    0 = JSON (UTF-8), 1 = MVR file
 * long MVR_PAYLOAD_LENGTH
 * </pre>
 */
final class Packet {

	static final int MAGIC = 778682;
	static final int VERSION = 1;
	static final int TYPE_JSON = 0;
	static final int TYPE_FILE = 1;
	/**
	 * Messages are small, a larger JSON payload is refused
	 */
	static final int MAX_JSON = 16 * 1024 * 1024;
	private static final int BUFFER = 64 * 1024;

	record Header(int type, long length) {
	}

	private Packet() {
	}

	static void writeJson(OutputStream out, Map<String, Object> message) throws IOException {
		byte[] payload = Json.write(message).getBytes(StandardCharsets.UTF_8);
		DataOutputStream data = new DataOutputStream(out);
		header(data, TYPE_JSON, payload.length);
		data.write(payload);
		data.flush();
	}

	/**
	 * Copies exactly {@code size} bytes of the content
	 *
	 * @throws MvrException if the content is shorter
	 */
	static void writeFile(OutputStream out, long size, InputStream content) throws IOException {
		DataOutputStream data = new DataOutputStream(out);
		header(data, TYPE_FILE, size);
		byte[] buffer = new byte[BUFFER];
		long left = size;
		while (left > 0) {
			int n = content.read(buffer, 0, (int) Math.min(buffer.length, left));
			if (n < 0)
				throw new MvrException("File ended " + left + " bytes before its announced size " + size);
			data.write(buffer, 0, n);
			left -= n;
		}
		data.flush();
	}

	private static void header(DataOutputStream data, int type, long length) throws IOException {
		data.writeInt(MAGIC);
		data.writeInt(VERSION);
		data.writeInt(0);
		data.writeInt(1);
		data.writeInt(type);
		data.writeLong(length);
	}

	/**
	 * @return The header, null if the stream ended before a new packet
	 * @throws MvrException if the data is no MVR-xchange packet
	 */
	static Header readHeader(DataInputStream in) throws IOException {
		int magic;
		try {
			magic = in.readInt();
		} catch (EOFException e) {
			return null;
		}
		if (magic != MAGIC)
			throw new MvrException("Not an MVR-xchange packet");
		in.readInt(); // version
		in.readInt(); // number
		in.readInt(); // count
		int type = in.readInt();
		long length = in.readLong();
		if (length < 0)
			throw new MvrException("Negative payload length");
		return new Header(type, length);
	}

	static Map<String, Object> readJson(DataInputStream in, Header header) throws IOException {
		if (header.length() > MAX_JSON)
			throw new MvrException("JSON message of " + header.length() + " bytes is too large");
		byte[] payload = in.readNBytes((int) header.length());
		if (payload.length != header.length())
			throw new MvrException("Connection closed inside a message");
		try {
			return Json.parseObject(new String(payload, StandardCharsets.UTF_8));
		} catch (IllegalArgumentException e) {
			throw new MvrException("Broken MVR-xchange message: " + e.getMessage(), e);
		}
	}

	static void skip(InputStream in, long length) throws IOException {
		long left = length;
		while (left > 0) {
			long skipped = in.skip(left);
			if (skipped <= 0) {
				if (in.read() < 0)
					throw new EOFException("Connection closed inside a packet");
				skipped = 1;
			}
			left -= skipped;
		}
	}

}
