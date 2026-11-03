package de.verschwiegener.mvr.xchange;

import java.io.Closeable;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.StandardSocketOptions;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery of the TCP mode over mDNS / DNS-SD: announces the own station as service {@code _mvrxchange._tcp.local.}
 * and finds the others.
 * <p>
 * The instance name of the service is the group, as the MVR specification and BlenderDMX do. All stations of a
 * group therefore share one instance name and answer for it together; a station is told apart by the StationUUID
 * in its TXT record and its own host name. The own name is not probed or changed on a conflict. Instance names of
 * the form {@code station.group} and names renamed by other responders ({@code group #2}, {@code group (2)}) are
 * understood too.
 */
final class MdnsDiscovery implements Closeable {

	static final String SERVICE = "_mvrxchange._tcp.local";
	private static final String SERVICES = "_services._dns-sd._udp.local";
	private static final int PORT = 5353;
	private static final InetAddress GROUP;
	/**
	 * Seconds the records of the own station stay valid
	 */
	static final long TTL = 120;
	/**
	 * Queries after the start, then every {@link #QUERY_INTERVAL_MS}
	 */
	private static final long[] FIRST_QUERIES_MS = { 0, 1000, 3000 };
	private static final long QUERY_INTERVAL_MS = 20_000;

	static {
		try {
			GROUP = InetAddress.getByName("224.0.0.251");
		} catch (UnknownHostException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	/**
	 * The own station
	 *
	 * @param instance Instance name, the group
	 * @param host     Host name, e.g. "zeuslightingx-1a2b3c4d.local"
	 */
	record Advertisement(String instance, String host, int port, Map<String, String> txt, Inet4Address address) {

		String serviceName() {
			return instance.replace(".", "\\.") + "." + SERVICE;
		}
	}

	/**
	 * A station that announced itself
	 */
	record Found(UUID station, String name, String group, InetSocketAddress address) {
	}

	interface Listener {

		void found(Found station);

		void lost(UUID station);
	}

	private final MulticastSocket socket;
	private final Advertisement advertisement;
	private final UUID own;
	private final Listener listener;
	/**
	 * Station uuid → time its records expire, read by the timer thread
	 */
	private final Map<UUID, Long> expires = new ConcurrentHashMap<>();
	private final List<Thread> threads = new ArrayList<>();
	private volatile boolean closed;

	private MdnsDiscovery(MulticastSocket socket, Advertisement advertisement, UUID own, Listener listener) {
		this.socket = socket;
		this.advertisement = advertisement;
		this.own = own;
		this.listener = listener;
	}

	/**
	 * @param advertisement The own station, null to only search
	 * @throws IOException if the mDNS port can not be opened on the interface
	 */
	static MdnsDiscovery start(NetworkInterface networkInterface, Advertisement advertisement, UUID own,
			Listener listener) throws IOException {
		MulticastSocket socket = new MulticastSocket(null);
		try {
			socket.setReuseAddress(true);
			socket.bind(new InetSocketAddress(PORT));
			socket.setNetworkInterface(networkInterface);
			socket.setTimeToLive(255);
			// several stations on one computer see each other
			socket.setOption(StandardSocketOptions.IP_MULTICAST_LOOP, true);
			socket.joinGroup(new InetSocketAddress(GROUP, PORT), networkInterface);
		} catch (IOException e) {
			socket.close();
			throw new IOException("mDNS can not be started on " + networkInterface.getName() + ": " + e.getMessage(), e);
		}
		MdnsDiscovery discovery = new MdnsDiscovery(socket, advertisement, own, listener);
		discovery.threads.add(Thread.ofVirtual().name("mvrx-mdns-receive").start(discovery::receive));
		discovery.threads.add(Thread.ofVirtual().name("mvrx-mdns-timer").start(discovery::timer));
		return discovery;
	}

	private void receive() {
		byte[] buffer = new byte[9000];
		while (!closed) {
			DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
			try {
				socket.receive(packet);
			} catch (IOException e) {
				if (!closed)
					sleep(100);
				continue;
			}
			Dns.Message message;
			try {
				message = Dns.decode(packet.getData(), packet.getLength());
			} catch (IllegalArgumentException e) {
				continue; // other traffic on 5353 is none of our business
			}
			if (message.response())
				response(message, packet.getAddress());
			else
				query(message, (InetSocketAddress) packet.getSocketAddress());
		}
	}

	/**
	 * Queries and announcements after the start, then a query now and then. Expired stations are reported lost.
	 */
	private void timer() {
		long start = System.currentTimeMillis();
		int next = 0;
		long lastQuery = 0;
		while (!closed) {
			long now = System.currentTimeMillis();
			boolean early = next < FIRST_QUERIES_MS.length && now - start >= FIRST_QUERIES_MS[next];
			if (early || now - lastQuery >= QUERY_INTERVAL_MS) {
				if (early && next < 2 && advertisement != null)
					send(announcement(TTL), null);
				send(new Dns.Message(0, false, List.of(new Dns.Question(SERVICE, Dns.TYPE_PTR, false)), List.of(),
						List.of()), null);
				lastQuery = now;
				if (early)
					next++;
			}
			for (Iterator<Map.Entry<UUID, Long>> it = expires.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Long> entry = it.next();
				if (entry.getValue() < now) {
					it.remove();
					listener.lost(entry.getKey());
				}
			}
			sleep(250);
		}
	}

	private void query(Dns.Message message, InetSocketAddress from) {
		if (advertisement == null)
			return;
		boolean answer = false;
		boolean services = false;
		for (Dns.Question question : message.questions()) {
			boolean anyType = question.type() == Dns.TYPE_ANY;
			if (Dns.sameName(question.name(), SERVICE) && (anyType || question.type() == Dns.TYPE_PTR))
				answer = true;
			else if (Dns.sameName(question.name(), advertisement.serviceName())
					&& (anyType || question.type() == Dns.TYPE_SRV || question.type() == Dns.TYPE_TXT))
				answer = true;
			else if (Dns.sameName(question.name(), advertisement.host())
					&& (anyType || question.type() == Dns.TYPE_A))
				answer = true;
			else if (Dns.sameName(question.name(), SERVICES) && (anyType || question.type() == Dns.TYPE_PTR))
				services = true;
		}
		if (services)
			send(new Dns.Message(0, true, List.of(), List.of(new Dns.Ptr(SERVICES, TTL, SERVICE)), List.of()), null);
		if (!answer)
			return;
		Dns.Message response = announcement(TTL);
		if (from.getPort() != PORT) {
			// legacy unicast query, e.g. from a plain DNS tool: answered directly with its id and questions
			send(new Dns.Message(message.id(), true, message.questions(), response.answers(),
					response.additionals()), from);
		} else {
			send(response, null);
		}
	}

	private void response(Dns.Message message, InetAddress from) {
		List<Dns.Record> records = message.records();
		for (Dns.Record record : records) {
			if (!(record instanceof Dns.Srv srv) || !Dns.normalize(srv.name()).endsWith("." + SERVICE))
				continue;
			Dns.Txt txt = null;
			Inet4Address address = null;
			for (Dns.Record other : records) {
				if (other instanceof Dns.Txt candidate && Dns.sameName(candidate.name(), srv.name()))
					txt = candidate;
				if (other instanceof Dns.A a && Dns.sameName(a.name(), srv.target()))
					address = a.address();
			}
			if (txt == null) {
				// ask for the rest, the station answers with SRV and TXT together
				send(new Dns.Message(0, false, List.of(new Dns.Question(srv.name(), Dns.TYPE_ANY, false)), List.of(),
						List.of()), null);
				continue;
			}
			UUID station = Messages.parseUuid(txt.values().get("StationUUID"));
			if (station == null || station.equals(own))
				continue;
			if (srv.ttl() == 0) {
				if (expires.remove(station) != null)
					listener.lost(station);
				continue;
			}
			InetAddress host = address != null ? address : from;
			expires.put(station, System.currentTimeMillis() + Math.max(srv.ttl(), 10) * 1000);
			listener.found(new Found(station, txt.values().getOrDefault("StationName", ""), group(srv.name()),
					new InetSocketAddress(host, srv.port())));
		}
	}

	/**
	 * @return The label before "_mvrxchange", "group" for "station.group._mvrxchange._tcp.local". Responders that
	 *         insist on unique instance names rename the second station of a group to "group #2" (Avahi) or
	 *         "group (2)" (Bonjour), the suffix is removed.
	 */
	static String group(String serviceName) {
		List<String> labels = Dns.labels(serviceName);
		for (int i = 1; i < labels.size(); i++) {
			if (labels.get(i).toLowerCase(Locale.ROOT).equals("_mvrxchange"))
				return RENAMED.matcher(labels.get(i - 1)).replaceFirst("");
		}
		return "";
	}

	private static final java.util.regex.Pattern RENAMED = java.util.regex.Pattern.compile("\\s+(#\\d+|\\(\\d+\\))$");

	private Dns.Message announcement(long ttl) {
		String service = advertisement.serviceName();
		return new Dns.Message(0, true, List.of(), List.of(new Dns.Ptr(SERVICE, ttl, service)),
				List.of(new Dns.Srv(service, ttl, advertisement.port(), advertisement.host()),
						new Dns.Txt(service, ttl, advertisement.txt()),
						new Dns.A(advertisement.host(), ttl, advertisement.address(), true)));
	}

	/**
	 * @param to Null for the multicast group
	 */
	private void send(Dns.Message message, InetSocketAddress to) {
		byte[] data = Dns.encode(message);
		try {
			socket.send(new DatagramPacket(data, data.length, to != null ? to : new InetSocketAddress(GROUP, PORT)));
		} catch (IOException e) {
			// the network may be gone for a moment, the next query tries again
		}
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * Says goodbye (records with TTL 0) and stops
	 */
	@Override
	public void close() {
		if (closed)
			return;
		if (advertisement != null)
			send(announcement(0), null);
		closed = true;
		socket.close();
		for (Thread thread : threads) {
			try {
				thread.join(1000);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
	}

	/**
	 * @param preferred Address of the wanted interface, null for the interface of the default route, or else the
	 *                  first running one with multicast and IPv4 that is no bridge of Docker or a VM
	 * @throws SocketException if there is no such interface
	 */
	static NetworkInterface pickInterface(InetAddress preferred) throws SocketException {
		if (preferred != null) {
			NetworkInterface chosen = NetworkInterface.getByInetAddress(preferred);
			if (chosen == null)
				throw new SocketException("No network interface has the address " + preferred.getHostAddress());
			return chosen;
		}
		NetworkInterface route = defaultRoute();
		if (route != null && usable(route))
			return route;
		for (NetworkInterface candidate : NetworkInterface.networkInterfaces().toList()) {
			String name = candidate.getName();
			if (usable(candidate) && !candidate.isVirtual() && !name.startsWith("docker") && !name.startsWith("br-")
					&& !name.startsWith("veth") && !name.startsWith("virbr"))
				return candidate;
		}
		throw new SocketException("No network interface with multicast and IPv4 found");
	}

	private static boolean usable(NetworkInterface candidate) throws SocketException {
		return candidate.isUp() && !candidate.isLoopback() && candidate.supportsMulticast() && ipv4(candidate) != null;
	}

	/**
	 * Asks the routing table without sending anything: a connected UDP socket gets the local address of the route
	 */
	private static NetworkInterface defaultRoute() {
		try (java.net.DatagramSocket probe = new java.net.DatagramSocket()) {
			probe.connect(InetAddress.getByName("192.0.2.1"), 9); // TEST-NET-1, never answered
			InetAddress local = probe.getLocalAddress();
			return local == null || local.isAnyLocalAddress() ? null : NetworkInterface.getByInetAddress(local);
		} catch (IOException e) {
			return null;
		}
	}

	static Inet4Address ipv4(NetworkInterface networkInterface) {
		return networkInterface.inetAddresses().filter(Inet4Address.class::isInstance).map(Inet4Address.class::cast)
				.findFirst().orElse(null);
	}

}
