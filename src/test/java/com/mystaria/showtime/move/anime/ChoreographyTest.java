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
		assertEquals(HOME, motion.goal());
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
	void withNoHitTheDashStillComesHome() {
		ActorMotion motion = new ActorMotion(HOME);
		Step.Dash dash = new Step.Dash(Step.contactSpot(HOME, TARGET, 0.5, 0.5, 0));
		int ended = run(dash, motion, 100, null);
		assertTrue(ended > Step.Dash.CONTACT_WAIT && ended <= Step.Dash.APPROACH_LIMIT + Step.Dash.CONTACT_WAIT + 2,
				"ended at " + ended);
		assertEquals(HOME, motion.goal());
	}

	@Test
	void theWholeDashFitsBeforeTheWatchdog() {
		// Its longest course (approach limit, then the wait at contact) ends before the watchdog would call it home.
		assertTrue(Step.Dash.APPROACH_LIMIT + Step.Dash.CONTACT_WAIT < ActorMotion.IDLE_LIMIT);
	}

	@Test
	void aStaggerPushesAwayFromTheAttackerThenGoesHome() {
		Vec3 spot = Step.staggerSpot(TARGET, HOME);
		assertEquals(TARGET.x + Step.Stagger.DISTANCE, spot.x, 1.0E-9);
		ActorMotion motion = new ActorMotion(TARGET);
		int ended = run(new Step.Stagger(spot), motion, 40, null);
		assertTrue(ended > 0 && ended <= Step.Stagger.OUT_TICKS, "ended at " + ended);
		assertEquals(TARGET, motion.goal());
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
}
