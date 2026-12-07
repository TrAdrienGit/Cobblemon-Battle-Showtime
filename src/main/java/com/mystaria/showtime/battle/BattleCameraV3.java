package com.mystaria.showtime.battle;

/**
 * The third battle camera, "anime" (anime-movement-plan.md §9): the battle filmed while its Pokémon move about the field
 * as in the anime ({@code move.anime.Choreographer}, which plays only with it). It runs on {@link BattleCameraV2}'s
 * machinery (clean cuts, springs, checked shots) with what movement needs (step 5, 2026-12-07): the field's anchors
 * follow where the Pokémon are shown and only snap on a switch; a move is filmed from the side of the line between
 * its user and target, following them as they close in, then its hit from that same side (never along the line,
 * where the attacker stands after a dash); and the eye backs out of any Pokémon's body.
 */
public final class BattleCameraV3 {

	public static final int VERSION = 3;

	private BattleCameraV3() {
	}

	/** Whether the camera playing is this one: the anime-style movement plays only then. */
	public static boolean active() {
		return BattleCameraDirector.cameraVersion() == VERSION;
	}
}
