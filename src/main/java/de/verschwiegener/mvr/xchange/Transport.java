package de.verschwiegener.mvr.xchange;

import java.io.IOException;
import java.util.UUID;

/**
 * TCP or WebSocket, the part of the protocol that differs
 */
interface Transport {

	void start() throws IOException;

	/**
	 * Sends the commit to the stations, in the background
	 */
	void announce(Commit commit);

	<T> T request(Station from, UUID fileUuid, long size, FileReceiver<T> receiver) throws IOException;

	/**
	 * Leaves the group and stops all threads
	 */
	void close();

}
