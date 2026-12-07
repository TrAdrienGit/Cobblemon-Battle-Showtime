package com.mystaria.showtime.move.anime;

import net.minecraft.world.phys.Vec3;

/** Which way a moving Pokémon faces, and how fast it turns (anime-movement-plan.md §6). Pure logic, in degrees. */
public final class Facing {

	/** The fastest a model turns, in degrees a tick: a half-turn in four ticks, never a snap. */
	public static final float TURN_SPEED = 45f;

	private Facing() {
	}

	/** Minecraft's yaw of a direction on the ground, or {@code fallback} for no direction. */
	public static float yawOf(double dx, double dz, float fallback) {
		if (dx * dx + dz * dz < 1.0E-6) {
			return fallback;
		}
		return (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
	}

	/**
	 * The yaw it wants: toward the way it goes when it heads away from its opponent (going home after a hit), else
	 * toward its opponent (approaching, holding, settling).
	 */
	public static float wanted(Vec3 shown, Vec3 step, Vec3 opponent, boolean moving, float fallback) {
		double ox = opponent.x - shown.x;
		double oz = opponent.z - shown.z;
		if (moving && step.x * ox + step.z * oz < 0) {
			return yawOf(step.x, step.z, fallback);
		}
		return yawOf(ox, oz, fallback);
	}

	/** {@code current} turned toward {@code target} by at most {@code max} degrees, the short way round. */
	public static float turn(float current, float target, float max) {
		float delta = wrap(target - current);
		if (Math.abs(delta) <= max) {
			return current + delta;
		}
		return current + Math.copySign(max, delta);
	}

	/** An angle brought between -180 and 180. */
	public static float wrap(float degrees) {
		float d = degrees % 360f;
		if (d >= 180f) {
			d -= 360f;
		} else if (d < -180f) {
			d += 360f;
		}
		return d;
	}

	/** Between two yaws by {@code k} (0 to 1), the short way round. */
	public static float lerp(float from, float to, float k) {
		return from + wrap(to - from) * k;
	}
}
