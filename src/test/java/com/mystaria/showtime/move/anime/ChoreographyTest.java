package com.mystaria.showtime.move.anime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.world.phys.Vec3;

/** The physical dash, the stagger and the facing (step 2), without Minecraft. */
class ChoreographyTest {

	private static final Vec3 HOME = new Vec3(0, 64, 0);
	private static final Vec3 TARGET = new Vec3(8, 64, 0);

	/** Ticks the step and its motion as the choreographer does; returns the tick the step ended on, or -1. */
	private static int run(Step step, ActorMotion motion, int limit, Runnable atTick5) {
		step.start(motion);
		for (int i = 1; i <= limit; i++) {
			if (i == 5 && atTick5 != null) {
				atTick5.run();
			}
			boolean going = step.tick(motion);
			motion.tick();
			if (!going) {
				return i;
			}
		}
		return -1;
	}

	@Test
	void theContactSpotIsInFrontOfTheTargetOnTheAttackersSide() {
		Vec3 contact = Step.contactSpot(HOME, TARGET, 0.5, 0.75, 0);
		assertEquals(8 - (0.5 + 0.75 + Step.CONTACT_MARGIN), contact.x, 1.0E-9);
		assertEquals(0, contact.z, 1.0E-9);
		Vec3 aside = Step.contactSpot(HOME, TARGET, 0.5, 0.75, Step.SIDE_OFFSET);
		assertEquals(Step.SIDE_OFFSET, Math.abs(aside.z), 1.0E-9);
	}

	@Test
	void theSideOfADashIsTheSameEveryTimeForAMove() {
		assertEquals(Step.sideFor("tackle"), Step.sideFor("tackle"));
		assertEquals(Step.SIDE_OFFSET, Math.abs(Step.sideFor("closecombat")), 1.0E-9);
	}

	@Test
	void aDashReachesContactHoldsOnTheHitAndGoesHome() {
		ActorMotion motion = new ActorMotion(HOME);
		Vec3 contact = Step.contactSpot(HOME, TARGET, 0.5, 0.5, 0);
		Step.Dash dash = new Step.Dash(contact);
		boolean[] reached = {false};
		dash.start(motion);
		int ended = -1;
		for (int i = 1; i <= 80 && ended < 0; i++) {
			if (motion.shown().equals(contact) && !reached[0]) {
				reached[0] = true;
				dash.hit();
			}
			boolean going = dash.tick(motion);
			motion.tick();
			if (!going) {
				ended = i;
			}
		}
		assertTrue(reached[0], "reached contact");
		assertTrue(ended > 0 && ended < 40, "ended at " + ended);
		// It stays in contact, and rests there.
		assertEquals(contact, motion.goal());
		assertEquals(contact, motion.rest());
		assertTrue(dash.engaged());
	}

	@Test
	void aHitDuringTheApproachIsHeldOnArrival() {
		ActorMotion motion = new ActorMotion(HOME);
		Step.Dash dash = new Step.Dash(Step.contactSpot(HOME, TARGET, 0.5, 0.5, 0));
		int ended = run(dash, motion, 80, dash::hit);
		assertTrue(dash.struck());
		assertTrue(ended > 0 && ended < 40, "ended at " + ended);
	}

	@Test
	void withNoHitTheDashStillEndsInContact() {
		ActorMotion motion = new ActorMotion(HOME);
		Vec3 contact = Step.contactSpot(HOME, TARGET, 0.5, 0.5, 0);
		Step.Dash dash = new Step.Dash(contact);
		int ended = run(dash, motion, 100, null);
		assertTrue(ended > Step.Dash.CONTACT_WAIT && ended <= Step.Dash.APPROACH_LIMIT + Step.Dash.CONTACT_WAIT + 2,
				"ended at " + ended);
		assertEquals(contact, motion.rest());
	}

	@Test
	void aDashThatNeverArrivesGoesBackToWhereItRested() {
		ActorMotion motion = new ActorMotion(HOME);
		// Too far for the approach budget (but not a fault): it gives up and goes back.
		Step.Dash dash = new Step.Dash(new Vec3(0, 64, 23));
		int ended = run(dash, motion, 100, null);
		assertTrue(ended > Step.Dash.APPROACH_LIMIT, "ended at " + ended);
		assertFalse(dash.engaged());
		assertEquals(HOME, motion.goal());
	}

	@Test
	void anEngagedPokemonLeftAloneStaysInContact() {
		ActorMotion motion = new ActorMotion(HOME);
		Vec3 contact = Step.contactSpot(HOME, TARGET, 0.5, 0.5, 0);
		run(new Step.Dash(contact), motion, 80, null);
		for (int i = 0; i < ActorMotion.IDLE_LIMIT * 3; i++) {
			motion.tick();
		}
		assertEquals(contact, motion.shown());
	}

