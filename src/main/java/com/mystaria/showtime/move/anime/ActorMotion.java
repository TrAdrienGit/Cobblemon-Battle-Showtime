package com.mystaria.showtime.move.anime;

import net.minecraft.world.phys.Vec3;

/**
 * Where one Pokémon is shown and where it is heading, with the watchdog that sends it home (anime-movement-plan.md §5):
 * whatever goes wrong (a position that isn't a number, a spot absurdly far, nothing asked of it for a while), the model
 * glides back to its home spot. Pure logic, ticked by {@link Choreographer}.
 */
public final class ActorMotion {

	/** Farther than this from home, a spot is a fault. */
	public static final double MAX_AWAY = 16;
	/** Ticks away from home without a new command before the watchdog calls it back (3 s). */
	public static final int IDLE_LIMIT = 60;
	/** Glide speed, in blocks a tick: a share of the distance left, kept between these. Fast, as in the anime. */
	static final double SPEED_SHARE = 0.35;
	static final double SPEED_MIN = 0.08;
	static final double SPEED_MAX = 0.9;
	private static final double ARRIVED = 0.02;
	/** How far outside a safe zone a detour passes. */
	static final double DETOUR_MARGIN = 0.4;

	private Vec3 home;
	private Vec3 shown;
	private Vec3 goal;
	private int idle;
	private java.util.List<Vec3> zones = java.util.List.of();
	private double zoneRadius;
	private double lastStep;
	private Vec3 lastMove = Vec3.ZERO;

	public ActorMotion(Vec3 home) {
		this.home = home;
		this.shown = home;
		this.goal = home;
	}

	public Vec3 home() {
		return home;
	}

	public Vec3 shown() {
		return shown;
	}

	public Vec3 goal() {
		return goal;
	}

	/** The home spot changed (the field moved): a Pokémon resting or heading home now heads to the new one. */
	public void moveHome(Vec3 spot) {
		boolean homeward = goal.equals(home);
		home = spot;
		if (homeward) {
			goal = spot;
		}
	}

	/** Shown at home at once, with no glide: the Pokémon has just been sent out there. */
	public void placeAt(Vec3 spot) {
		home = spot;
		shown = spot;
		goal = spot;
		idle = 0;
	}

	/** Head for {@code spot}: a choreography's command. */
	public void command(Vec3 spot) {
		goal = spot;
		idle = 0;
	}

	/**
	 * The safe zones round the trainers, given every tick: no path crosses one (plan §5), the glide goes round it.
	 * {@code radius} is the zone's, the Pokémon's own included.
	 */
	public void avoid(java.util.List<Vec3> centres, double radius) {
		zones = centres;
		zoneRadius = radius;
	}

	/** The way the model went during the last tick. */
	public Vec3 lastMove() {
		return lastMove;
	}

	/** How far the model went during the last tick. */
	public double lastStep() {
		return lastStep;
	}

	/** Whether the model is on its way somewhere: it is drawn walking (or flying) then. */
	public boolean moving() {
		return lastStep > MOVING_STEP;
	}

	/** Below this many blocks a tick, a model only settles: it isn't walking. */
	static final double MOVING_STEP = 0.03;

	/** For the tests: the shown position is forced, as a bug would. */
	void force(Vec3 spot) {
		shown = spot;
	}

	/** One tick: the watchdog first, then a step of the glide. Returns whether the watchdog called it home. */
	public boolean tick() {
		boolean fault = watchdog();
		Vec3 before = shown;
		Vec3 aim = detour(shown, goal);
		Vec3 way = aim.subtract(shown);
		double left = way.length();
		if (left < ARRIVED) {
			shown = aim;
		} else {
			double step = Math.min(left, Math.max(SPEED_MIN, Math.min(SPEED_MAX, left * SPEED_SHARE)));
			shown = shown.add(way.scale(step / left));
		}
		lastMove = finite(before) ? shown.subtract(before) : Vec3.ZERO;
		lastStep = lastMove.length();
		return fault;
	}

	/**
	 * Where to head now to reach {@code to} without crossing a safe zone: {@code to} itself when the straight way is
	 * clear, else a point beside the first zone in the way, on the side the Pokémon already is (the same on every
	 * client). A goal inside a zone is headed for anyway: a zone that moved onto it is the home's problem, not the path's.
	 */
	Vec3 detour(Vec3 from, Vec3 to) {
		double dx = to.x - from.x;
		double dz = to.z - from.z;
		double length2 = dx * dx + dz * dz;
		if (length2 < 1.0E-8 || zones.isEmpty()) {
			return to;
		}
		Vec3 first = null;
		double firstT = Double.MAX_VALUE;
		for (Vec3 c : zones) {
			if (c == null || Math.hypot(to.x - c.x, to.z - c.z) < zoneRadius) {
				continue;
			}
			double t = Math.max(0, Math.min(1, ((c.x - from.x) * dx + (c.z - from.z) * dz) / length2));
			double px = from.x + dx * t - c.x;
			double pz = from.z + dz * t - c.z;
			if (px * px + pz * pz < zoneRadius * zoneRadius && t < firstT) {
				first = c;
				firstT = t;
			}
		}
		if (first == null) {
			return to;
		}
		double length = Math.sqrt(length2);
		double nx = -dz / length;
		double nz = dx / length;
		// The side of the line the zone's centre is on: pass on the other one.
		double side = (first.x - from.x) * nx + (first.z - from.z) * nz;
		double sx = side > 0 ? -nx : nx;
		double sz = side > 0 ? -nz : nz;
		double r = zoneRadius + DETOUR_MARGIN;
		double y = from.y + (to.y - from.y) * firstT;
		double ox = from.x - first.x;
		double oz = from.z - first.z;
		double distance = Math.hypot(ox, oz);
		if (distance <= r + 1.0E-3) {
			// Caught inside (a trainer walked onto it): out by the way of the chosen side.
			return new Vec3(first.x + sx * (r + 0.1), y, first.z + sz * (r + 0.1));
		}
		// The tangent point on the chosen side: the way to it grazes the margin circle and never enters the zone.
		double angle = Math.acos(r / distance);
		double ux = ox / distance;
		double uz = oz / distance;
		double best = -Double.MAX_VALUE;
		Vec3 tangent = to;
		for (double a : new double[] {angle, -angle}) {
			double tx = ux * Math.cos(a) - uz * Math.sin(a);
			double tz = ux * Math.sin(a) + uz * Math.cos(a);
			double score = tx * sx + tz * sz;
			if (score > best) {
				best = score;
				tangent = new Vec3(first.x + tx * r, y, first.z + tz * r);
			}
		}
		return tangent;
	}

	private boolean watchdog() {
		if (!finite(shown)) {
			placeAt(home);
			return true;
		}
		if (!finite(goal) || shown.distanceTo(home) > MAX_AWAY || goal.distanceTo(home) > MAX_AWAY) {
			goal = home;
			idle = 0;
			return true;
		}
		boolean away = !goal.equals(home) || shown.distanceTo(home) > ARRIVED;
		if (!away) {
			idle = 0;
			return false;
		}
		if (++idle > IDLE_LIMIT) {
			goal = home;
			idle = 0;
			return true;
		}
		return false;
	}

	private static boolean finite(Vec3 v) {
		return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
	}
}
