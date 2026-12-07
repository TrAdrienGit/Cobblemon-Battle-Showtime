package com.mystaria.showtime.move.anime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.mystaria.showtime.battle.BattleField;

import net.minecraft.world.phys.Vec3;

/** The field's frame, its cells and the home spots, on a made-up ground. */
class FieldTest {

	/** Flat ground at y 64, with holes, water and raised blocks where asked. */
	private static final class FakeGround implements Ground {
		final Set<Long> holes = new HashSet<>();
		final Set<Long> water = new HashSet<>();
		final Set<Long> walls = new HashSet<>();

		static long key(int x, int z) {
			return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
		}

		@Override
		public double floor(int x, int z, double nearY) {
			if (holes.contains(key(x, z))) {
				return Double.NaN;
			}
			return walls.contains(key(x, z)) ? 67 : 64;
		}

		@Override
		public boolean water(int x, int z, double floorY) {
			return water.contains(key(x, z));
		}
	}

	/** Local Pokémon at x 0, opponent at x 10, both on the ground; trainers 4 blocks behind each. */
	private static final Vec3 LOCAL = new Vec3(0.5, 64, 0.5);
	private static final Vec3 OPPONENT = new Vec3(10.5, 64, 0.5);
	private static final List<Vec3> TRAINERS = List.of(new Vec3(-3.5, 64, 0.5), new Vec3(14.5, 64, 0.5));

	private static FieldGrid grid(FakeGround ground) {
		BattleField field = BattleField.between(LOCAL, OPPONENT, null, null);
		return FieldGrid.build(field, field.gap() / 2 + 4, 5, 64, ground);
	}

	@Test
	void theFieldFrameGoesFromTheLocalSideToTheOpponent() {
		BattleField field = BattleField.between(LOCAL, OPPONENT, null, null);
		assertNotNull(field);
		assertEquals(10, field.gap(), 1.0E-9);
		assertEquals(-5, field.toLocal(LOCAL).x, 1.0E-9);
		assertEquals(5, field.toLocal(OPPONENT).x, 1.0E-9);
		Vec3 round = field.toWorld(field.toLocal(new Vec3(3, 65, -2)));
		assertEquals(3, round.x, 1.0E-9);
		assertEquals(65, round.y, 1.0E-9);
		assertEquals(-2, round.z, 1.0E-9);
	}

	@Test
	void twoPokemonOnTheSameSpotHaveNoField() {
		assertNull(BattleField.between(LOCAL, LOCAL.add(0, 1, 0), null, null));
	}

	@Test
	void theGridCoversTheFieldOnly() {
		FieldGrid grid = grid(new FakeGround());
		assertTrue(grid.size() > 100);
		assertNotNull(grid.cellAt(LOCAL));
		assertNull(grid.cellAt(new Vec3(40, 64, 40)));
		assertEquals(64, grid.cellAt(OPPONENT).floor(), 1.0E-9);
	}

	@Test
	void aGoodSentOutSpotIsKept() {
		FieldGrid grid = grid(new FakeGround());
		assertSame(LOCAL, HomeSpot.settle(LOCAL, true, 0.5, grid, TRAINERS));
		assertSame(OPPONENT, HomeSpot.settle(OPPONENT, false, 0.5, grid, TRAINERS));
	}

	@Test
	void aSpotOnWaterMovesToTheNearestDryCellSkippingHoles() {
		FakeGround ground = new FakeGround();
		ground.water.add(FakeGround.key(0, 0));
		ground.holes.add(FakeGround.key(-1, 0));
		ground.holes.add(FakeGround.key(0, -1));
		FieldGrid grid = grid(ground);
		// Four neighbours one block away; two are holes, the tie goes to the smaller x: (0, 1).
		assertEquals(new Vec3(0.5, 64, 1.5), HomeSpot.settle(LOCAL, true, 0.5, grid, TRAINERS));
	}

	/** An arena: flat floor at 64 between x -3 and 13 and z -3 and 3, a step up beyond it, a roof over x 7..8. */
	private static final class Arena implements Ground {
		final java.util.Map<Long, Double> floors = new java.util.HashMap<>();

