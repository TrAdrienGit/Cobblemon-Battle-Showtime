package com.mystaria.showtime.move.anime;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.phys.Vec3;

/**
 * How far each Pokémon of one battle is shown from where Minecraft puts it (see anime-movement-plan.md, step 0). The
 * entity never moves: the server owns its position, so the anime-style movement only shifts what is drawn and where
 * the effects and the camera aim. One instance per battle, never shared statics: a battle seen from afar keeps its own.
 *
 * <p>The offset is kept for the last two ticks and blended by the partial tick, so a model moved on ticks still glides
 * between frames. {@code K} is the actor key: the entity in game, a plain string in the tests. Client thread only.
 */
public final class BattleMovement<K> {

	private final Map<K, Vec3> current = new HashMap<>();
	private final Map<K, Vec3> previous = new HashMap<>();

	/** Where the actor is shown this tick, relative to its real position; zero for an actor that never moved. */
	public void set(K actor, Vec3 offset) {
		if (offset == null || offset.lengthSqr() < 1.0E-8) {
			current.remove(actor);
		} else {
			current.put(actor, offset);
		}
	}

	/** The offset at a point between the last tick ({@code partialTick} 0) and this one (1). */
	public Vec3 offset(K actor, float partialTick) {
		Vec3 now = current.get(actor);
		Vec3 before = previous.get(actor);
		if (now == null && before == null) {
			return Vec3.ZERO;
		}
		Vec3 from = before == null ? Vec3.ZERO : before;
		Vec3 to = now == null ? Vec3.ZERO : now;
		return from.lerp(to, partialTick);
	}

	/** Whether the actor is shown away from its real position, now or during the last tick. */
	public boolean moves(K actor) {
		return current.containsKey(actor) || previous.containsKey(actor);
	}

	/** Whether any actor of this battle is shown away from its real position. */
	public boolean anyMoving() {
		return !current.isEmpty() || !previous.isEmpty();
	}

	/** Start of a tick: this tick's offsets become the previous ones. */
	public void tick() {
		previous.clear();
		previous.putAll(current);
	}

	/** The actor left the battle (recalled, fainted, removed): shown where it really is again. */
	public void forget(K actor) {
		current.remove(actor);
		previous.remove(actor);
	}

	public void clear() {
		current.clear();
		previous.clear();
	}
}
