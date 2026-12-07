package com.mystaria.showtime.move;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import com.cobblemon.mod.common.net.messages.client.effect.SpawnSnowstormEntityParticlePacket;
import com.mojang.blaze3d.vertex.PoseStack;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Moves Showtime redraws (M1, M2 — 2026-11-01). Cobblemon's move animations are "action effects": timelines
 * run by the <b>server</b>, which sends the clients the Pokémon's pose, sounds and particles
 * ({@link SpawnSnowstormEntityParticlePacket}). The pose and the sounds are kept; the particles of a redrawn move are
 * dropped on arrival ({@code MoveParticleOverrideMixin}) and Showtime draws its own effect instead, paced by those
 * same packets. The same packets are dispatched locally by Phantasmon for its Ghost battles, so both kinds of battle are
 * covered.
 *
 * <ul>
 * <li>Start: the move's pose ({@link PlayPosableAnimationPacket}: its first animation is the move's id, sent by every
 * move's timeline, its own or Cobblemon's generic one), or the move's first own particle.</li>
 * <li>Particles dropped: the move's own ({@code cobblemon:<move>_<part>}), and the generic hit
 * ({@code cobblemon:impact_<type>}) on another Pokémon while the move plays — they also tell the target and the hit.</li>
 * </ul>
 * Every move is one of {@link MoveSpecs}, played by a {@link LayeredMove}. Client thread only.
 */
public final class MoveEffects {

	private static final List<MoveEffect> PLAYING = new ArrayList<>();
	/** Set while Showtime itself plays one of Cobblemon's particles (Magma Storm's hurt): never dropped. */
	private static boolean ownSpawn;

	private static final String[] POSITIONS = {"p1a", "p1b", "p1c", "p2a", "p2b", "p2c"};

	/**
	 * Who a move aims at when Cobblemon gave no target cue: a Pokémon of the battle, the opposing side first. Only
	 * outside a staged battle the nearest Pokémon around (wild Pokémon wandering near the field took the hits).
	 */
	static Entity defaultTarget(Entity user, ClientLevel level) {
		com.mystaria.showtime.api.BattleStage stage = com.mystaria.showtime.battle.BattleCameraDirector.stage();
		if (stage != null) {
			String side = null;
			for (String pnx : POSITIONS) {
				if (stage.pokemonAt(pnx) == user) {
					side = pnx.substring(0, 2);
				}
			}
			Entity best = null;
			double bestScore = Double.MAX_VALUE;
			for (String pnx : POSITIONS) {
				Entity candidate = stage.pokemonAt(pnx);
				if (candidate == null || candidate == user || candidate.isRemoved()) {
					continue;
				}
				// Same side only if nothing stands on the other (a move on an ally is cued by Cobblemon anyway).
				double score = candidate.distanceToSqr(user) + (side != null && pnx.startsWith(side) ? 1e6 : 0);
				if (score < bestScore) {
					bestScore = score;
					best = candidate;
				}
			}
			if (best != null) {
				return best;
			}
		}
		Entity best = null;
		double bestDistance = 24 * 24;
		for (Entity entity : level.entitiesForRendering()) {
			if (entity != user && entity instanceof PokemonEntity) {
				double distance = entity.distanceToSqr(user);
				if (distance < bestDistance) {
					bestDistance = distance;
					best = entity;
				}
			}
		}
		return best;
	}

	/** Plays a Cobblemon particle through its own handler, past {@link #intercept}. Client thread only. */
	public static void spawnCobblemonParticle(SpawnSnowstormEntityParticlePacket packet) {
		ownSpawn = true;
		try {
			com.cobblemon.mod.common.client.net.effect.SpawnSnowstormEntityParticleHandler.INSTANCE.handle(packet, Minecraft.getInstance());
		} finally {
			ownSpawn = false;
		}
	}

	private MoveEffects() {
	}

	private static MoveEffect create(String move, Entity user) {
		MoveSpec spec = MoveSpecs.get(move);
		return spec == null ? null : new LayeredMove(move, user, spec);
	}

	/** The charging turn of a two-turn move: its gathering layers alone. */
	private static MoveEffect charge(String move, Entity user) {
		MoveSpec spec = MoveSpecs.get(move);
		return spec == null ? null : new LayeredMove(move, user, spec, true);
	}

	private static boolean redrawn(String move) {
		return MoveSpecs.get(move) != null;
	}

