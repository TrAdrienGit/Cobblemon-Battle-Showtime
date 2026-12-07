package com.mystaria.showtime.battle;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The battlefield's frame: both sides, the middle, the axis from the local side to the opponent's and the axis across.
 * Shared by the cameras and the anime-style movement (anime-movement-plan.md §5), so they agree on where the field is.
 * Local coordinates: {@code x} along {@link #axis} (from the local side towards the opponent), {@code z} along
 * {@link #side}, {@code y} up, origin at {@link #center}.
 *
 * @param localMon    the local side's active Pokémon, or null
 * @param opponentMon the opponent's active Pokémon, or null
 */
public record BattleField(Vec3 local, Vec3 opponent, Vec3 center, Vec3 axis, Vec3 side, double gap, Entity localMon,
		Entity opponentMon) {

	/** The field between two points; null when they are (nearly) the same point, which has no axis. */
	public static BattleField between(Vec3 local, Vec3 opponent, Entity localMon, Entity opponentMon) {
		Vec3 flat = new Vec3(opponent.x - local.x, 0, opponent.z - local.z);
		double length = flat.length();
		if (length < 1.0E-3) {
			return null;
		}
		Vec3 axis = flat.scale(1 / length);
		Vec3 side = new Vec3(-axis.z, 0, axis.x);
		return new BattleField(local, opponent, local.add(opponent).scale(0.5), axis, side, local.distanceTo(opponent),
				localMon, opponentMon);
	}

	/** A world point in the field's coordinates. */
	public Vec3 toLocal(Vec3 world) {
		Vec3 d = world.subtract(center);
		return new Vec3(d.dot(axis), d.y, d.dot(side));
	}

	/** A point of the field's coordinates in the world. */
	public Vec3 toWorld(Vec3 local) {
		return center.add(axis.scale(local.x)).add(side.scale(local.z)).add(0, local.y, 0);
	}
}
