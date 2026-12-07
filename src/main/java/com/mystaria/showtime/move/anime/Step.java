package com.mystaria.showtime.move.anime;

import net.minecraft.world.phys.Vec3;

/**
 * One choreography an actor is playing (anime-movement-plan.md §8): it commands the actor's {@link ActorMotion} tick by
 * tick and ends by leaving it at a rest spot. A new one cuts the one playing (the server never waits: plan §4.3). Pure
 * logic.
 */
public abstract class Step {

	/** Ticks since the step started. */
	protected int age;

	/** The first tick: give the motion its first command. */
	protected abstract void start(ActorMotion motion);

	/** A tick; false once the step is over (the actor has been sent home). */
	protected abstract boolean tick(ActorMotion motion);

	/** The move's hit landed (Cobblemon's impact cue). */
	protected void hit() {
	}

	/** Whether the model keeps facing its opponent while it moves (a step back, a knock-back), never its way. */
	protected boolean facesOpponent() {
		return false;
	}

	/** Whether it is drawn walking (or flying) while it moves: not when it is knocked back. */
	protected boolean walks() {
		return true;
	}

	/** Whether it ended in contact with its opponent, and stays there. */
	protected boolean engaged() {
		return false;
	}

	/**
	 * The physical dash: to contact with the target, the hit, and it stays there, engaged (a fighter stays at close
	 * quarters, 2026-12-07). Too long on the way (a blocked or far path): back to its rest spot.
	 */
	public static final class Dash extends Step {

		/** At most this long to reach the target (a far or blocked way): then back home. */
		static final int APPROACH_LIMIT = 30;
		/** At contact, how long the hit is waited for before ending without it (a move with no impact cue). */
		static final int CONTACT_WAIT = 25;
		/** After the hit, held in contact this long. */
		static final int HIT_HOLD = 6;
		/** This close to its arc's top, a leap heads for the contact. */
		static final double VIA_REACH = 0.6;

		private enum Phase { APPROACH, CONTACT, HOLD, DONE }

		private final Vec3 contact;
		private final boolean fast;
		private final boolean pivot;
		private final boolean recoil;
		private final boolean force;
		/** A point the dash goes through first (a leap's arc), or null. */
		private final Vec3 via;
		/** Between the ground and the air: the attacker doesn't stay in contact (2026-12-07). */
		private final boolean across;
		private boolean viaPassed;
		private Phase phase = Phase.APPROACH;
		private int phaseAge;
		private boolean struck;
		private boolean reached;

		public Dash(Vec3 contact) {
			this(contact, false, false, false, false);
		}

		/**
		 * {@code fast}: a priority move, close to a blink. {@code pivot}: heads home after the hit (U-turn).
		 * {@code recoil}: staggers after its own hit. {@code force}: the hit blows the target back to its trainer.
		 */
		public Dash(Vec3 contact, boolean fast, boolean pivot, boolean recoil, boolean force) {
			this(contact, fast, pivot, recoil, force, null, false);
		}

		/**
		 * {@code via}: a point it goes through first (a leap up to a flyer), or null. {@code across}: the attacker and its
		 * target are not in the same layer (ground, air): it goes back to its distance after the hit.
		 */
		public Dash(Vec3 contact, boolean fast, boolean pivot, boolean recoil, boolean force, Vec3 via, boolean across) {
			this.via = via;
			this.across = across;
			this.contact = contact;
			this.fast = fast;
			this.pivot = pivot;
			this.recoil = recoil;
			this.force = force;
		}

		@Override
		protected void start(ActorMotion motion) {
			if (via != null) {
				// A leap: snappy on both legs.
				motion.shove(via);
			} else if (fast) {
				motion.shove(contact);
			} else {
				motion.command(contact);
			}
		}

		@Override
		protected void hit() {
			struck = true;
			if (phase == Phase.HOLD) {
				// Another hit of a multi-hit move: held in contact again.
				phaseAge = 0;
			}
		}

		public boolean pivot() {
			return pivot;
		}

		public boolean recoil() {
			return recoil;
		}

		public boolean force() {
			return force;
		}

		public boolean across() {
			return across;
		}

