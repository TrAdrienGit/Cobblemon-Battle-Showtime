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
 * the ground, and the watchdog brings it back there after any fault (step 1). A physical move dashes it to its target
 * and it stays there, engaged; the hit knocks the target back. A move at range (either side's), its opponent leaving,
 * or a calm spell makes an engaged Pokémon back off to a launch distance, where it rests (step 2, 2026-12-07). The model
 * faces its opponent, or its way on a long trip, and is drawn walking (or flying) while it moves. Client thread; ticked
 * after {@link ShownPosition#tick}.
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
	/** Backing off: this far from the opponent, a share of the gap between the homes, never closer than the minimum. */
	static final double LAUNCH_SHARE = 0.75;
	static final double LAUNCH_MIN = 4;
	/**
	 * Ticks without a move in its battle before an engaged Pokémon backs off by itself: 15 s, the players choosing their
	 * next move (6 s sent it back before the next turn had begun, 2026-12-07).
	 */
	static final int CALM_TICKS = 300;
	/** At most this long a Pokémon going back into its ball is kept where it was shown (the recall's animation). */
	static final int LEAVING_TICKS = 100;
	/** Ticks an engaged Pokémon stays put when its opponent falls or is recalled, before walking away (the fall). */
	static final int LEFT_PAUSE = 25;
	/** Shown this close (beyond both bodies), two Pokémon are in close quarters. */
	static final double CLOSE = 1.5;
	/** A step toward the opponent (a status move on it, a physical move from afar), never closer than this to it. */
	static final double STEP_FORWARD = 1.5;
	static final double STEP_KEEP = 4;
	/** Ticks after a move at range began before a pivot heads home, or a Roar blows its target away. */
	static final int AFTER_MOVE = 15;
	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("cobblemon_battle_showtime");
	/** When the last battle message naming a move came: the timings below are measured from it (plan §10, step 2). */
	private static long messageAt;

	private static final class Actor {
		final Entity entity;
		final boolean local;
		final Battle battle;
		/** In contact with its opponent after a dash, staying there until something makes it back off. */
		boolean engaged;
		/** Knocked out: it lies where it fell until it is recalled. */
		boolean fainted;
		/** Something to do a few ticks after a move began (heading home after Volt Switch, a Roar's blast). */
		Runnable pending;
		int pendingIn;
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

		Actor(Battle battle, Entity entity, boolean local) {
			this.battle = battle;
			this.entity = entity;
			this.local = local;
			this.sentOut = entity.position();
			this.motion = new ActorMotion(sentOut);
		}
	}

	private static final class Battle {
		final Map<Entity, Actor> actors = new IdentityHashMap<>();
		FieldGrid grid;
		/** The last field built: kept while the grid is rebuilt (a switch, a knock-out), so the field effects don't jump. */
		BattleField field;
		List<Vec3> trainers = List.of();
		/** Ticks since the last move in this battle. */
		int calm;
		/** Pokémon no longer active but still drawn (going back into their ball): kept where they were shown. */
		final Map<Entity, Actor> leaving = new IdentityHashMap<>();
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
			List<Entity> mine = present(stage.activePokemons(true));
			List<Entity> theirs = present(stage.activePokemons(false));
			if (movement == null || mine.size() > 1 || theirs.size() > 1) {
				// Singles only for now: doubles keep today's still Pokémon (plan §2).
				if (movement != null) {
					movement.clear();
				}
				battle.actors.clear();
				battle.leaving.clear();
				battle.grid = null;
				battle.field = null;
				continue;
			}
			// One side may be empty for a while (a knock-out, a switch): the other stays where it is shown. Dropping it
			// then snapped it back to its entity, like a teleport (2026-12-07).
			update(stage, battle, movement, mine.isEmpty() ? null : mine.get(0), theirs.isEmpty() ? null : theirs.get(0));
		}
	}

	private static List<Entity> present(List<Entity> entities) {
		List<Entity> present = new ArrayList<>(entities.size());
		for (Entity entity : entities) {
			if (entity != null && !entity.isRemoved()) {
				present.add(entity);
			}
		}
		return present;
	}

	/** One battle's tick; {@code mine} or {@code theirs} is null while that side has no Pokémon out. */
	private static void update(BattleStage stage, Battle battle, BattleMovement<Entity> movement, Entity mine, Entity theirs) {
		Iterator<Map.Entry<Entity, Actor>> it = battle.actors.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Entity, Actor> entry = it.next();
			Entity entity = entry.getKey();
			if (entity != mine && entity != theirs || entity.isRemoved()) {
				if (entity.isRemoved()) {
					movement.forget(entity);
				} else {
					// Recalled: Cobblemon drops it from the active list while the ball takes it back. Forgetting it
					// then drew it back at its entity's spot, a teleport (2026-12-07): it stays where it was shown.
					entry.getValue().age = 0;
					battle.leaving.put(entity, entry.getValue());
				}
				it.remove();
				battle.grid = null;
			}
		}
		Iterator<Map.Entry<Entity, Actor>> gone = battle.leaving.entrySet().iterator();
		while (gone.hasNext()) {
			Map.Entry<Entity, Actor> entry = gone.next();
			Entity entity = entry.getKey();
			Actor actor = entry.getValue();
			if (entity.isRemoved() || entity == mine || entity == theirs || ++actor.age > LEAVING_TICKS) {
				if (entity != mine && entity != theirs) {
					movement.forget(entity);
				}
				gone.remove();
				continue;
			}
			movement.set(entity, actor.motion.shown().subtract(entity.position()));
			BY_ENTITY.put(entity, actor);
		}
		Actor local = mine == null ? null : actor(battle, mine, true);
		Actor opponent = theirs == null ? null : actor(battle, theirs, false);
		List<Actor> actors = new ArrayList<>(2);
		boolean localLeft = false;
		boolean opponentLeft = false;
		if (local != null) {
			localLeft = local.opponent != null && local.opponent != theirs;
			local.opponent = theirs;
			actors.add(local);
		}
		if (opponent != null) {
			opponentLeft = opponent.opponent != null && opponent.opponent != mine;
			opponent.opponent = mine;
			actors.add(opponent);
		}
		battle.calm++;
		boolean settling = false;
		for (Actor actor : actors) {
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
		battle.trainers = trainers;
		if (!settling && local != null && opponent != null) {
			if (battle.grid == null) {
				build(battle, local, opponent, trainers);
			}
			// Trainers walk during a battle (plan §4.6): a home a trainer stands on moves away, and comes back once freed.
			// Only then: choosing again at every step made the Pokémon slide after a walking player (2026-12-07).
			if (battle.grid != null && (crowded(local, trainers) || crowded(opponent, trainers))) {
				for (Actor actor : actors) {
					settleHome(battle.grid, actor, trainers);
				}
			}
			if (battle.grid != null) {
				for (Actor actor : actors) {
					Vec3 rest = actor.motion.rest();
					if (!rest.equals(actor.motion.home()) && !HomeSpot.clearOfTrainers(rest, radius(actor), trainers)) {
						// A trainer walked onto where it rests away from home: it rests on the nearest good spot instead.
						actor.motion.restAt(HomeSpot.settle(rest, actor.local, radius(actor), battle.grid, trainers));
					}
				}
			}
		}
		for (Actor actor : actors) {
			boolean left = actor == local ? localLeft : opponentLeft;
			if (actor.engaged && left) {
				// Its opponent fell or was called back: after a moment, it walks away from close quarters.
				backOff(actor, true, LEFT_PAUSE, "opponent left");
			} else if (actor.engaged && battle.calm > CALM_TICKS && actor.step == null) {
				backOff(actor, true, 0, "calm");
			}
			if (actor.pending != null && --actor.pendingIn <= 0) {
				Runnable pending = actor.pending;
				actor.pending = null;
				pending.run();
			}
			if (actor.step != null && !actor.step.tick(actor.motion)) {
				Step ended = actor.step;
				actor.step = null;
				ended(actor, ended);
			}
			actor.motion.avoid(trainers, HomeSpot.SAFE_RADIUS + radius(actor));
			actor.motion.tick();
			movement.set(actor.entity, actor.motion.shown().subtract(actor.entity.position()));
			BY_ENTITY.put(actor.entity, actor);
		}
		for (Actor actor : actors) {
			turn(actor);
		}
	}

	private static Actor actor(Battle battle, Entity entity, boolean local) {
		Actor actor = battle.actors.get(entity);
		if (actor == null) {
			actor = new Actor(battle, entity, local);
			battle.actors.put(entity, actor);
			battle.grid = null;
		}
		return actor;
	}

	private static double radius(Actor actor) {
		return actor.entity.getBbWidth() / 2.0;
	}

	/**
	 * Whether a trainer stands on the actor's home, or has left the sent-out spot it had to give up. The sent-out spot
	 * itself only counts as crowded when a trainer touches the body ({@link HomeSpot#settleSentOut}).
	 */
	private static boolean crowded(Actor actor, List<Vec3> trainers) {
		double radius = radius(actor);
		Vec3 home = actor.motion.home();
		boolean taken = home.equals(actor.sentOut) ? HomeSpot.touchesTrainer(home, radius, trainers)
				: !HomeSpot.clearOfTrainers(home, radius, trainers);
		return taken || actor.blockedByTrainer && !HomeSpot.touchesTrainer(actor.sentOut, radius, trainers);
	}

	private static void settleHome(FieldGrid grid, Actor actor, List<Vec3> trainers) {
		double radius = radius(actor);
		actor.blockedByTrainer = HomeSpot.touchesTrainer(actor.sentOut, radius, trainers);
		actor.motion.moveHome(HomeSpot.settleSentOut(actor.sentOut, actor.local, radius, grid, trainers));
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
		battle.field = field;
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
			boolean ownWay = actor.motion.moving() && (actor.step == null || !actor.step.facesOpponent());
			wanted = Facing.wanted(shown, actor.motion.lastMove(), ShownPosition.feet(actor.opponent), ownWay, own);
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
	 * A move's animation packet (its start): the user moves as its kind says (plan §8, {@link MovePlan}). True when the
	 * movement takes the move, so that {@code MoveLunge} doesn't play its lunge in place too. {@code category}:
	 * "physical", "special" or "status".
	 */
	public static boolean onMove(Entity user, String move, String category) {
		Actor actor = BY_ENTITY.get(user);
		logTiming("animation " + move + " (" + category + ")", actor != null);
		if (actor == null || actor.opponent == null || actor.fainted) {
			return false;
		}
		actor.battle.calm = 0;
		Actor target = BY_ENTITY.get(actor.opponent);
		java.util.Set<String> tags = MovePlan.tags(move);
		MovePlan.Kind kind = MovePlan.kind(category, tags);
		if (kind == MovePlan.Kind.CHARGE) {
			if (ChargeTurns.charging(user, move, user.level().getGameTime())) {
				// First turn: it charges at home.
				actor.engaged = false;
				play(actor, new Step.BackOff(actor.motion.home()));
				return false;
			}
			// Second turn: it fires.
			kind = MovePlan.fired(category, tags);
		}
		boolean physical = "physical".equals(category);
		if (!physical && kind != MovePlan.Kind.NONE) {
			// A move at range ends close quarters (2026-12-07): its user steps back before it, whether it came in or
			// was come at, and an engaged opponent backs off too.
			if (actor.engaged || target != null && close(actor, target)) {
				backOff(actor, false, 0, "own move at range");
			}
			if (target != null && target.engaged) {
				backOff(target, false, 0, "opponent's move at range");
			}
		}
		switch (kind) {
			case HOME -> {
				// Protect, Substitute: back home first, then it holds.
				actor.engaged = false;
				play(actor, new Step.BackOff(actor.motion.home()));
				return false;
			}
			case DASH -> {
				if (target == null) {
					return false;
				}
				Vec3 contact = Step.contactSpot(actor.motion.shown(), target.motion.shown(), radius(actor), radius(target),
						Step.sideFor(move));
				play(actor, new Step.Dash(contact, tags.contains("priority"), tags.contains("pivot"), tags.contains("recoil"),
						tags.contains("force")));
				return true;
			}
			case STEP -> {
				later(actor, tags, target);
				if (target == null || actor.engaged || close(actor, target)) {
					// Already at close quarters (a physical move from afar): it strikes where it stands.
					return false;
				}
				Vec3 spot = Step.forwardSpot(actor.motion.shown(), target.motion.shown(), STEP_FORWARD,
						STEP_KEEP + radius(actor) + radius(target));
				FieldGrid grid = actor.battle.grid;
				if (grid != null) {
					spot = HomeSpot.settle(spot, actor.local, radius(actor), grid, actor.battle.trainers);
				}
				play(actor, new Step.BackOff(spot));
				return true;
			}
			case PLANT, SELF -> {
				later(actor, tags, target);
				return false;
			}
			default -> {
				return false;
			}
		}
	}

	/** What comes a moment after a move at range began: a pivot heads home, a Roar blows its target to its trainer. */
	private static void later(Actor actor, java.util.Set<String> tags, Actor target) {
		if (tags.contains("pivot")) {
			actor.pending = () -> goHome(actor);
			actor.pendingIn = AFTER_MOVE;
		} else if (tags.contains("force") && target != null) {
			actor.pending = () -> blow(target);
			actor.pendingIn = AFTER_MOVE;
		}
	}

	/** After a choreography: an engaged dash stays; a pivot heads home; a recoil staggers its user. */
	private static void ended(Actor actor, Step step) {
		if (!step.engaged()) {
			return;
		}
		if (step instanceof Step.Dash dash && dash.pivot()) {
			// U-turn, Flip Turn: back toward its trainer for the recall.
			goHome(actor);
			return;
		}
		actor.engaged = true;
		LOG.info("[Showtime anime] {} engaged in close quarters", actor.local ? "local" : "opponent");
		if (step instanceof Step.Dash dash && dash.recoil() && dash.struck() && actor.opponent != null) {
			play(actor, new Step.Stagger(Step.staggerSpot(actor.motion.shown(), ShownPosition.feet(actor.opponent))));
		}
	}

	private static void goHome(Actor actor) {
		actor.engaged = false;
		play(actor, new Step.BackOff(actor.motion.home()));
	}

	/** Blows an actor back toward its trainer, just outside the trainer's safe zone (Roar, Dragon Tail). */
	private static void blow(Actor actor) {
		if (actor.fainted) {
			return;
		}
		List<Vec3> trainers = actor.battle.trainers;
		Vec3 trainer = trainers.size() > (actor.local ? 0 : 1) ? trainers.get(actor.local ? 0 : 1) : null;
		if (trainer == null) {
			return;
		}
		actor.engaged = false;
		play(actor, new Step.Blown(Step.blownSpot(actor.motion.shown(), trainer, HomeSpot.SAFE_RADIUS + radius(actor) + 0.3)));
	}

	/**
	 * A move's hit lands on {@code entity} (Cobblemon's impact cue): it staggers (or, for Dragon Tail, is blown back to
	 * its trainer), and its attacker's dash goes on.
	 */
	public static void onHit(Entity entity) {
		Actor actor = BY_ENTITY.get(entity);
		logTiming("impact", actor != null);
		if (actor == null || actor.opponent == null || actor.fainted) {
			return;
		}
		Actor attacker = BY_ENTITY.get(actor.opponent);
		if (attacker != null && attacker.step != null) {
			attacker.step.hit();
		}
		if (attacker != null && attacker.step instanceof Step.Dash dash && dash.force()) {
			blow(actor);
			return;
		}
		if (actor.step instanceof Step.Blown) {
			// Already blown away (a Roar's cue comes after the blast): a knock-back would have sent it straight back.
			return;
		}
		Vec3 from = attacker != null ? attacker.motion.shown() : ShownPosition.feet(actor.opponent);
		play(actor, new Step.Stagger(Step.staggerSpot(actor.motion.shown(), from)));
	}

	/** A Pokémon is knocked out: it stops where it is, on the ground, and lies there until it is recalled. */
	public static void onKnockOut(Entity entity) {
		Actor actor = BY_ENTITY.get(entity);
		if (actor == null) {
			return;
		}
		actor.fainted = true;
		actor.engaged = false;
		actor.step = null;
		actor.pending = null;
		Vec3 shown = actor.motion.shown();
		// A knock-out during a knock-back's jolt: down to the ground it rested on, not frozen in the air.
		actor.motion.restAt(new Vec3(shown.x, Math.min(shown.y, actor.motion.rest().y), shown.z));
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

	/** Whether two actors are shown in close quarters. */
	private static boolean close(Actor a, Actor b) {
		Vec3 p = a.motion.shown();
		Vec3 q = b.motion.shown();
		return Math.hypot(p.x - q.x, p.z - q.z) < radius(a) + radius(b) + CLOSE;
	}

	/**
	 * Steps an actor back to a launch distance from its opponent, checked against the field; with no field (its opponent
	 * gone), back to its home spot. {@code walk}: at a calm pace, after {@code pause} ticks.
	 */
	private static void backOff(Actor actor, boolean walk, int pause, String why) {
		actor.engaged = false;
		if (actor.fainted) {
			return;
		}
		LOG.info("[Showtime anime] {} backs off ({})", actor.local ? "local" : "opponent", why);
		FieldGrid grid = actor.battle.grid;
		if (grid == null || actor.opponent == null) {
			play(actor, new Step.BackOff(actor.motion.home(), walk, pause));
			return;
		}
		Vec3 opponent = ShownPosition.feet(actor.opponent);
		Actor other = BY_ENTITY.get(actor.opponent);
		double gap = actor.motion.home().distanceTo(other != null ? other.motion.home() : opponent);
		Vec3 spot = Step.backOffSpot(actor.motion.shown(), opponent, Math.max(LAUNCH_MIN, gap * LAUNCH_SHARE));
		play(actor, new Step.BackOff(HomeSpot.settle(spot, actor.local, radius(actor), grid, actor.battle.trainers), walk, pause));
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
		if (actor == null || !actor.motion.moving() || own == null || actor.step != null && !actor.step.walks()) {
			return null;
		}
		return switch (own) {
			case HOVER, FLY -> com.cobblemon.mod.common.entity.PoseType.FLY;
			case FLOAT, SWIM -> com.cobblemon.mod.common.entity.PoseType.SWIM;
			case STAND, WALK -> com.cobblemon.mod.common.entity.PoseType.WALK;
			default -> null;
		};
	}

	/**
	 * Where a side's lasting field effects stand (hazards, screens, tailwind) while its Pokémon move about: that side's
	 * end of the field, not its Pokémon, so spikes no longer followed a Pokémon into close quarters (2026-12-07). Null
	 * when the battle has no field yet (not V3, doubles, still landing): the caller keeps its own anchor.
	 */
	public static Vec3 sideAnchor(BattleStage stage, boolean ally) {
		Battle battle = stage == null ? null : BATTLES.get(stage);
		if (battle == null || battle.field == null) {
			return null;
		}
		return ally ? battle.field.local() : battle.field.opponent();
	}

	/** Disconnect, world change, or another camera chosen: every battle forgets its movement. */
	public static void reset() {
		ChargeTurns.reset();
		BATTLES.clear();
		BY_ENTITY.clear();
		messageAt = 0;
	}
}
