package com.mystaria.showtime.move.anime;

import net.minecraft.world.phys.Vec3;

/**
 * Where one Pokémon is shown, where it is heading and where it rests, with the watchdog (anime-movement-plan.md §5).
 * Its rest spot is where it stays between moves: its home spot at first, then wherever the fight left it (in contact
 * after a dash, at a launch distance after backing off). Left away from it with nothing asked, the model glides back
 * there; a fault (a position that isn't a number, a spot absurdly far) sends it to its home spot. Pure logic, ticked by
 * {@link Choreographer}.
 */
public final class ActorMotion {

	/** Farther than this from home, a spot is a fault: beyond the opponent's home on any field (raised from 16 when the
	 * Pokémon started staying in contact, 2026-12-07). */
	public static final double MAX_AWAY = 24;
	/** Ticks away from its rest spot without a new command before the watchdog calls it back (3 s). */
	public static final int IDLE_LIMIT = 60;
	/**
	 * The glide, in blocks a tick: it speeds up by {@code ACCEL} a tick to its top speed, and brakes just as smoothly to
	 * stop on its goal. Fast, as in the anime (a dash across the field takes about a second), but never a jump: the old
	 * glide set off at full speed and looked jerky (2026-12-07).
	 */
	static final double SPEED_MAX = 0.6;
	static final double ACCEL = 0.12;
	/** A shove (a hit's knock-back): quicker to go and to stop, so it snaps away. */
	static final double SHOVE_MAX = 0.9;
	static final double SHOVE_ACCEL = 0.3;
	/** A walk (back to its place after a knock-out, a calm spell): slow enough to be seen walking. */
	static final double WALK_MAX = 0.15;
	static final double WALK_ACCEL = 0.03;
	private static final double ARRIVED = 0.02;
	/** How far outside a safe zone a detour passes. */
	static final double DETOUR_MARGIN = 0.4;

	private Vec3 home;
	private Vec3 rest;
	private boolean shoved;
	private boolean walking;
	private Vec3 shown;
	private Vec3 goal;
	private int idle;
	private java.util.List<Vec3> zones = java.util.List.of();
	/** Each zone's radius, the Pokémon's own included. */
	private double[] zoneRadii = new double[0];
	private double lastStep;
	private Vec3 lastMove = Vec3.ZERO;
	private Vec3 velocity = Vec3.ZERO;

