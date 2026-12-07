package com.mystaria.showtime.move.anime;

import java.util.List;

import net.minecraft.world.phys.Vec3;

/**
 * Where a Pokémon rests: where it was sent out, corrected only when that spot is unusable (anime-movement-plan.md §5).
 * Unusable: outside the field, in the other half or too close to the middle, inside a trainer's safe zone, or, for a
 * Pokémon standing on the ground, over a hole, water, a wall or a pit. It then moves to the nearest usable cell in front
 * of its trainer (between the trainer and the middle), or the nearest usable one anywhere when none is in front.
 */
public final class HomeSpot {

	/** The safe zone round each trainer, before the Pokémon's own radius is added. */
	public static final double SAFE_RADIUS = 2.0;
	/**
	 * Where Cobblemon sends a Pokémon out is kept even inside its trainer's safe zone, unless the trainer stands this
	 * close to its body: a big Pokémon sent out near its trainer slid away at once, which looked wrong (2026-12-07).
	 */
	public static final double TOUCH = 0.5;
	/** A Pokémon whose floor is farther than this under it was sent out in the air (a flyer): its height is kept. */
	public static final double AIRBORNE = 0.75;

	private HomeSpot() {
	}

	/**
	 * The home spot of a Pokémon sent out where Cobblemon put it: kept when only the safe zones are against it and no
	 * trainer touches its body; else as {@link #settle}.
	 */
	public static Vec3 settleSentOut(Vec3 sentOut, boolean localSide, double radius, FieldGrid grid, List<Vec3> trainers) {
		return settleSentOut(sentOut, localSide, radius, grid, trainers, false, false);
	}

	/**
	 * As {@link #settleSentOut(Vec3, boolean, double, FieldGrid, List)}, for a Pokémon in the air ({@code air}: any
	 * cell of the field will do, the ground under it aside) or one that swims ({@code swims}: water cells will do).
	 */
	public static Vec3 settleSentOut(Vec3 sentOut, boolean localSide, double radius, FieldGrid grid, List<Vec3> trainers,
			boolean air, boolean swims) {
		if (!touchesTrainer(sentOut, radius, trainers) && usable(sentOut, localSide, radius, grid, List.of())) {
			FieldGrid.Cell under = grid.cellAt(sentOut);
			boolean airborne = air || under == null || Double.isNaN(under.floor()) || sentOut.y - under.floor() > AIRBORNE;
			if (airborne || under.walkable(sentOut.y) || swims && under.water()) {
				return sentOut;
			}
		}
		return settle(sentOut, localSide, radius, grid, trainers, air, swims);
	}

	/** Whether a trainer stands against or inside the body of a Pokémon at {@code spot}. */
	public static boolean touchesTrainer(Vec3 spot, double radius, List<Vec3> trainers) {
		for (Vec3 trainer : trainers) {
			if (trainer != null && Math.hypot(spot.x - trainer.x, spot.z - trainer.z) < radius + TOUCH) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The home spot of a Pokémon sent out at {@code sentOut}, of {@code radius} (half its width), on the local side
	 * (towards negative x in the field's coordinates) or the opponent's. {@code trainers}: the local trainer first, then
	 * the opponent (either may be null).
	 */
	public static Vec3 settle(Vec3 sentOut, boolean localSide, double radius, FieldGrid grid, List<Vec3> trainers) {
		return settle(sentOut, localSide, radius, grid, trainers, false, false);
	}

	/** As {@link #settle(Vec3, boolean, double, FieldGrid, List)}, for a Pokémon in the air or one that swims. */
	public static Vec3 settle(Vec3 sentOut, boolean localSide, double radius, FieldGrid grid, List<Vec3> trainers,
			boolean air, boolean swims) {
		FieldGrid.Cell under = grid.cellAt(sentOut);
		// Nothing under it within reach, or the floor well below: sent out in the air. A floor above its feet is a wall.
		boolean airborne = air || under == null || Double.isNaN(under.floor()) || sentOut.y - under.floor() > AIRBORNE;
		double groundY = sentOut.y;
		if (usable(sentOut, localSide, radius, grid, trainers)
				&& (airborne || under.walkable(groundY) || swims && under.water())) {
			return sentOut;
		}
		Vec3 own = trainers.size() > (localSide ? 0 : 1) ? trainers.get(localSide ? 0 : 1) : null;
		java.util.function.Predicate<FieldGrid.Cell> fits = c -> (airborne || c.walkable(groundY) || swims && c.water())
				&& usable(spotOn(c, airborne, sentOut.y), localSide, radius, grid, trainers);
		FieldGrid.Cell cell = own == null ? null
				: grid.nearest(sentOut, c -> fits.test(c) && inFront(spotOn(c, airborne, sentOut.y), own, localSide, grid));
		if (cell == null) {
			cell = grid.nearest(sentOut, fits);
		}
		return cell == null ? sentOut : spotOn(cell, airborne, sentOut.y);
	}

	private static Vec3 spotOn(FieldGrid.Cell cell, boolean airborne, double height) {
		return airborne || Double.isNaN(cell.floor()) ? new Vec3(cell.x() + 0.5, height, cell.z() + 0.5) : cell.centre();
	}

	/** Whether a spot is between its trainer and the middle of the field: a Pokémon fights in front of its trainer. */
	static boolean inFront(Vec3 spot, Vec3 trainer, boolean localSide, FieldGrid grid) {
		double spotAlong = grid.field().toLocal(spot).x;
		double trainerAlong = grid.field().toLocal(trainer).x;
		return localSide ? spotAlong > trainerAlong : spotAlong < trainerAlong;
	}

	/** Whether a spot is clear of every trainer's safe zone. */
	public static boolean clearOfTrainers(Vec3 spot, double radius, List<Vec3> trainers) {
		double safe = SAFE_RADIUS + radius;
		for (Vec3 trainer : trainers) {
			if (trainer != null && Math.hypot(spot.x - trainer.x, spot.z - trainer.z) < safe) {
				return false;
			}
		}
		return true;
	}

	/** The rules that hold whatever the ground: the field, its own half, the safe zones. */
	static boolean usable(Vec3 spot, boolean localSide, double radius, FieldGrid grid, List<Vec3> trainers) {
		if (!grid.inside(spot)) {
			return false;
		}
		double along = grid.field().toLocal(spot).x;
		double fromMiddle = radius + 1;
		if (localSide ? along > -fromMiddle : along < fromMiddle) {
			return false;
		}
		return clearOfTrainers(spot, radius, trainers);
	}
}
