package de.verschwiegener.mvr.xchange;

import java.io.ByteArrayOutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * DNS messages as mDNS uses them (RFC 1035, RFC 6762, RFC 6763): questions and the record types PTR, SRV, TXT and
 * A. Names are written without compression and read with it.
 */
final class Dns {

	static final int TYPE_A = 1;
	static final int TYPE_PTR = 12;
	static final int TYPE_TXT = 16;
	static final int TYPE_SRV = 33;
	static final int TYPE_ANY = 255;
	private static final int CLASS_IN = 1;
	/**
	 * In questions: answer by unicast. In records: cache flush, the record replaces older ones.
	 */
	private static final int TOP_BIT = 0x8000;
	private static final int FLAG_RESPONSE = 0x8000;
	private static final int FLAG_AUTHORITATIVE = 0x0400;
	private static final int MAX_JUMPS = 32;

	record Question(String name, int type, boolean unicast) {
	}

	sealed interface Record {

		String name();

		long ttl();
	}

	record Ptr(String name, long ttl, String target) implements Record {
	}

	record Srv(String name, long ttl, int port, String target) implements Record {
	}

	record Txt(String name, long ttl, Map<String, String> values) implements Record {
	}

	record A(String name, long ttl, Inet4Address address, boolean cacheFlush) implements Record {
	}

	/**
	 * @param records All answer, authority and additional records, types other than PTR, SRV, TXT and A are left
	 *                out
	 */
	record Message(int id, boolean response, List<Question> questions, List<Record> answers,
			List<Record> additionals) {

		Message {
			questions = List.copyOf(questions);
			answers = List.copyOf(answers);
			additionals = List.copyOf(additionals);
		}

		List<Record> records() {
			List<Record> all = new ArrayList<>(answers);
			all.addAll(additionals);
			return all;
		}
	}

	private Dns() {
	}

	/**
	 * Names are compared without case and without the final dot
	 */
	static boolean sameName(String a, String b) {
		return normalize(a).equals(normalize(b));
	}

	static String normalize(String name) {
		String lower = name.toLowerCase(Locale.ROOT);
		return lower.endsWith(".") ? lower.substring(0, lower.length() - 1) : lower;
	}

	static byte[] encode(Message message) {
		ByteArrayOutputStream out = new ByteArrayOutputStream(512);
		short16(out, message.id());
		short16(out, message.response() ? FLAG_RESPONSE | FLAG_AUTHORITATIVE : 0);
		short16(out, message.questions().size());
		short16(out, message.answers().size());
		short16(out, 0);
		short16(out, message.additionals().size());
		for (Question question : message.questions()) {
			name(out, question.name());
			short16(out, question.type());
			short16(out, CLASS_IN | (question.unicast() ? TOP_BIT : 0));
		}
		for (Record record : message.answers())
			record(out, record);
		for (Record record : message.additionals())
			record(out, record);
		return out.toByteArray();
	}

	private static void record(ByteArrayOutputStream out, Record record) {
		name(out, record.name());
		ByteArrayOutputStream data = new ByteArrayOutputStream();
		int type;
		boolean flush = false;
		switch (record) {
		case Ptr ptr -> {
			type = TYPE_PTR;
			name(data, ptr.target());
		}
		case Srv srv -> {
			type = TYPE_SRV;
			short16(data, 0); // priority
			short16(data, 0); // weight
			short16(data, srv.port());
			name(data, srv.target());
		}
		case Txt txt -> {
			type = TYPE_TXT;
			if (txt.values().isEmpty())
				data.write(0);
			for (Map.Entry<String, String> entry : txt.values().entrySet()) {
				byte[] text = (entry.getKey() + "=" + entry.getValue()).getBytes(StandardCharsets.UTF_8);
				int length = Math.min(text.length, 255);
				data.write(length);
				data.write(text, 0, length);
			}
		}
		case A a -> {
			type = TYPE_A;
			flush = a.cacheFlush();
			data.writeBytes(a.address().getAddress());
		}
		}
		short16(out, type);
		short16(out, CLASS_IN | (flush ? TOP_BIT : 0));
		long ttl = record.ttl();
		short16(out, (int) (ttl >>> 16));
		short16(out, (int) ttl);
		short16(out, data.size());
		out.writeBytes(data.toByteArray());
	}

	private static void name(ByteArrayOutputStream out, String name) {
		for (String label : labels(name)) {
			byte[] bytes = label.getBytes(StandardCharsets.UTF_8);
			if (bytes.length == 0)
				continue;
			int length = Math.min(bytes.length, 63);
			out.write(length);
			out.write(bytes, 0, length);
		}
		out.write(0);
	}

