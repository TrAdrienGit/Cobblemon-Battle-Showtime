package com.mystaria.showtime.move.anime;

/**
 * Whether one Pokémon is in the air or on the ground, and how the battle changes it (anime-movement-plan.md §7, step
 * 4). A flyer (any Pokémon Cobblemon makes fly) or a levitating one (the Levitate ability) is in the air by nature;
 * Roost lands it until its next move; Smack Down, Thousand Arrows and Ingrain ground it until it is switched out (a new
 * Pokémon gets a new layer); Gravity grounds everyone for a while; Magnet Rise and Telekinesis lift it for a few of its
 * own moves. Turns are counted in moves, since Showtime only sees the moves' animations. The layer only says where the
 * Pokémon prefers to be: it never decides whether a move hits. Pure logic.
 */
public final class AirLayer {

	/** Gravity lasts five turns: about two moves a turn in singles. */
	static final int GRAVITY_MOVES = 10;
	static final int MAGNET_RISE_MOVES = 5;
	static final int TELEKINESIS_MOVES = 3;
	/** The slow bob of a Pokémon in the air: this high either way, over this many ticks. */
	static final double BOB = 0.15;
	static final int BOB_TICKS = 60;

	private final boolean natural;
	private boolean roosted;
	private boolean grounded;
	private int gravity;
	private int lifted;

	public AirLayer(boolean natural) {
		this.natural = natural;
	}

	/** Whether it flies or levitates by nature. */
	public boolean natural() {
		return natural;
	}

	public boolean inAir() {
		return !roosted && !grounded && gravity <= 0 && (natural || lifted > 0);
	}

	/** It uses {@code move}: Roost's landing ends and a lift counts down, then the move's own change applies. */
	public void ownMove(String move) {
		roosted = false;
		if (lifted > 0) {
			lifted--;
		}
		if (move == null) {
			return;
		}
		switch (move) {
			case "roost" -> roosted = true;
			case "ingrain" -> grounded = true;
			case "magnetrise" -> {
				if (gravity <= 0 && !grounded) {
					lifted = MAGNET_RISE_MOVES;
				}
			}
			default -> {
			}
		}
	}

	/** A move used on it begins (a status move with no hit cue: Telekinesis). */
	public void targetedBy(String move) {
		if ("telekinesis".equals(move) && gravity <= 0 && !grounded) {
			lifted = TELEKINESIS_MOVES;
		}
	}

	/** A move's hit landed on it: Smack Down and Thousand Arrows bring it down until it is switched out. */
	public void hitBy(String move) {
		if ("smackdown".equals(move) || "thousandarrows".equals(move)) {
			grounded = true;
			lifted = 0;
		}
	}

	/** Any move of the battle: Gravity wears off. */
	public void anyMove() {
		if (gravity > 0) {
			gravity--;
		}
	}

	/** Gravity is used: everyone comes down, and lifts end. */
	public void gravity() {
		gravity = GRAVITY_MOVES;
		lifted = 0;
	}

	/** How high above its ground a Pokémon of that height flies: a Pidgey low, a Rayquaza high. */
	public static double height(double bodyHeight) {
		if (bodyHeight < 1) {
			return 1.5;
		}
		return bodyHeight < 2.5 ? 2.5 : 3.5;
	}

	/** The bob at game tick {@code tick}, its phase from the Pokémon ({@code seed}) so two flyers don't bob together. */
	public static double bob(long tick, int seed) {
		double phase = Math.floorMod(seed, BOB_TICKS);
		return BOB * Math.sin(2 * Math.PI * (tick + phase) / BOB_TICKS);
	}

	/** Where a two-turn move out of reach takes its user on its first turn: "up", "down", "fade", or null. */
	public static String semiWay(String move) {
		if (move == null) {
			return null;
		}
		return switch (move) {
			case "fly", "bounce", "skydrop" -> "up";
			case "dig", "dive" -> "down";
			case "phantomforce", "shadowforce" -> "fade";
			default -> null;
		};
	}
}
