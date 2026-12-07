package com.mystaria.showtime.move.anime;

/**
 * The ground under the field, column by column: the world in game ({@link WorldGround}), a made-up one in the tests.
 */
public interface Ground {

	/**
	 * The top of the ground in the block column {@code (x, z)}, searched from a little above {@code nearY} down to a
	 * few blocks under it; {@code NaN} when there is none in that range (a hole, a cliff).
	 */
	double floor(int x, int z, double nearY);

	/** Whether water stands on that floor: a swimmer's spot, never a walker's. */
	boolean water(int x, int z, double floorY);
}
