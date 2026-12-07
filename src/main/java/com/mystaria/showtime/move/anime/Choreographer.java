package com.mystaria.showtime.move.anime;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mystaria.showtime.api.BattleStage;
import com.mystaria.showtime.battle.BattleCameraV3;
import com.mystaria.showtime.battle.BattleField;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Moves the Pokémon of each staged battle as in the anime (anime-movement-plan.md §6), with the V3 camera only and in
 * singles only for now. Each Pokémon has its home spot (where it was sent out, corrected when unusable), rests there on
 * the ground, and the watchdog brings it back there after any fault (step 1). A physical move dashes it to its target,
 * the hit staggers the target, both go home (step 2); the model faces its opponent, or its way when it heads home, and
 * is drawn walking (or flying) while it moves. Client thread; ticked after {@link ShownPosition#tick}.
 */
public final class Choreographer {

	/** Ticks a Pokémon is left to land after it appears before its home spot is taken (the ball's opening, a fall). */
	static final int SETTLE_TICKS = 20;
	/**
	 * Field size round its middle: beyond the gap between the homes along the axis, and across at least, or a share of
	 * the gap. Raised after the first in-game check (2026-12-07): the field looked small.
	 */
	private static final double FIELD_MARGIN = 6;
	private static final double FIELD_MIN_HALF_WIDTH = 8;
	private static final double FIELD_WIDTH_SHARE = 0.75;
	/** Shown farther than this from its entity, the model is turned to its opponent on this client. */
	private static final double FACING_AWAY = 0.3;
	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("cobblemon_battle_showtime");
	/** When the last battle message naming a move came: the timings below are measured from it (plan §10, step 2). */
	private static long messageAt;

	private static final class Actor {
		final Entity entity;
		final boolean local;
		Vec3 sentOut;
		ActorMotion motion;
		Entity opponent;
		int age;
		/** Its sent-out spot was in a trainer's safe zone when its home was last chosen: freed, it goes back there. */
		boolean blockedByTrainer;
		/** The choreography playing, or null at rest. */
		Step step;
		/** The yaw it is drawn with, this tick and the last; NaN until it is first set. */
		float yaw = Float.NaN;
		float previousYaw;

		Actor(Entity entity, boolean local) {
			this.entity = entity;
			this.local = local;
			this.sentOut = entity.position();
			this.motion = new ActorMotion(sentOut);
		}
	}

	private static final class Battle {
		final Map<Entity, Actor> actors = new IdentityHashMap<>();
		FieldGrid grid;
	}

	private static final Map<BattleStage, Battle> BATTLES = new IdentityHashMap<>();
	/** Which actor an entity is, whatever its battle: for the renderer's facing. */
	private static final Map<Entity, Actor> BY_ENTITY = new IdentityHashMap<>();

	private Choreographer() {
	}

	public static void tick() {
		MovementRegistry<BattleStage, Entity> registry = ShownPosition.battles();
		if (!BattleCameraV3.active()) {
			if (!BATTLES.isEmpty()) {
				for (BattleStage stage : BATTLES.keySet()) {
					BattleMovement<Entity> movement = registry.of(stage);
					if (movement != null) {
						movement.clear();
					}
				}
				reset();
			}
			return;
		}
		List<BattleStage> staged = registry.staged();
		BATTLES.keySet().removeIf(stage -> !staged.contains(stage));
		BY_ENTITY.clear();
		for (BattleStage stage : staged) {
			BattleMovement<Entity> movement = registry.of(stage);
			Battle battle = BATTLES.computeIfAbsent(stage, ignored -> new Battle());
			List<Entity> mine = stage.activePokemons(true);
			List<Entity> theirs = stage.activePokemons(false);
			if (movement == null || mine.size() != 1 || theirs.size() != 1) {
				// Singles only for now: doubles keep today's still Pokémon (plan §2).
				if (movement != null) {
					movement.clear();
				}
				battle.actors.clear();
				battle.grid = null;
				continue;
			}
			update(stage, battle, movement, mine.get(0), theirs.get(0));
		}
	}

	private static void update(BattleStage stage, Battle battle, BattleMovement<Entity> movement, Entity mine, Entity theirs) {
		Iterator<Map.Entry<Entity, Actor>> it = battle.actors.entrySet().iterator();
		while (it.hasNext()) {
			Entity entity = it.next().getKey();
			if (entity != mine && entity != theirs || entity.isRemoved()) {
				movement.forget(entity);
				it.remove();
				battle.grid = null;
			}
		}
		Actor local = actor(battle, mine, true);
		Actor opponent = actor(battle, theirs, false);
		local.opponent = theirs;
		opponent.opponent = mine;
		boolean settling = false;
		for (Actor actor : List.of(local, opponent)) {
			if (actor.age < SETTLE_TICKS) {
				// Still landing: the home follows the entity, shown where it really is.
				actor.age++;
				actor.sentOut = actor.entity.position();
				actor.motion.placeAt(actor.sentOut);
				settling = true;
			}
		}
		List<Vec3> trainers = new ArrayList<>(2);
		trainers.add(stage.trainerPosition(true));
		trainers.add(stage.trainerPosition(false));
		if (!settling) {
			if (battle.grid == null) {
				build(battle, local, opponent, trainers);
			}
			// Trainers walk during a battle (plan §4.6): a home a trainer stands on moves away, and comes back once freed.
			// Only then: choosing again at every step made the Pokémon slide after a walking player (2026-12-07).
			if (battle.grid != null && (crowded(local, trainers) || crowded(opponent, trainers))) {
				for (Actor actor : List.of(local, opponent)) {
					settleHome(battle.grid, actor, trainers);
				}
			}
		}
		for (Actor actor : List.of(local, opponent)) {
			if (actor.step != null && !actor.step.tick(actor.motion)) {
				actor.step = null;
			}
			actor.motion.avoid(trainers, HomeSpot.SAFE_RADIUS + radius(actor));
			actor.motion.tick();
			movement.set(actor.entity, actor.motion.shown().subtract(actor.entity.position()));
			BY_ENTITY.put(actor.entity, actor);
		}
		for (Actor actor : List.of(local, opponent)) {
			turn(actor);
		}
	}

	private static Actor actor(Battle battle, Entity entity, boolean local) {
		Actor actor = battle.actors.get(entity);
		if (actor == null) {
			actor = new Actor(entity, local);
			battle.actors.put(entity, actor);
			battle.grid = null;
		}
		return actor;
	}

	private static double radius(Actor actor) {
		return actor.entity.getBbWidth() / 2.0;
	}

	/** Whether a trainer stands on the actor's home, or has left the sent-out spot it had to give up. */
	private static boolean crowded(Actor actor, List<Vec3> trainers) {
		double radius = radius(actor);
		return !HomeSpot.clearOfTrainers(actor.motion.home(), radius, trainers)
				|| actor.blockedByTrainer && HomeSpot.clearOfTrainers(actor.sentOut, radius, trainers);
	}

	private static void settleHome(FieldGrid grid, Actor actor, List<Vec3> trainers) {
		double radius = radius(actor);
		actor.blockedByTrainer = !HomeSpot.clearOfTrainers(actor.sentOut, radius, trainers);
		actor.motion.moveHome(HomeSpot.settle(actor.sentOut, actor.local, radius, grid, trainers));
	}

	/**
	 * The field from both sent-out spots and its cells (plan §5), then each home spot checked against them. Built again
	 * only when a Pokémon comes in: the trainers' moves change the homes, not the cells.
	 */
	private static void build(Battle battle, Actor local, Actor opponent, List<Vec3> trainers) {
		Minecraft mc = Minecraft.getInstance();
		BattleField field = BattleField.between(local.sentOut, opponent.sentOut, local.entity, opponent.entity);
		if (field == null || mc.level == null) {
			battle.grid = null;
			return;
		}
		double halfLength = field.gap() / 2 + FIELD_MARGIN;
		double halfWidth = Math.max(FIELD_MIN_HALF_WIDTH, field.gap() * FIELD_WIDTH_SHARE);
		double groundY = Math.min(local.sentOut.y, opponent.sentOut.y);
		battle.grid = FieldGrid.build(field, halfLength, halfWidth, groundY, new WorldGround(mc.level));
		for (Actor actor : List.of(local, opponent)) {
			settleHome(battle.grid, actor, trainers);
		}
	}

	/**
	 * Turns the model, never faster than {@link Facing#TURN_SPEED}: toward its opponent, or its way when it heads home,
	 * while it is shown away from its entity; else back to the entity's own yaw (the server's facing is for the
	 * entity's spot).
	 */
	private static void turn(Actor actor) {
		float own = actor.entity instanceof net.minecraft.world.entity.LivingEntity living ? living.yBodyRot : actor.entity.getYRot();
		if (Float.isNaN(actor.yaw)) {
			actor.yaw = own;
		}
		actor.previousYaw = actor.yaw;
		Vec3 shown = actor.motion.shown();
		float wanted = own;
		if (actor.opponent != null && (actor.motion.moving()
				|| shown.distanceToSqr(actor.entity.position()) >= FACING_AWAY * FACING_AWAY)) {
			wanted = Facing.wanted(shown, actor.motion.lastMove(), ShownPosition.feet(actor.opponent), actor.motion.moving(), own);
		}
		actor.yaw = Facing.turn(actor.yaw, wanted, Facing.TURN_SPEED);
	}

	/** The body yaw a battling Pokémon is drawn with (see {@link #turn}); {@code bodyYaw} for any other entity. */
	public static float facingYaw(Entity entity, float bodyYaw, float partialTick) {
		Actor actor = BY_ENTITY.get(entity);
		if (actor == null || Float.isNaN(actor.yaw)) {
			return bodyYaw;
		}
		return Facing.lerp(actor.previousYaw, actor.yaw, partialTick);
	}

	/**
	 * A move's animation packet (its start, plan §10 step 2): a physical move dashes its user to its target. True when
	 * the dash takes the move, so that {@code MoveLunge} doesn't play its lunge too.
	 */
	public static boolean onMove(Entity user, String move, boolean physical) {
		Actor actor = BY_ENTITY.get(user);
		logTiming("animation " + move + (physical ? " (physical)" : ""), actor != null);
		if (actor == null || !physical || actor.opponent == null) {
			return false;
		}
		Actor target = BY_ENTITY.get(actor.opponent);
		if (target == null) {
			return false;
		}
		Vec3 contact = Step.contactSpot(actor.motion.shown(), target.motion.shown(), radius(actor), radius(target),
				Step.sideFor(move));
		play(actor, new Step.Dash(contact));
		return true;
	}

	/** A move's hit lands on {@code entity} (Cobblemon's impact cue): it staggers, and its attacker's dash goes on. */
	public static void onHit(Entity entity) {
		Actor actor = BY_ENTITY.get(entity);
		logTiming("impact", actor != null);
		if (actor == null || actor.opponent == null) {
			return;
		}
		Actor attacker = BY_ENTITY.get(actor.opponent);
		if (attacker != null && attacker.step != null) {
			attacker.step.hit();
		}
		Vec3 from = attacker != null ? attacker.motion.shown() : ShownPosition.feet(actor.opponent);
		play(actor, new Step.Stagger(Step.staggerSpot(actor.motion.shown(), from)));
	}

	/** A battle message naming a move: the timings of what follows are measured from it. */
	public static void onMoveMessage(String user) {
		if (BY_ENTITY.isEmpty()) {
			return;
		}
		long now = System.currentTimeMillis();
		if (messageAt != 0) {
			LOG.info("[Showtime anime timing] next move message +{} ms", now - messageAt);
		}
		messageAt = now;
		LOG.info("[Showtime anime timing] move message ({})", user);
	}

	private static void logTiming(String what, boolean ours) {
		if (ours && messageAt != 0) {
			LOG.info("[Showtime anime timing] {} +{} ms", what, System.currentTimeMillis() - messageAt);
		}
	}

	/** Starts a choreography on an actor, cutting the one playing (never queued: plan §4.3). */
	private static void play(Actor actor, Step step) {
		actor.step = step;
		step.start(actor.motion);
	}

	/**
	 * The pose type Cobblemon should draw a battling Pokémon in: walking (or flying, swimming) while Showtime moves it,
	 * whatever the server says, since the entity itself stands still (plan §4.2). Null: the server's own.
	 */
	public static com.cobblemon.mod.common.entity.PoseType movingPose(Entity entity, com.cobblemon.mod.common.entity.PoseType own) {
		Actor actor = BY_ENTITY.get(entity);
		if (actor == null || !actor.motion.moving() || own == null) {
			return null;
		}
		return switch (own) {
			case HOVER, FLY -> com.cobblemon.mod.common.entity.PoseType.FLY;
			case FLOAT, SWIM -> com.cobblemon.mod.common.entity.PoseType.SWIM;
			case STAND, WALK -> com.cobblemon.mod.common.entity.PoseType.WALK;
			default -> null;
		};
	}

	/** Disconnect, world change, or another camera chosen: every battle forgets its movement. */
	public static void reset() {
		BATTLES.clear();
		BY_ENTITY.clear();
		messageAt = 0;
	}
}
