package com.mystaria.showtime.move.anime;

import com.mystaria.showtime.api.BattleStage;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where a Pokémon is shown, as opposed to where Minecraft puts it: the anime-style movement draws a Pokémon away from
 * its entity, which never moves (the server owns it). Every effect, camera shot and ambiance that aims at a Pokémon
 * reads its position here, never from the entity, or it would aim at an empty spot while the Pokémon is away
 * (anime-movement-plan.md, hard point 1). Trainers are never moved: read them from the entity.
 *
 * <p>Until a battle moves its Pokémon, every offset is zero and these are the entity's own positions. Client thread.
 */
public final class ShownPosition {

	private static final MovementRegistry<BattleStage, Entity> BATTLES = new MovementRegistry<>();

	private ShownPosition() {
	}

	/** The feet of the entity this tick, where it is shown. */
	public static Vec3 feet(Entity entity) {
		return entity.position().add(offset(entity, 1f));
	}

	/** The feet of the entity between two ticks, where it is shown: for rendering. */
	public static Vec3 feet(Entity entity, float partialTick) {
		return entity.getPosition(partialTick).add(offset(entity, partialTick));
	}

	/** The middle of the entity's body this tick, where it is shown. */
	public static Vec3 centre(Entity entity) {
		return feet(entity).add(0, entity.getBbHeight() * 0.5, 0);
	}

	/** The middle of the entity's body between two ticks, where it is shown. */
	public static Vec3 centre(Entity entity, float partialTick) {
		return feet(entity, partialTick).add(0, entity.getBbHeight() * 0.5, 0);
	}

	/** The entity's box, moved to where it is shown. */
	public static AABB box(Entity entity) {
		Vec3 offset = offset(entity, 1f);
		return offset == Vec3.ZERO ? entity.getBoundingBox() : entity.getBoundingBox().move(offset);
	}

	/** How far the entity is shown from its real position; zero when no staged battle moves it. */
	public static Vec3 offset(Entity entity, float partialTick) {
		if (entity == null || !BATTLES.anyMoving()) {
			return Vec3.ZERO;
		}
		return BATTLES.offset(entity, partialTick);
	}

	/** The movement state of every staged battle, for the choreographer that fills it. */
	public static MovementRegistry<BattleStage, Entity> battles() {
		return BATTLES;
	}

	/** A battle starts being staged: it gets its own movement state. */
	public static void begin(BattleStage stage) {
		if (stage != null) {
			BATTLES.begin(stage);
		}
	}

	/** A battle stops being staged: its Pokémon are shown where they really are again. */
	public static void end(BattleStage stage) {
		if (stage != null) {
			BATTLES.end(stage);
		}
	}

	public static void tick() {
		BATTLES.tick();
	}

	/** Disconnect or world change: every battle is gone. */
	public static void reset() {
		BATTLES.reset();
	}
}
