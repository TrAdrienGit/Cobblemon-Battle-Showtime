package com.mystaria.showtime.move.anime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.world.phys.Vec3;

class ActorMotionTest {

	private static final Vec3 HOME = new Vec3(0, 64, 0);

	private static int ticksToArrive(ActorMotion motion, int limit) {
		for (int i = 1; i <= limit; i++) {
			motion.tick();
			if (motion.shown().equals(motion.goal())) {
				return i;
			}
		}
		return -1;
	}

	@Test
	void aPokemonAtHomeStaysThere() {
		ActorMotion motion = new ActorMotion(HOME);
		for (int i = 0; i < 200; i++) {
			assertFalse(motion.tick());
		}
		assertEquals(HOME, motion.shown());
	}

	@Test
	void aCommandIsReachedFastAndExactly() {
		ActorMotion motion = new ActorMotion(HOME);
		motion.command(new Vec3(5, 64, 0));
		int ticks = ticksToArrive(motion, 40);
		assertTrue(ticks > 0 && ticks <= 20, "arrived in " + ticks);
		assertEquals(new Vec3(5, 64, 0), motion.shown());
	}

	@Test
	void aGlideSpeedsUpAndBrakesWithoutAJumpOrAnOvershoot() {
		ActorMotion motion = new ActorMotion(new Vec3(0, 64, 0));
		Vec3 goal = new Vec3(8, 64, 0);
		motion.command(goal);
		double previous = 0;
		double fastest = 0;
		int ticks = 0;
		while (!motion.shown().equals(goal) && ticks < 100) {
			motion.tick();
			double step = motion.lastStep();
			// Never more than one tick's acceleration faster or slower than the tick before.
			assertTrue(Math.abs(step - previous) <= ActorMotion.ACCEL + 1.0E-9 || motion.shown().equals(goal),
					"tick " + ticks + ": " + previous + " -> " + step);
			assertTrue(motion.shown().x <= goal.x + 1.0E-9, "overshoot at tick " + ticks);
			fastest = Math.max(fastest, step);
			previous = step;
			ticks++;
		}
		assertEquals(goal, motion.shown());
		assertTrue(fastest <= ActorMotion.SPEED_MAX + 1.0E-9);
		// About a second across the field: fast, as in the anime.
		assertTrue(ticks >= 12 && ticks <= 30, "took " + ticks + " ticks");
	}

	@Test
	void aGlideTurnsWithoutStoppingWhenItsGoalChanges() {
		ActorMotion motion = new ActorMotion(new Vec3(0, 64, 0));
		motion.command(new Vec3(8, 64, 0));
		for (int i = 0; i < 8; i++) {
			motion.tick();
		}
		double before = motion.lastStep();
		motion.command(new Vec3(4, 64, 6));
		motion.tick();
		assertTrue(motion.lastStep() > before - 2 * ActorMotion.ACCEL, "it went from " + before + " to " + motion.lastStep());
	}

	@Test
	void aPositionThatIsNotANumberSnapsHome() {
		ActorMotion motion = new ActorMotion(HOME);
		motion.force(new Vec3(Double.NaN, 64, 0));
		assertTrue(motion.tick());
		assertEquals(HOME, motion.shown());
	}

	@Test
	void aSpotAbsurdlyFarGlidesHome() {
		ActorMotion motion = new ActorMotion(HOME);
		motion.force(new Vec3(40, 64, 0));
		assertTrue(motion.tick());
		assertEquals(HOME, motion.goal());
		assertTrue(ticksToArrive(motion, 100) > 0);
		assertEquals(HOME, motion.shown());
	}

	@Test
	void aCommandTooFarIsRefused() {
		ActorMotion motion = new ActorMotion(HOME);
		motion.command(new Vec3(0, 64, 30));
		assertTrue(motion.tick());
		assertEquals(HOME, motion.goal());
	}

	@Test
	void leftAwayWithNoNewCommandItComesHome() {
		ActorMotion motion = new ActorMotion(HOME);
		motion.command(new Vec3(3, 64, 0));
		boolean called = false;
		for (int i = 0; i <= ActorMotion.IDLE_LIMIT + 1 && !called; i++) {
			called = motion.tick();
		}
		assertTrue(called);
		assertEquals(HOME, motion.goal());
	}

	@Test
	void aNewHomeIsFollowedWhenHeadingHome() {
		ActorMotion motion = new ActorMotion(HOME);
		Vec3 moved = new Vec3(1, 64, 1);
		motion.moveHome(moved);
		assertEquals(moved, motion.goal());
		assertTrue(ticksToArrive(motion, 40) > 0);
		assertEquals(moved, motion.shown());
	}

	@Test
	void theGlideGoesRoundATrainerInsteadOfThroughThem() {
		// Home 8 blocks ahead, a trainer right in between: the model never enters the zone on its way.
		ActorMotion motion = new ActorMotion(HOME);
		Vec3 trainer = new Vec3(4, 64, 0.1);
		double zone = 2.5;
		motion.avoid(java.util.List.of(trainer), zone);
		motion.moveHome(new Vec3(8, 64, 0));
		double closest = Double.MAX_VALUE;
		for (int i = 0; i < 200 && !motion.shown().equals(motion.goal()); i++) {
			motion.tick();
			closest = Math.min(closest, Math.hypot(motion.shown().x - trainer.x, motion.shown().z - trainer.z));
		}
		assertEquals(new Vec3(8, 64, 0), motion.shown());
		assertTrue(closest >= zone - 0.05, "came within " + closest);
	}