	@Test
	void backingOffGoesToALaunchDistanceAndRestsThere() {
		Vec3 spot = Step.backOffSpot(new Vec3(6, 64, 1), TARGET, 7);
		assertEquals(7, Math.hypot(spot.x - TARGET.x, spot.z - TARGET.z), 1.0E-9);
		assertTrue(spot.x < 6, "away from the opponent: " + spot);
		ActorMotion motion = new ActorMotion(HOME);
		motion.force(new Vec3(6, 64, 1));
		int ended = run(new Step.BackOff(spot), motion, 60, null);
		assertTrue(ended > 0 && ended <= Step.BackOff.LIMIT, "ended at " + ended);
		assertEquals(spot, motion.rest());
		assertTrue(new Step.BackOff(spot).facesOpponent());
	}

	@Test
	void theWholeDashFitsBeforeTheWatchdog() {
		// Its longest course (approach limit, then the wait at contact) ends before the watchdog would call it home.
		assertTrue(Step.Dash.APPROACH_LIMIT + Step.Dash.CONTACT_WAIT < ActorMotion.IDLE_LIMIT);
	}

	@Test
	void aStaggerKnocksBackFastHoldsStillThenDragsItselfBackSlowly() {
		Vec3 spot = Step.staggerSpot(TARGET, HOME);
		assertEquals(TARGET.x + Step.Stagger.DISTANCE, spot.x, 1.0E-9);
		ActorMotion motion = new ActorMotion(TARGET);
		Step.Stagger stagger = new Step.Stagger(spot);
		stagger.start(motion);
		double highest = motion.shown().y;
		double farthest = 0;
		double fastestOut = 0;
		double fastestBack = 0;
		int landed = -1;
		int leftSpot = -1;
		int ended = -1;
		for (int i = 1; i <= 80 && ended < 0; i++) {
			boolean going = stagger.tick(motion);
			motion.tick();
			Vec3 step = motion.lastMove();
			highest = Math.max(highest, motion.shown().y);
			farthest = Math.max(farthest, motion.shown().x - TARGET.x);
			if (step.x > 0) {
				fastestOut = Math.max(fastestOut, step.length());
			} else if (step.x < 0) {
				fastestBack = Math.max(fastestBack, step.length());
				if (leftSpot < 0) {
					leftSpot = i;
				}
			}
			if (landed < 0 && motion.shown().equals(spot)) {
				landed = i;
			}
			if (!going) {
				ended = i;
			}
		}
		assertTrue(farthest > 1.2, "knocked " + farthest);
		assertTrue(highest > TARGET.y + 0.15, "jolt " + highest);
		// Still a while once landed, then back much slower than it was thrown.
		assertTrue(landed > 0 && leftSpot - landed >= Step.Stagger.STILL_TICKS - 1, "landed " + landed + ", left " + leftSpot);
		assertTrue(fastestBack <= ActorMotion.WALK_MAX + 1.0E-9, "back at " + fastestBack);
		assertTrue(fastestOut > 3 * fastestBack, "out at " + fastestOut + ", back at " + fastestBack);
		assertTrue(ended > 0, "never ended");
		assertTrue(ended < ActorMotion.IDLE_LIMIT, "ended at " + ended);
		assertEquals(TARGET, motion.shown());
		assertEquals(TARGET, motion.goal());
		assertFalse(stagger.walks());
		assertTrue(stagger.facesOpponent());
	}

	@Test
	void aMovingModelIsSaidToMoveAndASettledOneIsNot() {
		ActorMotion motion = new ActorMotion(HOME);
		motion.command(TARGET);
		motion.tick();
		assertTrue(motion.moving());
		for (int i = 0; i < 30; i++) {
			motion.tick();
		}
		assertFalse(motion.moving());
	}

	@Test
	void itFacesItsOpponentOrItsWayHome() {
		Vec3 opponent = new Vec3(0, 64, 10);
		// Standing: toward the opponent (south is yaw 0 in Minecraft).
		assertEquals(0f, Facing.wanted(HOME, Vec3.ZERO, opponent, false, 99f), 1.0E-4);
		// Walking toward it: still toward it.
		assertEquals(0f, Facing.wanted(HOME, new Vec3(0, 0, 0.5), opponent, true, 99f), 1.0E-4);
		// Walking away (home after a hit): toward its way, north.
		assertEquals(180f, Math.abs(Facing.wanted(HOME, new Vec3(0, 0, -0.5), opponent, true, 99f)), 1.0E-4);
	}

