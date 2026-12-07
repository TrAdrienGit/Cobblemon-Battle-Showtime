package com.mystaria.showtime.battle;

/**
 * The third battle camera, "anime" (anime-movement-plan.md §9): the battle filmed while its Pokémon move about the field
 * as in the anime. Until its own shots come (step 5), it films with {@link BattleCameraV2}'s, and what makes it v3 is
 * the movement ({@code move.anime.Choreographer}), which plays only with it.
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