		@Override
		public double floor(int x, int z, double nearY) {
			Double set = floors.get(FakeGround.key(x, z));
			if (set != null) {
				return set;
			}
			return x >= -3 && x <= 13 && z >= -3 && z <= 3 ? 64 : 65;
		}

		@Override
		public boolean water(int x, int z, double floorY) {
			return false;
		}

		@Override
		public double headroom(int x, int z, double floorY, double upTo) {
			return x >= 7 && x <= 8 ? 1.0 : upTo;
		}
	}

	@Test
	void theSurveyKeepsTheFlatGroundBetweenTheWallsAndUnderNoLowRoof() {
		BattleField field = BattleField.between(LOCAL, OPPONENT, null, null);
		Arena arena = new Arena();
		// A slab joins the floor; a block-high stair of the stands doesn't.
		arena.floors.put(FakeGround.key(2, 4), 64.5);
		FieldGrid grid = FieldGrid.build(field, 12, 8, 64, arena);
		int kept = grid.keepConnected(List.of(LOCAL, OPPONENT), 64, 1.5);
		assertTrue(kept < grid.size());
		assertTrue(grid.inside(new Vec3(0.5, 64, 2.5)));
		assertTrue(grid.inside(new Vec3(2.5, 64.5, 4.5)));
		// The stands beyond the floor.
		assertFalse(grid.inside(new Vec3(0.5, 65, 5.5)));
		assertFalse(grid.inside(new Vec3(-5.5, 65, 0.5)));
		// Under the low roof: out, though it lies between the two Pokémon (they still meet round it through nothing:
		// here the roof cuts the field, so the opponent's side is joined from its own seed).
		assertFalse(grid.inside(new Vec3(7.5, 64, 0.5)));
		assertTrue(grid.inside(OPPONENT));
		// A home spot asked for on the stands comes back onto the floor.
		Vec3 settled = HomeSpot.settle(new Vec3(0.5, 65, 6.5), true, 0.5, grid, TRAINERS);
		assertTrue(grid.inside(settled), "settled at " + settled);
	}

	@Test
	void aSurveyThatKeepsAlmostNothingKeepsTheWholeRectangle() {
		BattleField field = BattleField.between(LOCAL, OPPONENT, null, null);
		FakeGround ground = new FakeGround();
		FieldGrid grid = FieldGrid.build(field, 12, 8, 64, ground);
		// Sent out on the wrong height: nothing near it is flat with the ground asked for.
		int kept = grid.keepConnected(List.of(LOCAL), 70, 1.5);
		assertEquals(grid.size(), kept);
		assertTrue(grid.inside(new Vec3(0.5, 64, 6.5)));
	}

	@Test
	void theFieldIsSizedFromTheTrainersAndTheBiggestPokemon() {
		assertTrue(FieldGrid.halfWidth(20, 1) > FieldGrid.halfWidth(10, 1));
		assertTrue(FieldGrid.halfWidth(10, 4) > FieldGrid.halfWidth(10, 1));
		assertEquals(12, FieldGrid.halfWidth(100, 4), 1.0E-9);
		assertEquals(5, FieldGrid.halfWidth(2, 0.5), 1.0E-9);
		assertTrue(FieldGrid.halfLength(30, 10, 1) >= 15);
		assertTrue(FieldGrid.halfLength(8, 10, 3) >= 10 / 2.0 + 3);
	}

	@Test
	void waterIsHomeForASwimmerAndAHoleIsNothingToAFlyer() {
		FakeGround ground = new FakeGround();
		ground.water.add(FakeGround.key(0, 0));
		ground.holes.add(FakeGround.key(10, 0));
		FieldGrid grid = grid(ground);
		assertEquals(LOCAL, HomeSpot.settle(LOCAL, true, 0.5, grid, TRAINERS, false, true));
		assertEquals(LOCAL, HomeSpot.settleSentOut(LOCAL, true, 0.5, grid, TRAINERS, false, true));
		assertEquals(OPPONENT, HomeSpot.settle(OPPONENT, false, 0.5, grid, TRAINERS, true, false));
		// A walker still goes round the water.
		assertFalse(HomeSpot.settle(LOCAL, true, 0.5, grid, TRAINERS).equals(LOCAL));
	}

