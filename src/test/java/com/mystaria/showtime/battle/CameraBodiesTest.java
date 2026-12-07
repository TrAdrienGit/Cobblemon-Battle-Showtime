package com.mystaria.showtime.battle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The V3 camera's eye never stays inside a Pokémon's body (anime-movement-plan.md §9, step 5). */
class CameraBodiesTest {

	@Test
	void anEyeInsideABodyBacksAwayAlongItsLineOfSight() {
		AABB body = new AABB(-1, 64, -1, 1, 66, 1);
		Vec3 look = new Vec3(-4, 65, 0);
		Vec3 eye = new Vec3(0, 65, 0);
		Vec3 out = BattleCameraV2.outOfBodies(List.of(body), eye, look);
		assertFalse(body.contains(out));
		// Same line of sight, a little farther back.
		assertEquals(65, out.y, 1.0E-9);
		assertEquals(0, out.z, 1.0E-9);
		assertEquals(1.0, out.x, 0.3);
	}

	@Test
	void anEyeOutsideEveryBodyStaysPut() {
		AABB body = new AABB(-1, 64, -1, 1, 66, 1);
		Vec3 eye = new Vec3(3, 65, 3);
		assertEquals(eye, BattleCameraV2.outOfBodies(List.of(body), eye, new Vec3(0, 65, 0)));
	}
}