	/** A Pokémon's pose: if it is a redrawn move's, the effect starts (the pose itself still plays). */
	public static void onAnimation(PlayPosableAnimationPacket packet) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || packet.getAnimation().isEmpty()) {
			return;
		}
		String move = packet.getAnimation().iterator().next();
		if (!redrawn(move)) {
			return;
		}
		Entity user = level.getEntity(packet.getEntityId());
		if (!(user instanceof PokemonEntity)) {
			return;
		}
		// A two-turn move's first use only gathers its power, or takes its user out of sight (Fly, Dig): Cobblemon sends
		// the same animation on both turns.
		boolean charging = false;
		java.util.Set<String> tags = com.mystaria.showtime.move.anime.MovePlan.tags(move);
		if (tags.contains("charge") || tags.contains("semi")) {
			charging = com.mystaria.showtime.move.anime.ChargeTurns.charging(user, move, level.getGameTime());
		} else {
			com.mystaria.showtime.move.anime.ChargeTurns.used(user, move, level.getGameTime());
		}
		if (playingFor(move, user) != null) {
			return;
		}
		MoveEffect effect = charging ? charge(move, user) : create(move, user);
		if (effect != null) {
			PLAYING.add(effect);
		}
	}

	/** Whether this Cobblemon particle belongs to a redrawn move (then it is dropped); feeds the move's effect. */
	public static boolean intercept(SpawnSnowstormEntityParticlePacket packet) {
		if (ownSpawn) {
			return false;
		}
		ResourceLocation id = packet.getEffectId();
		if (!"cobblemon".equals(id.getNamespace())) {
			return false;
		}
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return false;
		}
		Entity source = level.getEntity(packet.getSourceEntityId());
		Entity targeted = packet.getTargetedEntityId() == null ? null : level.getEntity(packet.getTargetedEntityId());
		String path = id.getPath();
		// Cobblemon's generic hit, on the target of a move being redrawn.
		if (path.startsWith("impact_")) {
			MoveEffect effect = hitBy(source);
			if (effect == null) {
				return false;
			}
			effect.cue("impact", source, targeted);
			com.mystaria.showtime.battle.BattleCameraDirector.onHit(source);
			com.mystaria.showtime.move.anime.Choreographer.onHit(source);
			return true;
		}
		int split = path.indexOf('_');
		if (split <= 0) {
			return false;
		}
		String move = path.substring(0, split);
		if (!redrawn(move)) {
			return false;
		}
		String part = path.substring(split + 1);
		MoveEffect effect = playing(move, source, targeted);
		if (effect == null) {
			// Another redrawn move borrowing this one's particles (Pyro Ball's burst is Flamethrower's): dropped, and taken
			// as that move's hit cue when it lands on the target (Pyro Ball sends no other).
			MoveEffect borrower = borrowing(source, targeted);
			if (borrower != null) {
				borrower.cue(part, source, targeted);
				return true;
			}
			// Not a move being played: an end-of-turn hurt (Leech Seed, Fire Spin, Infestation) or an ability's cue
			// named after a move. Cobblemon draws it (audit 2026-11-08: with every move redrawn, they had vanished).
			if (source == null || !part.startsWith("actor")) {
				return false;
			}
			effect = create(move, source);
			if (effect == null) {
				return false;
			}
			PLAYING.add(effect);
		}
		effect.cue(part, source, targeted);
		return true;
	}


	/** The effect of that move already playing for this user (or aimed at this target). */
	private static MoveEffect playing(String move, Entity source, Entity targeted) {
		for (MoveEffect effect : PLAYING) {
			if (effect.move.equals(move) && !effect.finished() && effect.involves(source, targeted)) {
				return effect;
			}
		}
		return null;
	}

	/** Whether any move being drawn involves these entities. */
	private static MoveEffect borrowing(Entity source, Entity targeted) {
		for (MoveEffect effect : PLAYING) {
			if (!effect.finished() && (effect.user == source || effect.user == targeted
					|| effect.target != null && (effect.target == source || effect.target == targeted))) {
				return effect;
			}
		}
		return null;
	}

	private static MoveEffect playingFor(String move, Entity user) {
		for (MoveEffect effect : PLAYING) {
			if (effect.move.equals(move) && effect.user == user && !effect.finished()) {
				return effect;
			}
		}
		return null;
	}

	/** The latest move playing whose user isn't {@code target}: the one this hit belongs to. */
	private static MoveEffect hitBy(Entity target) {
		for (int i = PLAYING.size() - 1; i >= 0; i--) {
			MoveEffect effect = PLAYING.get(i);
			if (effect.user != target && !effect.finished() && effect.awaitingHit()) {
				return effect;
			}
		}
		return null;
	}

	/**
	 * The hit of the move playing against {@code target}, as Cobblemon's impact cue would give it. For the dev capture
	 * tool (src/capture), which plays moves outside a battle where no server sends that cue.
	 */
	public static void previewHit(Entity target) {
		MoveEffect effect = hitBy(target);
		if (effect != null) {
			effect.cue("impact", target, target);
		}
	}

	/** Whether a move is still being drawn (the dev capture tool waits for it). */
	public static boolean busy() {
		return !PLAYING.isEmpty();
	}

	public static void tick() {
		MoveLunge.tick();
		PLAYING.removeIf(effect -> {
			effect.tick();
			return effect.finished();
		});
	}

	public static void reset() {
		MoveLunge.reset();
		PLAYING.clear();
	}

	public static void render(WorldRenderContext context) {
		if (PLAYING.isEmpty() || context.matrixStack() == null) {
			return;
		}
		float partialTick = context.tickCounter().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.camera().getPosition();
		PoseStack pose = context.matrixStack();
		pose.pushPose();
		pose.translate(-camera.x, -camera.y, -camera.z);
		MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
		for (MoveEffect effect : PLAYING) {
			effect.render(pose, buffers, camera, partialTick);
		}
		buffers.endBatch();
		pose.popPose();
	}
}