	@Test
	void waterAndWallsAreNoPlaceForAWalker() {
		FakeGround ground = new FakeGround();
		ground.water.add(FakeGround.key(0, 0));
		ground.walls.add(FakeGround.key(10, 0));
		FieldGrid grid = grid(ground);
		assertFalse(HomeSpot.settle(LOCAL, true, 0.5, grid, TRAINERS).equals(LOCAL));
		assertFalse(HomeSpot.settle(OPPONENT, false, 0.5, grid, TRAINERS).equals(OPPONENT));
	}

	@Test
	void aFlyerKeepsItsHeightOverAHole() {
		FakeGround ground = new FakeGround();
		ground.holes.add(FakeGround.key(0, 0));
		FieldGrid grid = grid(ground);
		Vec3 flying = LOCAL.add(0, 2, 0);
		assertSame(flying, HomeSpot.settle(flying, true, 0.5, grid, TRAINERS));
	}

	@Test
	void noPokemonRestsInATrainersSafeZone() {
		FieldGrid grid = grid(new FakeGround());
		Vec3 tooClose = new Vec3(-2.5, 64, 0.5);
		Vec3 home = HomeSpot.settle(tooClose, true, 0.5, grid, TRAINERS);
		double fromTrainer = Math.hypot(home.x - TRAINERS.get(0).x, home.z - TRAINERS.get(0).z);
		assertTrue(fromTrainer >= HomeSpot.SAFE_RADIUS + 0.5, "home " + home);
		assertTrue(grid.field().toLocal(home).x < 0, "stays in its own half");
	}

	@Test
	void aTrainerOnTheHomeSendsItInFrontOfThemNotBehind() {
		FieldGrid grid = grid(new FakeGround());
		// The local trainer walked onto the Pokémon's spot.
		List<Vec3> trainers = List.of(LOCAL, TRAINERS.get(1));
		Vec3 home = HomeSpot.settle(LOCAL, true, 0.5, grid, trainers);
		assertTrue(grid.field().toLocal(home).x > grid.field().toLocal(LOCAL).x, "in front: " + home);
		assertTrue(HomeSpot.clearOfTrainers(home, 0.5, trainers));
	}

	@Test
	void aSpotInTheOtherHalfComesBack() {
		FieldGrid grid = grid(new FakeGround());
		Vec3 home = HomeSpot.settle(new Vec3(7.5, 64, 0.5), true, 0.5, grid, TRAINERS);
		assertTrue(grid.field().toLocal(home).x <= -1.5, "home " + home);
	}

	@Test
	void theSameSpotIsChosenEveryTime() {
		FakeGround ground = new FakeGround();
		ground.water.add(FakeGround.key(0, 0));
		Vec3 first = HomeSpot.settle(LOCAL, true, 0.5, grid(ground), TRAINERS);
		for (int i = 0; i < 5; i++) {
			assertEquals(first, HomeSpot.settle(LOCAL, true, 0.5, grid(ground), TRAINERS));
		}
	}

	@Test
	void aBigPokemonSentOutNearItsTrainerStaysWhereItCameOut() {
		FieldGrid grid = grid(new FakeGround());
		// 2.5 blocks from its trainer: inside the safe zone of a 1-block-radius body, but the trainer doesn't touch it.
		Vec3 sentOut = new Vec3(-1.0, 64, 0.5);
		assertFalse(HomeSpot.clearOfTrainers(sentOut, 1.0, TRAINERS));
		assertSame(sentOut, HomeSpot.settleSentOut(sentOut, true, 1.0, grid, TRAINERS));
	}

	@Test
	void aSentOutSpotTheTrainerTouchesStillMoves() {
		FieldGrid grid = grid(new FakeGround());
		Vec3 sentOut = new Vec3(-2.8, 64, 0.5);
		assertTrue(HomeSpot.touchesTrainer(sentOut, 1.0, TRAINERS));
		assertFalse(HomeSpot.settleSentOut(sentOut, true, 1.0, grid, TRAINERS).equals(sentOut));
	}
}