	/**
	 * Splits at dots, a dot escaped as {@code \.} stays in its label (instance names may contain dots)
	 */
	static List<String> labels(String name) {
		List<String> labels = new ArrayList<>();
		StringBuilder label = new StringBuilder();
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if (c == '\\' && i + 1 < name.length()) {
				label.append(name.charAt(++i));
			} else if (c == '.') {
				labels.add(label.toString());
				label.setLength(0);
			} else {
				label.append(c);
			}
		}
		labels.add(label.toString());
		return labels;
	}

	private static void short16(ByteArrayOutputStream out, int value) {
		out.write((value >>> 8) & 0xff);
		out.write(value & 0xff);
	}

	/**
	 * @throws IllegalArgumentException if the data is no DNS message
	 */
	static Message decode(byte[] data, int length) {
		ByteBuffer buffer = ByteBuffer.wrap(data, 0, length);
		try {
			int id = Short.toUnsignedInt(buffer.getShort());
			int flags = Short.toUnsignedInt(buffer.getShort());
			int questions = Short.toUnsignedInt(buffer.getShort());
			int answers = Short.toUnsignedInt(buffer.getShort());
			int authorities = Short.toUnsignedInt(buffer.getShort());
			int additionals = Short.toUnsignedInt(buffer.getShort());
			List<Question> questionList = new ArrayList<>();
			for (int i = 0; i < questions; i++) {
				String name = readName(buffer, data, length);
				int type = Short.toUnsignedInt(buffer.getShort());
				int clazz = Short.toUnsignedInt(buffer.getShort());
				questionList.add(new Question(name, type, (clazz & TOP_BIT) != 0));
			}
			List<Record> answerList = new ArrayList<>();
			List<Record> additionalList = new ArrayList<>();
			for (int i = 0; i < answers + authorities + additionals; i++) {
				Record record = readRecord(buffer, data, length);
				if (record != null)
					(i < answers ? answerList : additionalList).add(record);
			}
			return new Message(id, (flags & FLAG_RESPONSE) != 0, questionList, answerList, additionalList);
		} catch (BufferUnderflowException | IndexOutOfBoundsException e) {
			throw new IllegalArgumentException("Broken DNS message", e);
		}
	}

	private static Record readRecord(ByteBuffer buffer, byte[] data, int length) {
		String name = readName(buffer, data, length);
		int type = Short.toUnsignedInt(buffer.getShort());
		int clazz = Short.toUnsignedInt(buffer.getShort());
		long ttl = Integer.toUnsignedLong(buffer.getInt());
		int dataLength = Short.toUnsignedInt(buffer.getShort());
		int start = buffer.position();
		int end = start + dataLength;
		if (end > length)
			throw new IllegalArgumentException("Record longer than the message");
		Record record = switch (type) {
		case TYPE_PTR -> new Ptr(name, ttl, readName(buffer, data, length));
		case TYPE_SRV -> {
			buffer.getShort();
			buffer.getShort();
			int port = Short.toUnsignedInt(buffer.getShort());
			yield new Srv(name, ttl, port, readName(buffer, data, length));
		}
		case TYPE_TXT -> {
			Map<String, String> values = new LinkedHashMap<>();
			while (buffer.position() < end) {
				int size = Byte.toUnsignedInt(buffer.get());
				if (buffer.position() + size > end)
					throw new IllegalArgumentException("TXT string longer than its record");
				String text = new String(data, buffer.position(), size, StandardCharsets.UTF_8);
				buffer.position(buffer.position() + size);
				int equals = text.indexOf('=');
				if (!text.isEmpty())
					values.put(equals < 0 ? text : text.substring(0, equals), equals < 0 ? "" : text.substring(equals + 1));
			}
			yield new Txt(name, ttl, values);
		}
		case TYPE_A -> {
			if (dataLength != 4)
				yield null;
			byte[] address = new byte[4];
			buffer.get(address);
			try {
				yield new A(name, ttl, (Inet4Address) InetAddress.getByAddress(address), (clazz & TOP_BIT) != 0);
			} catch (UnknownHostException e) {
				yield null;
			}
		}
		default -> null;
		};
		buffer.position(end);
		return record;
	}

	private static String readName(ByteBuffer buffer, byte[] data, int length) {
		StringBuilder name = new StringBuilder();
		int position = buffer.position();
		int jumps = 0;
		boolean jumped = false;
		while (true) {
			if (position >= length)
				throw new IllegalArgumentException("Name runs past the message");
			int size = Byte.toUnsignedInt(data[position]);
			if (size == 0) {
				position++;
				break;
			}
			if ((size & 0xc0) == 0xc0) {
				if (position + 1 >= length || ++jumps > MAX_JUMPS)
					throw new IllegalArgumentException("Broken name compression");
				int target = ((size & 0x3f) << 8) | Byte.toUnsignedInt(data[position + 1]);
				if (!jumped)
					buffer.position(position + 2);
				jumped = true;
				position = target;
				continue;
			}
			if (position + 1 + size > length)
				throw new IllegalArgumentException("Label runs past the message");
			if (!name.isEmpty())
				name.append('.');
			name.append(new String(data, position + 1, size, StandardCharsets.UTF_8).replace(".", "\\."));
			position += 1 + size;
		}
		if (!jumped)
			buffer.position(position);
		return name.toString();
	}

}
