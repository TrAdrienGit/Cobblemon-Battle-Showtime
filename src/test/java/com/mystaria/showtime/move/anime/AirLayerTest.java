package com.mystaria.showtime.move.anime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.world.phys.Vec3;

/** The air layer and the moves that change it, and the steps between the ground and the air (plan §7, step 4). */
class AirLayerTest {

	@Test
	void aFlyerIsInTheAirAndAWalkerOnTheGround() {
		assertTrue(new AirLayer(true).inAir());
		assertFalse(new AirLayer(false).inAir());
	}

	@Test
	void roostLandsItUntilItsNextMove() {
		AirLayer layer = new AirLayer(true);
		layer.ownMove("roost");
		assertFalse(layer.inAir());
		layer.ownMove("airslash");
		assertTrue(layer.inAir());
	}

	@Test
	void smackDownAndIngrainGroundItForGood() {
		AirLayer hit = new AirLayer(true);
		hit.hitBy("tackle");
		assertTrue(hit.inAir());
		hit.hitBy("smackdown");
		for (int i = 0; i < 20; i++) {
			hit.ownMove("airslash");
			hit.anyMove();
		}
		assertFalse(hit.inAir());
		AirLayer arrows = new AirLayer(true);
		arrows.hitBy("thousandarrows");
		assertFalse(arrows.inAir());
		AirLayer rooted = new AirLayer(true);
		rooted.ownMove("ingrain");
		rooted.ownMove("airslash");
		assertFalse(rooted.inAir());
	}

	@Test
	void gravityGroundsEveryoneForAWhile() {
		AirLayer layer = new AirLayer(true);
		layer.gravity();
		for (int i = 0; i < AirLayer.GRAVITY_MOVES - 1; i++) {
			layer.anyMove();
			assertFalse(layer.inAir());
		}
		layer.anyMove();
		assertTrue(layer.inAir());
	}

	@Test
	void magnetRiseAndTelekinesisLiftForAFewOfItsMoves() {
		AirLayer layer = new AirLayer(false);
		layer.ownMove("magnetrise");
		for (int i = 0; i < AirLayer.MAGNET_RISE_MOVES; i++) {
			assertTrue(layer.inAir(), "move " + i);
			layer.ownMove("tackle");
		}
		assertFalse(layer.inAir());
		AirLayer target = new AirLayer(false);
		target.targetedBy("telekinesis");
		assertTrue(target.inAir());
		for (int i = 0; i < AirLayer.TELEKINESIS_MOVES; i++) {
			target.ownMove("tackle");
		}
		assertFalse(target.inAir());
		// Under Gravity nothing rises.
		AirLayer heavy = new AirLayer(false);
		heavy.gravity();
		heavy.ownMove("magnetrise");
		assertFalse(heavy.inAir());
	}

	@Test
	void biggerFlyersFlyHigherAndTheBobStaysSmall() {
		assertTrue(AirLayer.height(0.6) < AirLayer.height(1.7));
		assertTrue(AirLayer.height(1.7) < AirLayer.height(6));
		for (int t = 0; t < 200; t++) {
			assertTrue(Math.abs(AirLayer.bob(t, 12345)) <= AirLayer.BOB + 1.0E-9);
		}
		assertEquals(AirLayer.bob(7, 3), AirLayer.bob(7 + AirLayer.BOB_TICKS, 3), 1.0E-9);
	}

	@Test
	void eachMoveOutOfReachGoesItsWay() {
		assertEquals("up", AirLayer.semiWay("fly"));
		assertEquals("up", AirLayer.semiWay("bounce"));
		assertEquals("down", AirLayer.semiWay("dig"));
		assertEquals("down", AirLayer.semiWay("dive"));
		assertEquals("fade", AirLayer.semiWay("phantomforce"));
		assertEquals("fade", AirLayer.semiWay("shadowforce"));
		assertNull(AirLayer.semiWay("tackle"));
		assertNull(AirLayer.semiWay(null));
	}

	@Test
	void aLeapGoesOverItsArcThenToTheFlyer() {
		Vec3 home = new Vec3(0, 64, 0);
		Vec3 contact = new Vec3(4, 66.5, 0);
		Vec3 top = Step.arcPoint(home, contact, 1);
		assertEquals(67.5, top.y, 1.0E-9);
		assertEquals(2, top.x, 1.0E-9);
		ActorMotion motion = new ActorMotion(home);
		Step.Dash leap = new Step.Dash(contact, false, false, false, false, top, true);
		leap.start(motion);
		double highest = home.y;
		int ticks = 0;
		while (!motion.shown().equals(contact) && ticks < 60) {
			leap.tick(motion);
			motion.tick();
			highest = Math.max(highest, motion.shown().y);
			ticks++;
		}
		assertEquals(contact, motion.shown());
		// It went over the contact's height on the way: an arc, not a straight line.
		assertTrue(highest > contact.y + 0.3, "highest " + highest);
		assertTrue(leap.across());
	}

	@Test
	void aSwoopComesDownThenClimbsBack() {
		Vec3 rest = new Vec3(0, 68, 0);
		ActorMotion motion = new ActorMotion(rest);
		Step.Swoop swoop = new Step.Swoop(new Vec3(0, 66, 0));
		swoop.start(motion);
		double lowest = rest.y;
		boolean going = true;
		int ticks = 0;
		while (going && ticks < 200) {
			going = swoop.tick(motion);
			motion.tick();
			lowest = Math.min(lowest, motion.shown().y);
			ticks++;
		}
		assertEquals(66, lowest, 1.0E-6);
		for (int i = 0; i < 60; i++) {
			motion.tick();
		}
		assertEquals(rest, motion.shown());
	}

	@Test
	void aVanishedPokemonRestsOutOfSightThenReappearsAtOnce() {
		Vec3 home = new Vec3(0, 64, 0);
		ActorMotion motion = new ActorMotion(home);
		Vec3 up = home.add(0, 14, 0);
		Step.Vanish vanish = new Step.Vanish(up);
		vanish.start(motion);
		boolean going = true;
		int ticks = 0;
		while (going && ticks < 100) {
			going = vanish.tick(motion);
			motion.tick();
			ticks++;
		}
		assertEquals(up, motion.shown());
		// The watchdog leaves it there: it rests there until its second turn.
		for (int i = 0; i < ActorMotion.IDLE_LIMIT * 2; i++) {
			motion.tick();
		}
		assertEquals(up, motion.shown());
		Vec3 above = new Vec3(5, 71, 0);
		motion.jumpTo(above);
		assertEquals(above, motion.shown());
		motion.moveRest(home);
		assertEquals(home, motion.rest());
		assertEquals(above, motion.goal());
	}
}
