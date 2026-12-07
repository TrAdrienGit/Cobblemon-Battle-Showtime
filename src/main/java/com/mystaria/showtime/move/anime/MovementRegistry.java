package com.mystaria.showtime.move.anime;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.world.phys.Vec3;

/**
 * The movement state of every battle being staged at once: the player's own, and later the battles seen from afar.
 * {@code B} is the battle's key, compared by identity (its {@code BattleStage} in game); {@code K} the actor key. An
 * actor belongs to one battle at a time: the first battle that moves it gives its offset. Client thread only.
 */
public final class MovementRegistry<B, K> {

	private final Map<B, BattleMovement<K>> battles = new IdentityHashMap<>();

	/** The battle starts being staged: its state, new or the one it already had. */
	public BattleMovement<K> begin(B battle) {
		return battles.computeIfAbsent(battle, ignored -> new BattleMovement<>());
	}

	/** The battle is no longer staged: its Pokémon are shown where they really are again. */
	public void end(B battle) {
		BattleMovement<K> movement = battles.remove(battle);
		if (movement != null) {
			movement.clear();
		}
	}

	/** The state of that battle, or null when it isn't staged. */
	public BattleMovement<K> of(B battle) {
		return battles.get(battle);
	}

	/** The offset of an actor in whichever battle moves it, zero when none does. */
	public Vec3 offset(K actor, float partialTick) {
		for (BattleMovement<K> movement : battles.values()) {
			if (movement.moves(actor)) {
				return movement.offset(actor, partialTick);
			}
		}
		return Vec3.ZERO;
	}

	/** Whether any staged battle shows a Pokémon away from its real position: the cheap test before any lookup. */
	public boolean anyMoving() {
		for (BattleMovement<K> movement : battles.values()) {
			if (movement.anyMoving()) {
				return true;
			}
		}
		return false;
	}

	public void tick() {
		for (BattleMovement<K> movement : battles.values()) {
			movement.tick();
		}
	}

	public int size() {
		return battles.size();
	}

	public void reset() {
		for (BattleMovement<K> movement : new ArrayList<>(battles.values())) {
			movement.clear();
		}
		battles.clear();
	}

	/** The battles staged now, for whoever drives their movement. */
	public List<B> staged() {
		return new ArrayList<>(battles.keySet());
	}
}