	public ActorMotion(Vec3 home) {
		this.home = home;
		this.rest = home;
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

	/** Where it stays between moves. */
	public Vec3 rest() {
		return rest;
	}

	/** The home spot changed (the field moved): a Pokémon resting at home or heading there now heads to the new one. */
	public void moveHome(Vec3 spot) {
		boolean homeward = goal.equals(home);
		if (rest.equals(home)) {
			rest = spot;
		}
		home = spot;
		if (homeward) {
			goal = spot;
		}
	}

	/** Head for {@code spot} and stay there between moves. */
	public void restAt(Vec3 spot) {
		rest = spot;
		command(spot);
	}

	/** Walk to {@code spot}, at a calm pace, and stay there between moves. */
	public void walkTo(Vec3 spot) {
		restAt(spot);
		walking = true;
	}

	/** Its rest spot changes (its layer changed) without a new command: the step playing ends there. */
	public void moveRest(Vec3 spot) {
		rest = spot;
	}

	/** Shown at {@code spot} at once, with no glide: it reappears there (the second turn of Fly or Dig). */
	public void jumpTo(Vec3 spot) {
		shown = spot;
		velocity = Vec3.ZERO;
		command(spot);
	}

	/** Head back to its rest spot. */
	public void backToRest() {
		command(rest);
	}

	/** Head back to its rest spot at a walking pace: dragging itself back after a hit. */
	public void dragBackToRest() {
		command(rest);
		walking = true;
	}

	/** Shown at home at once, with no glide: the Pokémon has just been sent out there. */
	public void placeAt(Vec3 spot) {
		home = spot;
		rest = spot;
		shown = spot;
		goal = spot;
		idle = 0;
		velocity = Vec3.ZERO;
	}

	/** Head for {@code spot}: a choreography's command. */
	public void command(Vec3 spot) {
		goal = spot;
		idle = 0;
		shoved = false;
		walking = false;
	}

	/** Knocked toward {@code spot}: faster than a glide, as a hit throws it. */
	public void shove(Vec3 spot) {
		command(spot);
		shoved = true;
	}

	/**
	 * The safe zones round the trainers, given every tick: no path crosses one (plan §5), the glide goes round it.
	 * {@code radius} is the zone's, the Pokémon's own included.
	 */
	public void avoid(java.util.List<Vec3> centres, double radius) {
		double[] radii = new double[centres.size()];
		java.util.Arrays.fill(radii, radius);
		zones = centres;
		zoneRadii = radii;
	}

	/**
	 * Zones of different sizes, given every tick: the trainers' safe zones and, in doubles, the other Pokémon's bodies
	 * (plan §10, step 7: four Pokémon go round each other). {@code radii} pairs with {@code centres}.
	 */
	public void avoid(java.util.List<Vec3> centres, double[] radii) {
		if (radii.length != centres.size()) {
			throw new IllegalArgumentException("one radius per zone");
		}
		zones = centres;
		zoneRadii = radii;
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
		double max = walking ? WALK_MAX : shoved ? SHOVE_MAX : SPEED_MAX;
		double accel = walking ? WALK_ACCEL : shoved ? SHOVE_ACCEL : ACCEL;
		if (left < ARRIVED && velocity.length() <= accel) {
			shown = aim;
			velocity = Vec3.ZERO;
		} else {
			// The speed it may have to still stop on its goal (a detour's point is passed through, not stopped at).
			double brake = aim.equals(goal) ? Math.sqrt(2 * accel * left) : max;
			Vec3 wanted = left < 1.0E-9 ? Vec3.ZERO : way.scale(Math.min(max, brake) / left);
			Vec3 change = wanted.subtract(velocity);
			double length = change.length();
			velocity = length <= accel ? wanted : velocity.add(change.scale(accel / length));
			double step = velocity.length();
			if (step >= left && aim.equals(goal)) {
				shown = aim;
				velocity = Vec3.ZERO;
			} else {
				shown = shown.add(velocity);
			}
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
		double firstRadius = 0;
		for (int i = 0; i < zones.size(); i++) {
			Vec3 c = zones.get(i);
			double zoneRadius = zoneRadii[i];
			// A goal in the zone is the home's problem, not the path's. A model inside a zone (a big Pokémon sent out near
			// its trainer) heading away from its centre goes straight: along a line leaving the centre it only gets
			// farther, never deeper.
			if (c == null || Math.hypot(to.x - c.x, to.z - c.z) < zoneRadius
					|| Math.hypot(from.x - c.x, from.z - c.z) < zoneRadius && (from.x - c.x) * dx + (from.z - c.z) * dz > 0) {
				continue;
			}
			double t = Math.max(0, Math.min(1, ((c.x - from.x) * dx + (c.z - from.z) * dz) / length2));
			double px = from.x + dx * t - c.x;
			double pz = from.z + dz * t - c.z;
			if (px * px + pz * pz < zoneRadius * zoneRadius && t < firstT) {
				first = c;
				firstT = t;
				firstRadius = zoneRadius;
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
		double r = firstRadius + DETOUR_MARGIN;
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
		if (!finite(shown) || !finite(velocity)) {
			placeAt(home);
			return true;
		}
		if (!finite(goal) || !finite(rest) || shown.distanceTo(home) > MAX_AWAY || goal.distanceTo(home) > MAX_AWAY
				|| rest.distanceTo(home) > MAX_AWAY) {
			rest = home;
			command(home);
			return true;
		}
		boolean away = !goal.equals(rest) || shown.distanceTo(rest) > ARRIVED;
		if (!away) {
			idle = 0;
			return false;
		}
		if (++idle > IDLE_LIMIT) {
			command(rest);
			return true;
		}
		return false;
	}

	private static boolean finite(Vec3 v) {
		return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
	}
}
