package com.mystaria.showtime.move.anime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.world.phys.Vec3;

class MovementRegistryTest {

	private static void assertVec(Vec3 expected, Vec3 actual) {
		assertEquals(expected.x, actual.x, 1.0E-9);
		assertEquals(expected.y, actual.y, 1.0E-9);
		assertEquals(expected.z, actual.z, 1.0E-9);
	}

	@Test
	void anActorThatNeverMovedIsShownWhereItIs() {
		BattleMovement<String> battle = new BattleMovement<>();
		assertSame(Vec3.ZERO, battle.offset("p1a", 0.5f));
		assertFalse(battle.moves("p1a"));
		assertFalse(battle.anyMoving());
	}

	@Test
	void theOffsetGlidesFromLastTickToThisOne() {
		BattleMovement<String> battle = new BattleMovement<>();
		battle.set("p1a", new Vec3(2, 0, 0));
		battle.tick();
		battle.set("p1a", new Vec3(4, 1, 0));
		assertVec(new Vec3(2, 0, 0), battle.offset("p1a", 0f));
		assertVec(new Vec3(3, 0.5, 0), battle.offset("p1a", 0.5f));
		assertVec(new Vec3(4, 1, 0), battle.offset("p1a", 1f));
	}

	@Test
	void comingHomeGlidesBackToZeroThenStops() {
		BattleMovement<String> battle = new BattleMovement<>();
		battle.set("p1a", new Vec3(2, 0, 0));
		battle.tick();
		battle.set("p1a", Vec3.ZERO);
		assertTrue(battle.moves("p1a"));
		assertVec(new Vec3(1, 0, 0), battle.offset("p1a", 0.5f));
		battle.tick();
		assertFalse(battle.moves("p1a"));
		assertFalse(battle.anyMoving());
	}

	@Test
	void forgettingAnActorShowsItWhereItIsAtOnce() {
		BattleMovement<String> battle = new BattleMovement<>();
		battle.set("p1a", new Vec3(2, 0, 0));
		battle.tick();
		battle.forget("p1a");
		assertSame(Vec3.ZERO, battle.offset("p1a", 0.5f));
	}

	@Test
	void eachBattleKeepsItsOwnState() {
		MovementRegistry<Object, String> registry = new MovementRegistry<>();
		Object mine = new Object();
		Object distant = new Object();
		registry.begin(mine).set("mon-a", new Vec3(1, 0, 0));
		registry.begin(distant).set("mon-b", new Vec3(0, 0, 3));
		assertEquals(2, registry.size());
		assertVec(new Vec3(1, 0, 0), registry.offset("mon-a", 1f));
		assertVec(new Vec3(0, 0, 3), registry.offset("mon-b", 1f));

		registry.end(mine);
		assertNull(registry.of(mine));
		assertSame(Vec3.ZERO, registry.offset("mon-a", 1f));
		assertVec(new Vec3(0, 0, 3), registry.offset("mon-b", 1f));
	}

	@Test
	void beginningTwiceKeepsTheSameState() {
		MovementRegistry<Object, String> registry = new MovementRegistry<>();
		Object battle = new Object();
		BattleMovement<String> first = registry.begin(battle);
		first.set("mon", new Vec3(1, 0, 0));
		assertSame(first, registry.begin(battle));
		assertTrue(registry.anyMoving());
	}

	@Test
	void battlesAreKeptByIdentityNotEquality() {
		MovementRegistry<String, String> registry = new MovementRegistry<>();
		String one = new String("stage");
		String other = new String("stage");
		registry.begin(one);
		registry.begin(other);
		assertEquals(2, registry.size());
	}

	@Test
	void tickAndResetReachEveryBattle() {
		MovementRegistry<Object, String> registry = new MovementRegistry<>();
		Object battle = new Object();
		registry.begin(battle).set("mon", new Vec3(2, 0, 0));
		registry.tick();
		registry.of(battle).set("mon", new Vec3(4, 0, 0));
		assertVec(new Vec3(3, 0, 0), registry.offset("mon", 0.5f));

		registry.reset();
		assertEquals(0, registry.size());
		assertFalse(registry.anyMoving());
		assertSame(Vec3.ZERO, registry.offset("mon", 0.5f));
	}
}