		@Override
		protected boolean tick(ActorMotion motion) {
			age++;
			phaseAge++;
			switch (phase) {
				case APPROACH -> {
					if (via != null && !viaPassed && motion.shown().distanceTo(via) < VIA_REACH) {
						viaPassed = true;
						motion.shove(contact);
					}
					if (motion.shown().equals(contact)) {
						reached = true;
						to(struck ? Phase.HOLD : Phase.CONTACT);
					} else if (phaseAge > APPROACH_LIMIT) {
						to(Phase.DONE);
					}
				}
				case CONTACT -> {
					if (struck) {
						to(Phase.HOLD);
					} else if (phaseAge > CONTACT_WAIT) {
						to(Phase.DONE);
					}
				}
				case HOLD -> {
					if (phaseAge >= HIT_HOLD) {
						to(Phase.DONE);
					}
				}
				case DONE -> {
				}
			}
			if (phase == Phase.DONE) {
				if (reached) {
					motion.restAt(contact);
				} else {
					motion.backToRest();
				}
				return false;
			}
			return true;
		}

		@Override
		protected boolean engaged() {
			return reached;
		}

		private void to(Phase next) {
			phase = next;
			phaseAge = 0;
		}

		public boolean struck() {
			return struck;
		}
	}

	/**
	 * The target of a hit: knocked back, clearly and fast, with a little jolt up, then back to its rest spot (into
	 * contact again when it was engaged). 0.7 blocks could not be seen in game (2026-12-07).
	 */
	public static final class Stagger extends Step {

		/** How far a hit pushes the target back. */
		public static final double DISTANCE = 1.5;
		/** The jolt: how high it goes on the way out. */
		public static final double HOP = 0.35;
		/** The way out (up), then the landing, each for at most this long. */
		static final int OUT_TICKS = 4;
		static final int LAND_TICKS = 4;

		private final Vec3 spot;
		private boolean landing;

		public Stagger(Vec3 spot) {
			this.spot = spot;
		}

		@Override
		protected void start(ActorMotion motion) {
			motion.shove(spot.add(0, HOP, 0));
		}

		@Override
		protected boolean tick(ActorMotion motion) {
			age++;
			if (!landing) {
				if (motion.shown().equals(motion.goal()) || age >= OUT_TICKS) {
					landing = true;
					motion.shove(spot);
				}
				return true;
			}
			if (motion.shown().equals(spot) || age >= OUT_TICKS + LAND_TICKS) {
				motion.backToRest();
				return false;
			}
			return true;
		}

		@Override
		protected boolean facesOpponent() {
			return true;
		}

		@Override
		protected boolean walks() {
			return false;
		}
	}

	/**
	 * A move to a spot where it then rests, still facing its opponent: backing off from close quarters to a launch
	 * distance, a step forward, back home before a Protect. Quick before a move; a calm walk, after a pause, when its
	 * opponent has fallen or nothing happens.
	 */
	public static final class BackOff extends Step {

		/** At most this long on the way, after the pause. */
		static final int LIMIT = 30;
		static final int WALK_LIMIT = 100;

		private final Vec3 spot;
		private final boolean walk;
		private final int pause;

		public BackOff(Vec3 spot) {
			this(spot, false, 0);
		}

		public BackOff(Vec3 spot, boolean walk, int pause) {
			this.spot = spot;
			this.walk = walk;
			this.pause = pause;
		}

		@Override
		protected void start(ActorMotion motion) {
			if (pause <= 0) {
				go(motion);
			}
		}

		private void go(ActorMotion motion) {
			if (walk) {
				motion.walkTo(spot);
			} else {
				motion.restAt(spot);
			}
		}

		@Override
		protected boolean tick(ActorMotion motion) {
			age++;
			if (age <= pause) {
				if (age == pause) {
					go(motion);
				} else {
					// Holding still: the watchdog must not count the pause as idle time away from its rest.
					motion.command(motion.shown());
				}
				return true;
			}
			return !motion.shown().equals(spot) && age < pause + (walk ? WALK_LIMIT : LIMIT);
		}

		@Override
		protected boolean facesOpponent() {
			return true;
		}
	}

	/**
	 * A flyer too high for its ground attacker's leap: it swoops down to meet it, and climbs back to its rest spot when
	 * the hit has come (its stagger cuts this step) or after a while without one.
	 */
	public static final class Swoop extends Step {

		static final int LIMIT = 40;

		private final Vec3 spot;

		public Swoop(Vec3 spot) {
			this.spot = spot;
		}

		@Override
		protected void start(ActorMotion motion) {
			motion.command(spot);
		}

		@Override
		protected boolean tick(ActorMotion motion) {
			age++;
			if (age >= LIMIT) {
				motion.backToRest();
				return false;
			}
			return true;
		}

		@Override
		protected boolean facesOpponent() {
			return true;
		}
	}

