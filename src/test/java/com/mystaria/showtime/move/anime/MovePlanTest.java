package com.mystaria.showtime.move.anime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.mystaria.showtime.move.anime.MovePlan.Kind;

import net.minecraft.world.phys.Vec3;

/** Each kind of move and its choreography (anime-movement-plan.md §8, step 3), and the table they are read from. */
class MovePlanTest {

	@Test
	void eachKindOfMoveMovesAsThePlanSays() {
		assertEquals(Kind.DASH, MovePlan.kind("physical", Set.of("contact")));
		assertEquals(Kind.STEP, MovePlan.kind("physical", Set.of()));
		assertEquals(Kind.STEP, MovePlan.kind("status", Set.of()));
		assertEquals(Kind.PLANT, MovePlan.kind("special", Set.of()));
		assertEquals(Kind.SELF, MovePlan.kind("status", Set.of("self")));
		assertEquals(Kind.HOME, MovePlan.kind("status", Set.of("protect", "self")));
		assertEquals(Kind.HOME, MovePlan.kind("status", Set.of("substitute", "self")));
		assertEquals(Kind.CHARGE, MovePlan.kind("special", Set.of("charge")));
		assertEquals(Kind.NONE, MovePlan.kind("physical", Set.of("contact", "semi")));
	}

	@Test
	void aTwoTurnMoveFiresAsItsKindOnItsSecondTurn() {
		assertEquals(Kind.PLANT, MovePlan.fired("special", Set.of("charge")));
		assertEquals(Kind.DASH, MovePlan.fired("physical", Set.of("charge", "contact")));
	}

	@Test
	void theTableIsReadFromTheResources() {
		assertEquals(Set.of("contact"), MovePlan.tags("tackle"));
		assertEquals(Set.of("contact", "pivot"), MovePlan.tags("uturn"));
		assertTrue(MovePlan.tags("quickattack").contains("priority"));
		assertTrue(MovePlan.tags("doubleedge").contains("recoil"));
		assertTrue(MovePlan.tags("protect").contains("protect"));
		assertTrue(MovePlan.tags("roar").contains("force"));
		assertTrue(MovePlan.tags("solarbeam").contains("charge"));
		assertTrue(MovePlan.tags("earthquake").isEmpty());
		assertTrue(MovePlan.tags("not a move").isEmpty());
		assertTrue(MovePlan.tags(null).isEmpty());
	}

	@Test
	void aTableIsParsed() {
		var table = MovePlan.parse("{\"a\":[\"contact\",\"pivot\"],\"b\":[]}");
		assertEquals(Set.of("contact", "pivot"), table.get("a"));
		assertTrue(table.get("b").isEmpty());
	}

	@Test
	void aStepForwardKeepsItsDistance() {
		Vec3 self = new Vec3(0, 64, 0);
		Vec3 far = new Vec3(10, 64, 0);
		assertEquals(1.5, Step.forwardSpot(self, far, 1.5, 4).x, 1.0E-9);
		Vec3 near = new Vec3(5, 64, 0);
		assertEquals(1, Step.forwardSpot(self, near, 1.5, 4).x, 1.0E-9);
		// Already closer than it keeps: it doesn't step back.
		assertEquals(0, Step.forwardSpot(self, new Vec3(2, 64, 0), 1.5, 4).x, 1.0E-9);
	}

	@Test
	void aBlownPokemonLandsJustOutsideItsTrainersZone() {
		Vec3 trainer = new Vec3(-4, 64, 0);
		Vec3 spot = Step.blownSpot(new Vec3(3, 64, 1), trainer, 2.8);
		assertEquals(2.8, Math.hypot(spot.x - trainer.x, spot.z - trainer.z), 1.0E-9);
		ActorMotion motion = new ActorMotion(new Vec3(3, 64, 1));
		Step.Blown blown = new Step.Blown(spot);
		blown.start(motion);
		boolean going = true;
		int ticks = 0;
		while (going && ticks < 100) {
			going = blown.tick(motion);
			motion.tick();
			ticks++;
		}
		assertFalse(going);
		// It stays where it was blown, recalled or not.
		assertEquals(spot, motion.shown());
		assertEquals(spot, motion.rest());
		for (int i = 0; i < ActorMotion.IDLE_LIMIT * 2; i++) {
			motion.tick();
		}
		assertEquals(spot, motion.shown());
		assertFalse(blown.walks());
	}

	@Test
	void aTwoTurnMoveChargesThenFiresAndEveryReaderOfOnePacketAgrees() {
		Object user = new Object();
		assertTrue(ChargeTurns.charging(user, "solarbeam", 100));
		// The movement and the drawing both ask about the same packet.
		assertTrue(ChargeTurns.charging(user, "solarbeam", 100));
		assertFalse(ChargeTurns.charging(user, "solarbeam", 140));
		assertFalse(ChargeTurns.charging(user, "solarbeam", 140));
		assertTrue(ChargeTurns.charging(user, "solarbeam", 200));
		// Charged, then made to use another move: the next Solar Beam charges again.
		ChargeTurns.used(user, "tackle", 240);
		assertTrue(ChargeTurns.charging(user, "solarbeam", 280));
		// Another Pokémon has its own turns.
		assertTrue(ChargeTurns.charging(new Object(), "solarbeam", 280));
	}

	@Test
	void eachHitOfAMultiHitMoveHoldsTheDashInContact() {
		Vec3 home = new Vec3(0, 64, 0);
		Vec3 contact = new Vec3(2, 64, 0);
		ActorMotion motion = new ActorMotion(home);
		Step.Dash dash = new Step.Dash(contact);
		dash.start(motion);
		int ticks = 0;
		while (!motion.shown().equals(contact) && ticks < 40) {
			dash.tick(motion);
			motion.tick();
			ticks++;
		}
		dash.hit();
		int ended = -1;
		for (int i = 1; i <= 40 && ended < 0; i++) {
			if (i % 4 == 0 && i <= 12) {
				dash.hit();
			}
			if (!dash.tick(motion)) {
				ended = i;
			}
			motion.tick();
		}
		// The last hit at tick 12, then the hold.
		assertTrue(ended > 12 + Step.Dash.HIT_HOLD - 2, "ended at " + ended);
	}

	@Test
	void aPriorityDashIsFaster() {
		Vec3 home = new Vec3(0, 64, 0);
		Vec3 contact = new Vec3(8, 64, 0);
		ActorMotion slow = new ActorMotion(home);
		ActorMotion fast = new ActorMotion(home);
		new Step.Dash(contact).start(slow);
		new Step.Dash(contact, true, false, false, false).start(fast);
		int a = 0;
		int b = 0;
		while (!slow.shown().equals(contact) && a < 100) {
			slow.tick();
			a++;
		}
		while (!fast.shown().equals(contact) && b < 100) {
			fast.tick();
			b++;
		}
		assertTrue(b < a, "fast " + b + " slow " + a);
	}
}
