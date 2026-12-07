package com.mystaria.showtime.move.anime;

import net.minecraft.world.phys.Vec3;

/**
 * One choreography an actor is playing (anime-movement-plan.md §8): it commands the actor's {@link ActorMotion} tick by
 * tick and ends by sending it home. A new one cuts the one playing (the server never waits: plan §4.3). Pure logic.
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

	/** The physical dash: to contact with the target, the hit, a short hold, back home. */
	public static final class Dash extends Step {

		/** At most this long to reach the target (a far or blocked way): then back home. */
		static final int APPROACH_LIMIT = 30;
		/** At contact, how long the hit is waited for before going home without it (a move with no impact cue). */
		static final int CONTACT_WAIT = 25;
		/** After the hit, held in contact this long. */
		static final int HIT_HOLD = 6;

		private enum Phase { APPROACH, CONTACT, HOLD, DONE }

		private final Vec3 contact;
		private Phase phase = Phase.APPROACH;
		private int phaseAge;
		private boolean struck;

		public Dash(Vec3 contact) {
			this.contact = contact;
		}

		@Override
		protected void start(ActorMotion motion) {
			motion.command(contact);
		}

		@Override
		protected void hit() {
			struck = true;
		}

		@Override
		protected boolean tick(ActorMotion motion) {
			age++;
			phaseAge++;
			switch (phase) {
				case APPROACH -> {
					if (motion.shown().equals(contact)) {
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
				motion.command(motion.home());
				return false;
			}
			return true;
		}

		private void to(Phase next) {
			phase = next;
			phaseAge = 0;
		}

		boolean struck() {
			return struck;
		}
	}

	/** The target of a hit: knocked back a little, then home. */
	public static final class Stagger extends Step {

		/** How far a hit pushes the target back. */
		public static final double DISTANCE = 0.7;
		/** Pushed for at most this long before heading home. */
		static final int OUT_TICKS = 8;

		private final Vec3 spot;

		public Stagger(Vec3 spot) {
			this.spot = spot;
		}

		@Override
		protected void start(ActorMotion motion) {
			motion.command(spot);
		}

		@Override
		protected boolean tick(ActorMotion motion) {
			age++;
			if (motion.shown().equals(spot) || age >= OUT_TICKS) {
				motion.command(motion.home());
				return false;
			}
			return true;
		}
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