	/**
	 * The first turn of Fly or Dig: away out of sight (up out of the frame, down into the ground or the water), where it
	 * rests, hidden, until its second turn.
	 */
	public static final class Vanish extends Step {

		static final int LIMIT = 40;

		private final Vec3 spot;

		public Vanish(Vec3 spot) {
			this.spot = spot;
		}

		@Override
		protected void start(ActorMotion motion) {
			motion.restAt(spot);
		}

		@Override
		protected boolean tick(ActorMotion motion) {
			age++;
			return !motion.shown().equals(spot) && age < LIMIT;
		}
	}

	/** The top of a leap from {@code from} to {@code to}: halfway, {@code lift} above the higher end. */
	public static Vec3 arcPoint(Vec3 from, Vec3 to, double lift) {
		return new Vec3((from.x + to.x) / 2, Math.max(from.y, to.y) + lift, (from.z + to.z) / 2);
	}

	/** The contact spot of a dash: in front of the target, on the attacker's side, a little to one side. */
	public static Vec3 contactSpot(Vec3 user, Vec3 target, double userRadius, double targetRadius, double side) {
		Vec3 dir = flatDirection(user.subtract(target));
		Vec3 across = new Vec3(-dir.z, 0, dir.x);
		return target.add(dir.scale(userRadius + targetRadius + CONTACT_MARGIN)).add(across.scale(side));
	}

	/** The spot a hit pushes the target to: straight away from its attacker. */
	public static Vec3 staggerSpot(Vec3 target, Vec3 attacker) {
		return target.add(flatDirection(target.subtract(attacker)).scale(Stagger.DISTANCE));
	}

	/**
	 * Blown back toward its trainer (Roar, Dragon Tail): shoved there, and it stays there, recalled or not (going back
	 * at once looked like a teleport, 2026-12-07).
	 */
	public static final class Blown extends Step {

		static final int SHOVE_TICKS = 12;

		private final Vec3 spot;

		public Blown(Vec3 spot) {
			this.spot = spot;
		}

		@Override
		protected void start(ActorMotion motion) {
			motion.restAt(spot);
			motion.shove(spot);
		}

		@Override
		protected boolean tick(ActorMotion motion) {
			age++;
			return !motion.shown().equals(spot) && age < SHOVE_TICKS;
		}

		@Override
		protected boolean facesOpponent() {
			return true;
		}

		@Override
		protected boolean walks() {
			return false;
		}
	}

	/**
	 * A step toward its opponent: {@code distance} along the way, never closer than {@code keep} to it (a status move on
	 * it, a physical move from afar).
	 */
	public static Vec3 forwardSpot(Vec3 self, Vec3 opponent, double distance, double keep) {
		double gap = Math.hypot(opponent.x - self.x, opponent.z - self.z);
		double go = Math.max(0, Math.min(distance, gap - keep));
		Vec3 dir = flatDirection(opponent.subtract(self));
		return new Vec3(self.x + dir.x * go, self.y, self.z + dir.z * go);
	}

	/** Where a Pokémon blown toward its trainer lands: just outside the trainer's safe zone, on its own line. */
	public static Vec3 blownSpot(Vec3 self, Vec3 trainer, double safe) {
		Vec3 dir = flatDirection(self.subtract(trainer));
		return new Vec3(trainer.x + dir.x * safe, self.y, trainer.z + dir.z * safe);
	}

	/**
	 * Where a Pokémon backs off to: straight away from its opponent, at {@code distance} from it, at its own height.
	 * The choreographer then checks the spot against the field (its own half, no water, no trainer).
	 */
	public static Vec3 backOffSpot(Vec3 self, Vec3 opponent, double distance) {
		Vec3 dir = flatDirection(self.subtract(opponent));
		return new Vec3(opponent.x + dir.x * distance, self.y, opponent.z + dir.z * distance);
	}

	/** Space left between two bodies in contact. */
	public static final double CONTACT_MARGIN = 0.25;
	/** How far to one side a dash ends, so the two models don't meet nose to nose. */
	public static final double SIDE_OFFSET = 0.35;

	/** The side of a dash for that move: the same on every client (plan §4.4), and varied from move to move. */
	public static double sideFor(String move) {
		return move == null || (move.hashCode() & 1) == 0 ? SIDE_OFFSET : -SIDE_OFFSET;
	}

	private static Vec3 flatDirection(Vec3 v) {
		double length = Math.hypot(v.x, v.z);
		return length < 1.0E-6 ? new Vec3(1, 0, 0) : new Vec3(v.x / length, 0, v.z / length);
	}
}
