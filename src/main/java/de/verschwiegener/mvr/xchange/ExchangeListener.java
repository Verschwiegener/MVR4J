package de.verschwiegener.mvr.xchange;

/**
 * Events of an {@link MvrExchange}. Called one after another on a thread of the library, a method must not block:
 * hand long work to another thread.
 */
public interface ExchangeListener {

	/**
	 * A station joined the group, or this station joined it
	 */
	default void stationJoined(Station station) {
	}

	/**
	 * A station left or is no longer reachable
	 */
	default void stationLeft(Station station) {
	}

	/**
	 * A station offers a new version, it is not downloaded. Also called for the versions a station offers when it
	 * joins.
	 */
	default void commitReceived(Station from, Commit commit) {
	}

	/**
	 * Something went wrong in the background, e.g. a station could not be reached. The exchange keeps running.
	 */
	default void problem(String message) {
	}

}