	@Test
	void inDoublesTheGlideGoesRoundAnotherPokemonByItsOwnSize() {
		// A trainer's zone off to the side and a big Pokémon in the way: the model keeps out of the body, whose zone is
		// bigger than the trainer's.
		ActorMotion motion = new ActorMotion(HOME);
		Vec3 trainer = new Vec3(4, 64, 9);
		Vec3 body = new Vec3(4, 64, 0.1);
		double bodyZone = 3.2;
		motion.avoid(java.util.List.of(trainer, body), new double[] {2.5, bodyZone});
		motion.moveHome(new Vec3(8, 64, 0));
		double closest = Double.MAX_VALUE;
		for (int i = 0; i < 200 && !motion.shown().equals(motion.goal()); i++) {
			motion.tick();
			closest = Math.min(closest, Math.hypot(motion.shown().x - body.x, motion.shown().z - body.z));
		}
		assertEquals(new Vec3(8, 64, 0), motion.shown());
		// The glide's inertia cuts the corner a little round a big zone: never by more than a fifth of a block, and well
		// clear of the trainer-sized zone (2.5) it would have used before.
		assertTrue(closest >= bodyZone - 0.2, "came within " + closest);
	}

	@Test
	void eachZoneNeedsItsRadius() {
		ActorMotion motion = new ActorMotion(HOME);
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
				() -> motion.avoid(java.util.List.of(new Vec3(1, 64, 0)), new double[0]));
	}

	@Test
	void aClearWayIsStraight() {
		ActorMotion motion = new ActorMotion(HOME);
		motion.avoid(java.util.List.of(new Vec3(2, 64, 6)), 2.5);
		Vec3 goal = new Vec3(4, 64, 0);
		assertEquals(goal, motion.detour(HOME, goal));
	}

	@Test
	void aModelCaughtInsideAZoneStepsOut() {
		ActorMotion motion = new ActorMotion(HOME);
		Vec3 trainer = new Vec3(0.5, 64, 0);
		motion.avoid(java.util.List.of(trainer), 2.5);
		motion.moveHome(new Vec3(5, 64, 0));
		for (int i = 0; i < 200 && !motion.shown().equals(motion.goal()); i++) {
			motion.tick();
		}
		assertEquals(new Vec3(5, 64, 0), motion.shown());
	}

	@Test
	void aNewHomeDoesNotCutACommand() {
		ActorMotion motion = new ActorMotion(HOME);
		Vec3 target = new Vec3(4, 64, 0);
		motion.command(target);
		motion.moveHome(new Vec3(1, 64, 1));
		assertEquals(target, motion.goal());
	}

	@Test
	void leftAwayFromWhereItRestsItGoesBackThereNotHome() {
		ActorMotion motion = new ActorMotion(HOME);
		Vec3 rest = new Vec3(5, 64, 0);
		motion.restAt(rest);
		motion.command(new Vec3(5, 64, 3));
		boolean called = false;
		for (int i = 0; i <= ActorMotion.IDLE_LIMIT + 1 && !called; i++) {
			called = motion.tick();
		}
		assertTrue(called);
		assertEquals(rest, motion.goal());
	}

	@Test
	void aFaultSendsItHomeAndForgetsWhereItRested() {
		ActorMotion motion = new ActorMotion(HOME);
		motion.restAt(new Vec3(5, 64, 0));
		motion.force(new Vec3(60, 64, 0));
		assertTrue(motion.tick());
		assertEquals(HOME, motion.goal());
		assertEquals(HOME, motion.rest());
	}

	@Test
	void aShoveIsFasterThanAGlide() {
		ActorMotion glide = new ActorMotion(HOME);
		ActorMotion shove = new ActorMotion(HOME);
		Vec3 spot = new Vec3(1.5, 64, 0);
		glide.command(spot);
		shove.shove(spot);
		glide.tick();
		shove.tick();
		assertTrue(shove.shown().x > glide.shown().x);
	}

	@Test
	void aNewHomeIsNotFollowedWhileRestingElsewhere() {
		ActorMotion motion = new ActorMotion(HOME);
		Vec3 rest = new Vec3(5, 64, 0);
		motion.restAt(rest);
		motion.moveHome(new Vec3(1, 64, 1));
		assertEquals(rest, motion.rest());
		assertEquals(rest, motion.goal());
	}

	@Test
	void aModelInsideAZoneHeadingAwayGoesStraight() {
		ActorMotion motion = new ActorMotion(HOME);
		motion.avoid(java.util.List.of(new Vec3(-1, 64, 0)), 2.5);
		Vec3 goal = new Vec3(6, 64, 0);
		assertEquals(goal, motion.detour(HOME, goal));
	}
}
