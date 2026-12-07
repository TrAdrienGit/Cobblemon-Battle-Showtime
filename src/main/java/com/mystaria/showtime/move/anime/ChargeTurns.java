package com.mystaria.showtime.move.anime;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Which use of a two-turn move (Solar Beam, Skull Bash...) is its charging turn: Cobblemon sends the same animation on
 * both turns, so the first use is taken as the charge and the next use of the same move as the shot. Several readers
 * ask about one animation packet (the move's drawing, the movement): within the same game tick the answer stays the
 * same. A charge skipped (Power Herb, Solar Beam in the sun) is taken as a charge once, then the turns are right again.
 * Pure logic, keyed by the user.
 */
public final class ChargeTurns {

	private record Last(String move, long tick, boolean charge) {
	}

	private static final Map<Object, Last> LAST = new WeakHashMap<>();

	private ChargeTurns() {
	}

	/** Whether this use of {@code move} by {@code user}, at game tick {@code tick}, is the charging turn. */
	public static boolean charging(Object user, String move, long tick) {
		Last last = LAST.get(user);
		if (last != null && last.move.equals(move) && last.tick == tick) {
			return last.charge;
		}
		boolean charge = last == null || !last.move.equals(move) || !last.charge;
		LAST.put(user, new Last(move, tick, charge));
		return charge;
	}

	/** Another move used: the next use of a two-turn move charges again. */
	public static void used(Object user, String move, long tick) {
		Last last = LAST.get(user);
		if (last == null || !last.move.equals(move) || last.tick != tick) {
			LAST.put(user, new Last(move, tick, false));
		}
	}

	public static void reset() {
		LAST.clear();
	}
}