	@Test
	void turningIsCappedAndTakesTheShortWay() {
		assertEquals(45f, Facing.turn(0f, 170f, Facing.TURN_SPEED), 1.0E-4);
		assertEquals(-45f, Facing.turn(0f, 190f, Facing.TURN_SPEED), 1.0E-4);
		assertEquals(10f, Facing.turn(0f, 10f, Facing.TURN_SPEED), 1.0E-4);
		assertEquals(175f, Facing.lerp(170f, -180f, 0.5f), 1.0E-4);
	}

	@Test
	void aWalkAwayWaitsThenWalksSlowerThanAGlide() {
		Vec3 spot = new Vec3(6, 64, 0);
		ActorMotion walker = new ActorMotion(HOME);
		Step.BackOff walk = new Step.BackOff(spot, true, 10);
		int walked = run(walk, walker, 200, null);
		ActorMotion glider = new ActorMotion(HOME);
		int glided = run(new Step.BackOff(spot), glider, 200, null);
		assertTrue(walked > glided + 20, "walked in " + walked + ", glided in " + glided);
		assertEquals(spot, walker.rest());
		// Nothing moved during the pause.
		ActorMotion paused = new ActorMotion(HOME);
		Step.BackOff late = new Step.BackOff(spot, true, 10);
		late.start(paused);
		for (int i = 0; i < 9; i++) {
			late.tick(paused);
			paused.tick();
		}
		assertEquals(HOME, paused.shown());
	}

	@Test
	void aDodgeWaitsForTheAttackJumpsAsideThenComesBack() {
		Vec3 spot = Step.dodgeSpot(TARGET, HOME, 1);
		assertEquals(Step.Dodge.DISTANCE, spot.distanceTo(TARGET), 1.0E-9);
		assertEquals(TARGET.x, spot.x, 1.0E-9);
		assertEquals(TARGET.x, Step.dodgeSpot(TARGET, HOME, -1).x, 1.0E-9);
		ActorMotion motion = new ActorMotion(TARGET);
		Step.Dodge dodge = new Step.Dodge(spot, 10);
		dodge.start(motion);
		int ended = -1;
		double farthest = 0;
		double highest = TARGET.y;
		for (int i = 1; i <= 100 && ended < 0; i++) {
			boolean going = dodge.tick(motion);
			assertFalse(motion.tick(), "watchdog at " + i);
			if (i < 10) {
				assertEquals(TARGET, motion.shown(), "still before the attack, tick " + i);
			}
			farthest = Math.max(farthest, motion.shown().distanceTo(new Vec3(TARGET.x, motion.shown().y, TARGET.z)));
			highest = Math.max(highest, motion.shown().y);
			if (!going) {
				ended = i;
			}
		}
		assertTrue(ended > 0, "never ended");
		assertTrue(farthest > 1.0, "aside " + farthest);
		assertTrue(highest > TARGET.y + 0.1, "hop " + highest);
		assertEquals(TARGET, motion.shown());
		assertTrue(dodge.facesOpponent());
	}

	@Test
	void aDropFallsStraightDownThenRunsBackAlongTheGround() {
		Vec3 top = new Vec3(5, 67, 1);
		Vec3 floor = new Vec3(5, 64, 1);
		Vec3 spot = new Vec3(1, 64, 0);
		ActorMotion motion = new ActorMotion(top);
		Step.Drop drop = new Step.Drop(floor, spot);
		drop.start(motion);
		int ended = -1;
		boolean landed = false;
		for (int i = 1; i <= 80 && ended < 0; i++) {
			boolean going = drop.tick(motion);
			motion.tick();
			if (!landed) {
				assertEquals(top.x, motion.shown().x, 1.0E-9, "straight down, tick " + i);
				assertEquals(top.z, motion.shown().z, 1.0E-9, "straight down, tick " + i);
				landed = motion.shown().equals(floor);
				assertFalse(drop.walks(), "not running in the air");
			} else {
				assertTrue(motion.shown().y <= floor.y + 1.0E-9, "along the ground, tick " + i);
			}
			if (!going) {
				ended = i;
			}
		}
		assertTrue(landed, "never landed");
		assertTrue(ended > 0 && ended < ActorMotion.IDLE_LIMIT, "ended at " + ended);
		assertEquals(spot, motion.shown());
		assertEquals(spot, motion.rest());
	}

	@Test
	void aMissedMoveIsDodgedAtOnceUnlessADashIsStillOnItsWay() {
		// "Missed" comes as the hit would land: a ranged move's target jumps aside at once.
		assertEquals(0, Choreographer.dodgeWait(false, 10));
		// A dash already in contact: at once too; one 6 blocks off: when it arrives.
		assertEquals(0, Choreographer.dodgeWait(true, 1.2));
		assertEquals(Math.round(4.5 / ActorMotion.SPEED_MAX), Choreographer.dodgeWait(true, 6));
	}
}
