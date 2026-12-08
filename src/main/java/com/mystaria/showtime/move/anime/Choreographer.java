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
 * Moves the Pokémon of each staged battle as in the anime (anime-movement-plan.md §6), with the V3 camera only, in
 * singles and doubles (step 7, 2026-12-08: in doubles every Pokémon goes back to its own place after each move, and the
 * four go round each other). Each Pokémon has its home spot (where it was sent out, corrected when unusable), rests there on
 * the ground, and the watchdog brings it back there after any fault (step 1). A physical move dashes it to its target
 * and it stays there, engaged; the hit knocks the target back. A move at range (either side's), its opponent leaving,
 * or a calm spell makes an engaged Pokémon back off to a launch distance, where it rests (step 2, 2026-12-07). The model
 * faces its opponent, or its way on a long trip, and is drawn walking (or flying) while it moves. Client thread; ticked
 * after {@link ShownPosition#tick}.
 */
public final class Choreographer {

	/** Ticks a Pokémon is left to land after it appears before its home spot is taken (the ball's opening, a fall). */
	static final int SETTLE_TICKS = 20;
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
	/** A ground Pokémon leaps up to a flyer this high at most: a share of its own height, plus a jump. */
	static final double LEAP_SHARE = 1.5;
	static final double LEAP_EXTRA = 1;
	/** How far over its own path's top a leap's arc rises. */
	static final double LEAP_ARC = 1;
	/** Fly, Bounce: this far up out of the frame. Dig, Dive: this far down out of sight. */
	static final double FLY_UP = 14;
	static final double DIG_DOWN = 3;
	/** The second turn of Fly comes down from this high above its target, Phantom Force from this far beside it. */
	static final double SWOOP_FROM = 7;
	static final double FADE_BESIDE = 1.5;
	/** Hidden this long at most (a second turn that never came): it comes back to its rest spot. */
	static final int HIDDEN_LIMIT = 1200;
	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("cobblemon_battle_showtime");
	/** When the last battle message naming a move came: the timings below are measured from it (plan §10, step 2). */
	private static long messageAt;
	/** That message's user and target (null: none named, a spread move in doubles), and its battle. */
	private static String messageUser;
	private static String messageTarget;
	private static BattleStage messageStage;
	/** A move's animation comes well within this after its message; older, the message is someone else's. */
	static final long MESSAGE_FRESH_MS = 4000;
	/** Doubles: a Pokémon turns to the ally its move is used on this long. */
	static final int LOOK_TICKS = 40;
	/** Doubles: a moment at the end of a move before heading back to its place; after a blow, it walks back. */
	static final int HOME_PAUSE = 8;
	static final int BLOWN_PAUSE = 20;
	/** Doubles: a move on its ally steps toward it, never closer than this beyond both bodies. */
	static final double ALLY_KEEP = 1.2;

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
		/** In the air or on the ground (plan §7), and the layer it was shown in last. */
		AirLayer layer = new AirLayer(false);
		boolean wasInAir;
		/** Cobblemon makes it fly: drawn hovering, flying while it moves. A levitating one keeps its own poses. */
		boolean flies;
		/** It swims and can't walk: water cells are its ground. */
		boolean swims;
		/** Out of sight between the two turns of Fly, Dig or Phantom Force. */
		boolean hidden;
		int hiddenAge;
		/** The move it used last: Smack Down's hit grounds its target. */
		String lastMove;
		/** The floor under its sent-out spot, for a spot of the field with no floor found. */
		double ground;
		/** Doubles: the foe it faces (its last move's target, or the one that last attacked it); null: the nearest. */
		Entity target;
		/** Its last move's target among the actors (a foe), or null: a "missed" message is about it. */
		Actor aimed;
		/** Who used the last move on it: the hit staggers it away from that one. */
		Actor attackedBy;
		/** Doubles: an ally its move was used on, faced for a moment. */
		Entity lookAt;
		int lookTicks;

		Actor(Battle battle, Entity entity, boolean local) {
			this.battle = battle;
			this.entity = entity;
			this.local = local;
			this.sentOut = entity.position();
			this.ground = sentOut.y;
			this.motion = new ActorMotion(sentOut);
		}

		/** Its last move missed: a dash doesn't stay in contact with a target that dodged. */
		boolean missed;
		/** Its layer has been read (see {@link #classify}). */
		boolean classified;

		/**
		 * Its layer, from what Cobblemon says of its species: read as soon as the client knows its species, so that a
		 * flyer comes out of its ball in the air, not on the ground and then up (2026-12-07). {@code last}: read it
		 * anyway (a walker) when the species is still unknown. Returns whether it was read.
		 */
		boolean classify(boolean last) {
			if (!last && !knowsSpecies()) {
				return false;
			}
			boolean canFly = false;
			boolean levitates = false;
			boolean canSwim = false;
			boolean canWalk = true;
			if (entity instanceof com.cobblemon.mod.common.entity.pokemon.PokemonEntity pokemon) {
				try {
					var moving = pokemon.getBehaviour().getMoving();
					canFly = moving.getFly().getCanFly();
					canSwim = moving.getSwim().getCanSwimInWater();
					canWalk = moving.getWalk().getCanWalk();
					// Also hovering or flying as the server poses it: a flyer, whatever the data says.
					var pose = pokemon.getEntityData().get(com.cobblemon.mod.common.entity.pokemon.PokemonEntity.getPOSE_TYPE());
					canFly |= pose == com.cobblemon.mod.common.entity.PoseType.HOVER
							|| pose == com.cobblemon.mod.common.entity.PoseType.FLY;
					for (var ability : pokemon.getForm().getAbilities()) {
						levitates |= "levitate".equals(ability.getTemplate().getName());
					}
				} catch (RuntimeException e) {
					// A form without behaviour data: a walker, as before.
				}
				// On a server the client gets no behaviour data at all: the table built from Cobblemon's files decides.
				try {
					String id = pokemon.getPokemon().getSpecies().getResourceIdentifier().getPath();
					canFly |= AirSpecies.flies(id);
					levitates |= AirSpecies.levitates(id);
				} catch (RuntimeException e) {
					// No species yet: as above.
				}
			}
			this.flies = canFly;
			this.swims = canSwim && !canWalk;
			this.layer = new AirLayer(canFly || levitates);
			this.wasInAir = layer.inAir();
			String species = entity instanceof com.cobblemon.mod.common.entity.pokemon.PokemonEntity pokemon
					? pokemon.getPokemon().getSpecies().getName() : "?";
			LOG.info("[Showtime anime] {} {} sent out: {}", local ? "local" : "opponent", species,
					layer.inAir() ? (canFly ? "flies" : "levitates") : swims ? "swims" : "walks");
			return true;
		}

		private boolean knowsSpecies() {
			try {
				return entity instanceof com.cobblemon.mod.common.entity.pokemon.PokemonEntity pokemon
						&& pokemon.getPokemon().getSpecies().getResourceIdentifier() != null;
			} catch (RuntimeException e) {
				return false;
			}
		}
	}

	private static final class Battle {
		final BattleStage stage;
		/** Two Pokémon a side seen at least once: doubles rules from then on (a knock-out leaves one for a while). */
		boolean doubles;
		final Map<Entity, Actor> actors = new IdentityHashMap<>();
		FieldGrid grid;
		/** The last field built: kept while the grid is rebuilt (a switch, a knock-out), so the field effects don't jump. */
		BattleField field;
		List<Vec3> trainers = List.of();
		/** Ticks since the last move in this battle. */
		int calm;
		/** Pokémon no longer active but still drawn (going back into their ball): kept where they were shown. */
		final Map<Entity, Actor> leaving = new IdentityHashMap<>();

		Battle(BattleStage stage) {
			this.stage = stage;
		}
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
			Battle battle = BATTLES.computeIfAbsent(stage, Battle::new);
			List<Entity> mine = present(stage.activePokemons(true));
			List<Entity> theirs = present(stage.activePokemons(false));
			if (movement == null || mine.size() > 2 || theirs.size() > 2) {
				// Singles and doubles only: bigger battles keep today's still Pokémon.
				if (movement != null) {
					movement.clear();
				}
				battle.actors.clear();
				battle.leaving.clear();
				battle.grid = null;
				battle.field = null;
				continue;
			}
			if (mine.size() > 1 || theirs.size() > 1) {
				battle.doubles = true;
			}
			// One side may be empty for a while (a knock-out, a switch): the other stays where it is shown. Dropping it
			// then snapped it back to its entity, like a teleport (2026-12-07).
			update(stage, battle, movement, mine, theirs);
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

	/** One battle's tick; {@code mine} or {@code theirs} is empty while that side has no Pokémon out. */
	private static void update(BattleStage stage, Battle battle, BattleMovement<Entity> movement, List<Entity> mine,
			List<Entity> theirs) {
		Iterator<Map.Entry<Entity, Actor>> it = battle.actors.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Entity, Actor> entry = it.next();
			Entity entity = entry.getKey();
			if (!active(entity, mine, theirs) || entity.isRemoved()) {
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
			if (entity.isRemoved() || active(entity, mine, theirs) || ++actor.age > LEAVING_TICKS) {
				if (!active(entity, mine, theirs)) {
					movement.forget(entity);
				}
				gone.remove();
				continue;
			}
			movement.set(entity, actor.motion.shown().subtract(entity.position()));
			BY_ENTITY.put(entity, actor);
		}
		List<Actor> locals = new ArrayList<>(mine.size());
		for (Entity entity : mine) {
			locals.add(actor(battle, entity, true));
		}
		List<Actor> opponents = new ArrayList<>(theirs.size());
		for (Entity entity : theirs) {
			opponents.add(actor(battle, entity, false));
		}
		List<Actor> actors = new ArrayList<>(locals);
		actors.addAll(opponents);
		// Singles: whether its opponent fell or was called back since the last tick (it then leaves close quarters).
		java.util.Set<Actor> left = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
		if (battle.doubles) {
			for (Actor actor : locals) {
				actor.opponent = foe(actor, opponents);
			}
			for (Actor actor : opponents) {
				actor.opponent = foe(actor, locals);
			}
		} else {
			Entity theirsOne = theirs.isEmpty() ? null : theirs.get(0);
			Entity mineOne = mine.isEmpty() ? null : mine.get(0);
			for (Actor actor : actors) {
				Entity opposite = actor.local ? theirsOne : mineOne;
				if (actor.opponent != null && actor.opponent != opposite) {
					left.add(actor);
				}
				actor.opponent = opposite;
			}
		}
		battle.calm++;
		boolean settling = false;
		for (Actor actor : actors) {
			if (actor.age < SETTLE_TICKS) {
				// Still landing: the home follows the entity, shown where it really is.
				actor.age++;
				actor.sentOut = actor.entity.position();
				if (!actor.classified) {
					actor.classified = actor.classify(actor.age == SETTLE_TICKS);
				}
				// A flyer comes out at its flying height (the field's ceiling, once surveyed, may bring it a little lower).
				actor.motion.placeAt(actor.layer.inAir()
						? actor.sentOut.add(0, AirLayer.height(actor.entity.getBbHeight()), 0) : actor.sentOut);
				settling = true;
			}
		}
		List<Vec3> trainers = new ArrayList<>(2);
		trainers.add(stage.trainerPosition(true));
		trainers.add(stage.trainerPosition(false));
		battle.trainers = trainers;
		if (!settling && !locals.isEmpty() && !opponents.isEmpty()) {
			if (battle.grid == null) {
				build(battle, locals, opponents, trainers);
			}
			// Trainers walk during a battle (plan §4.6): a home a trainer stands on moves away, and comes back once freed.
			// Only then: choosing again at every step made the Pokémon slide after a walking player (2026-12-07).
			boolean crowded = false;
			for (Actor actor : actors) {
				crowded |= crowded(actor, trainers);
			}
			if (battle.grid != null && crowded) {
				for (Actor actor : actors) {
					settleHome(battle.grid, actor, trainers);
				}
			}
			if (battle.grid != null) {
				for (Actor actor : actors) {
					Vec3 rest = actor.motion.rest();
					if (!rest.equals(actor.motion.home()) && !HomeSpot.clearOfTrainers(rest, radius(actor), trainers)) {
						// A trainer walked onto where it rests away from home: it rests on the nearest good spot instead.
						actor.motion.restAt(settle(actor, rest));
					}
				}
			}
		}
		for (Actor actor : actors) {
			if (actor.engaged && left.contains(actor)) {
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
			if (actor.hidden && ++actor.hiddenAge > HIDDEN_LIMIT) {
				// Its second turn never came: back from out of sight to where it rests.
				unhide(actor);
				actor.motion.restAt(atLayer(actor, actor.motion.home()));
			}
			if (actor.lookTicks > 0 && --actor.lookTicks == 0) {
				actor.lookAt = null;
			}
			avoid(actor, actors, trainers);
			actor.motion.tick();
			Vec3 offset = actor.motion.shown().subtract(actor.entity.position());
			if (actor.layer.inAir() && !actor.fainted && !actor.hidden) {
				offset = offset.add(0, AirLayer.bob(actor.entity.tickCount, actor.entity.getUUID().hashCode()), 0);
			}
			movement.set(actor.entity, offset);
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

	private static boolean active(Entity entity, List<Entity> mine, List<Entity> theirs) {
		return mine.contains(entity) || theirs.contains(entity);
	}

	/** Doubles: the foe an actor faces, its target when still out, else the nearest one standing. */
	private static Entity foe(Actor actor, List<Actor> foes) {
		Actor nearest = null;
		double best = Double.MAX_VALUE;
		for (Actor foe : foes) {
			if (foe.entity == actor.target) {
				return foe.entity;
			}
			double d = foe.motion.shown().distanceToSqr(actor.motion.shown()) + (foe.fainted ? 1.0E4 : 0);
			if (d < best) {
				best = d;
				nearest = foe;
			}
		}
		actor.target = null;
		return nearest == null ? null : nearest.entity;
	}

	/**
	 * The zones its path goes round: the trainers' safe zones and, in doubles, the other Pokémon's bodies (plan §10, step
	 * 7) but the one it dashes at, and none out of sight.
	 */
	private static void avoid(Actor actor, List<Actor> actors, List<Vec3> trainers) {
		double own = radius(actor);
		if (!actor.battle.doubles) {
			actor.motion.avoid(trainers, HomeSpot.SAFE_RADIUS + own);
			return;
		}
		List<Vec3> centres = new ArrayList<>(trainers);
		List<Double> radii = new ArrayList<>();
		for (int i = 0; i < trainers.size(); i++) {
			radii.add(HomeSpot.SAFE_RADIUS + own);
		}
		for (Actor other : actors) {
			if (other == actor || other.hidden || actor.step instanceof Step.Dash && other.entity == actor.opponent) {
				continue;
			}
			centres.add(other.motion.shown());
			radii.add(own + radius(other));
		}
		actor.motion.avoid(centres, radii.stream().mapToDouble(Double::doubleValue).toArray());
	}

	/** A Pokémon's size: its height or its width, the bigger. */
	private static double size(Entity entity) {
		return Math.max(entity.getBbHeight(), entity.getBbWidth());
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
		FieldGrid.Cell under = grid.cellAt(actor.sentOut);
		if (under != null && !Double.isNaN(under.floor()) && !under.water()) {
			actor.ground = under.floor();
		}
		actor.blockedByTrainer = HomeSpot.touchesTrainer(actor.sentOut, radius, trainers);
		actor.motion.moveHome(atLayer(actor, HomeSpot.settleSentOut(actor.sentOut, actor.local, radius, grid, trainers,
				actor.layer.inAir(), actor.swims)));
	}

	/** The ground under a spot: its cell's floor; on water, or with no floor found, the height it was sent out at. */
	private static double groundAt(Actor actor, Vec3 spot) {
		FieldGrid grid = actor.battle.grid;
		FieldGrid.Cell cell = grid == null ? null : grid.cellAt(spot);
		if (cell == null || Double.isNaN(cell.floor())) {
			return actor.ground;
		}
		// A water cell's floor is its bed: a swimmer stays at the height it was put in the water.
		return cell.water() ? Math.max(cell.floor(), actor.sentOut.y) : cell.floor();
	}

	/**
	 * A spot at the actor's layer: in the air, its flying height above the ground there; on the ground, brought down
	 * when it was left in the air (a leap, a landing), else kept.
	 */
	private static Vec3 atLayer(Actor actor, Vec3 spot) {
		double ground = groundAt(actor, spot);
		FieldGrid.Cell cell = actor.battle.grid == null ? null : actor.battle.grid.cellAt(spot);
		if (actor.layer.inAir()) {
			double height = AirLayer.height(actor.entity.getBbHeight());
			if (cell != null) {
				// Under a ceiling it flies lower, never into it.
				height = Math.min(height, Math.max(0.3, cell.headroom() - actor.entity.getBbHeight() - 0.3));
			}
			return new Vec3(spot.x, ground + height, spot.z);
		}
		boolean water = cell != null && cell.water();
		return water || spot.y - ground > HomeSpot.AIRBORNE ? new Vec3(spot.x, ground, spot.z) : spot;
	}

	/** A knock-back's spot, shortened when it would leave the field (a wall, the stands): it then barely moves. */
	private static Vec3 withinField(Actor actor, Vec3 spot) {
		FieldGrid grid = actor.battle.grid;
		Vec3 shown = actor.motion.shown();
		if (grid == null || grid.inside(spot)) {
			return spot;
		}
		Vec3 half = shown.lerp(spot, 0.5);
		return grid.inside(half) ? half : new Vec3(shown.x, spot.y, shown.z);
	}

	/** A spot checked against the field (plan §5) for this actor, at its layer. */
	private static Vec3 settle(Actor actor, Vec3 spot) {
		FieldGrid grid = actor.battle.grid;
		Vec3 layered = atLayer(actor, spot);
		if (grid == null) {
			return layered;
		}
		return atLayer(actor, HomeSpot.settle(layered, actor.local, radius(actor), grid, actor.battle.trainers,
				actor.layer.inAir(), actor.swims));
	}

	/**
	 * After a move that may have changed an actor's layer (Roost, Smack Down, Gravity...): its home and rest spot move
	 * to the new layer, and, at rest, it lands or takes off at once; a step playing ends at the new rest spot.
	 */
	private static void relayer(Actor actor) {
		boolean air = actor.layer.inAir();
		if (air == actor.wasInAir || actor.fainted) {
			return;
		}
		actor.wasInAir = air;
		actor.engaged = false;
		LOG.info("[Showtime anime] {} {}", actor.local ? "local" : "opponent", air ? "takes off" : "lands");
		actor.motion.moveHome(atLayer(actor, actor.motion.home()));
		if (actor.hidden) {
			return;
		}
		Vec3 rest = atLayer(actor, actor.motion.rest());
		actor.motion.moveRest(rest);
		if (actor.step == null) {
			play(actor, new Step.BackOff(rest));
		}
	}

	private static void relayerAll(Battle battle) {
		for (Actor each : battle.actors.values()) {
			relayer(each);
		}
	}

	private static void unhide(Actor actor) {
		actor.hidden = false;
		actor.hiddenAge = 0;
	}

	/**
	 * The field from both sent-out spots and its cells (plan §5), then each home spot checked against them. Built again
	 * only when a Pokémon comes in: the trainers' moves change the homes, not the cells.
	 */
	private static void build(Battle battle, List<Actor> locals, List<Actor> opponents, List<Vec3> trainers) {
		Minecraft mc = Minecraft.getInstance();
		// In doubles, each side stands at the middle of its Pokémon.
		Actor local = locals.get(0);
		Actor opponent = opponents.get(0);
		List<Actor> all = new ArrayList<>(locals);
		all.addAll(opponents);
		BattleField field = BattleField.between(middle(locals), middle(opponents), local.entity, opponent.entity);
		if (field == null || mc.level == null) {
			battle.grid = null;
			return;
		}
		// The survey (2026-12-07): sized from the battle, then cut down to the flat ground the Pokémon stand on.
		Vec3 localTrainer = trainers.get(0);
		Vec3 opponentTrainer = trainers.get(1);
		double trainerGap = localTrainer != null && opponentTrainer != null
				? Math.hypot(localTrainer.x - opponentTrainer.x, localTrainer.z - opponentTrainer.z) : field.gap();
		double biggest = 0;
		double tallest = 0;
		double groundY = Double.MAX_VALUE;
		List<Vec3> spots = new ArrayList<>(all.size());
		for (Actor actor : all) {
			biggest = Math.max(biggest, size(actor.entity));
			tallest = Math.max(tallest, actor.entity.getBbHeight());
			groundY = Math.min(groundY, actor.sentOut.y);
			spots.add(actor.sentOut);
		}
		double halfLength = FieldGrid.halfLength(trainerGap, field.gap(), biggest);
		double halfWidth = FieldGrid.halfWidth(trainerGap, biggest);
		FieldGrid grid = FieldGrid.build(field, halfLength, halfWidth, groundY, new WorldGround(mc.level));
		int kept = grid.keepConnected(spots, groundY, Math.min(3, Math.max(1.5, tallest)));
		LOG.info("[Showtime anime] field surveyed: trainers {} apart, Pokémon {} apart, biggest {}, {} x {} blocks, {} of {} cells kept",
				String.format("%.1f", trainerGap), String.format("%.1f", field.gap()), String.format("%.1f", biggest),
				String.format("%.0f", halfLength * 2), String.format("%.0f", halfWidth * 2), kept, grid.size());
		battle.grid = grid;
		battle.field = field;
		for (Actor actor : all) {
			settleHome(battle.grid, actor, trainers);
		}
	}

	private static Vec3 middle(List<Actor> actors) {
		Vec3 sum = Vec3.ZERO;
		for (Actor actor : actors) {
			sum = sum.add(actor.sentOut);
		}
		return sum.scale(1.0 / actors.size());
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
		if (actor.lookAt != null && !actor.lookAt.isRemoved() && !actor.motion.moving()) {
			// Doubles: turned to the ally its move is used on.
			actor.yaw = Facing.turn(actor.yaw, Facing.wanted(shown, Vec3.ZERO, ShownPosition.feet(actor.lookAt), false, own),
					Facing.TURN_SPEED);
			return;
		}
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
		if (actor == null || actor.fainted || !actor.battle.doubles && actor.opponent == null) {
			return false;
		}
		actor.battle.calm = 0;
		actor.lookAt = null;
		actor.lookTicks = 0;
		Actor target;
		boolean spread = false;
		Actor ally = null;
		if (actor.battle.doubles) {
			// Doubles (step 7): the target named by the move's message; with no message (a battle seen from afar), the
			// nearest foe. A message naming none: a move on every foe (Earthquake, Rock Slide), played in place.
			Aim aim = aim(actor);
			Actor named = aim.entity() == null ? null : BY_ENTITY.get(aim.entity());
			target = null;
			if (!aim.known()) {
				target = actor.opponent == null ? null : BY_ENTITY.get(actor.opponent);
			} else if (named == null || named == actor) {
				spread = aim.entity() == null;
			} else if (named.local == actor.local) {
				ally = named;
			} else {
				target = named;
			}
			if (target != null) {
				actor.target = target.entity;
				actor.opponent = target.entity;
				// The one attacked turns to its attacker.
				target.target = actor.entity;
			}
		} else {
			target = BY_ENTITY.get(actor.opponent);
		}
		actor.aimed = target;
		if (target != null) {
			target.attackedBy = actor;
		}
		if (spread) {
			for (Actor each : actor.battle.actors.values()) {
				if (each.local != actor.local && !each.fainted) {
					each.attackedBy = actor;
				}
			}
		}
		if (ally != null) {
			ally.attackedBy = actor;
			actor.lookAt = ally.entity;
			actor.lookTicks = LOOK_TICKS;
		}
		java.util.Set<String> tags = MovePlan.tags(move);
		MovePlan.Kind kind = MovePlan.kind(category, tags);
		actor.lastMove = move;
		actor.missed = false;
		lastUser = actor;
		// The layers first (plan §7): Gravity wears off, Roost lands its user, Magnet Rise lifts it...
		for (Actor each : actor.battle.actors.values()) {
			each.layer.anyMove();
			if ("gravity".equals(move)) {
				each.layer.gravity();
			}
		}
		actor.layer.ownMove(move);
		if (target != null) {
			target.layer.targetedBy(move);
		}
		String way = AirLayer.semiWay(move);
		if (actor.hidden && way == null) {
			// Another move while out of sight (made to switch moves): back where it rests.
			unhide(actor);
			actor.motion.restAt(atLayer(actor, actor.motion.home()));
		}
		relayerAll(actor.battle);
		if (way != null) {
			return semi(actor, target, move, way, tags);
		}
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
		if (actor.battle.doubles && target == null && (kind == MovePlan.Kind.DASH || kind == MovePlan.Kind.STEP)) {
			if (ally != null && !"status".equals(category)) {
				// An attack on its ally (Beat Up, Pollen Puff): a step toward it, then back to its place; never close
				// quarters with an ally.
				Vec3 spot = Step.forwardSpot(actor.motion.shown(), ally.motion.shown(), STEP_FORWARD,
						ALLY_KEEP + radius(actor) + radius(ally));
				play(actor, new Step.BackOff(settle(actor, spot)));
				return true;
			}
			// A move on every foe, or no foe to aim at: in place (2026-12-08).
			return false;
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
				dash(actor, target, move, tags, tags.contains("priority"));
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
				play(actor, new Step.BackOff(settle(actor, spot)));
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

	/**
	 * A physical dash to contact (plan §7, §8). Between the ground and the air: a ground attacker leaps in an arc to a
	 * flyer (a flyer too high for its leap swoops down to meet it), a flyer dives onto a ground target; either goes back
	 * to its distance after the hit, never staying in contact across layers.
	 */
	private static void dash(Actor actor, Actor target, String move, java.util.Set<String> tags, boolean fast) {
		Vec3 contact = Step.contactSpot(actor.motion.shown(), target.motion.shown(), radius(actor), radius(target),
				Step.sideFor(move));
		boolean userAir = actor.layer.inAir();
		boolean targetAir = target.layer.inAir() && !target.hidden;
		Vec3 via = null;
		if (!userAir && targetAir) {
			double ground = groundAt(actor, actor.motion.shown());
			double reach = ground + actor.entity.getBbHeight() * LEAP_SHARE + LEAP_EXTRA;
			if (contact.y > reach) {
				// Too high for its leap: the flyer comes down to meet it on the impact, then climbs back.
				contact = new Vec3(contact.x, reach, contact.z);
				Vec3 low = target.motion.shown();
				play(target, new Step.Swoop(new Vec3(low.x, reach, low.z)));
			}
			via = Step.arcPoint(actor.motion.shown(), contact, LEAP_ARC);
		}
		play(actor, new Step.Dash(contact, fast, tags.contains("pivot"), tags.contains("recoil"), tags.contains("force"),
				via, userAir != targetAir));
	}

	/**
	 * Fly, Dig, Phantom Force (plan §7): on the first turn, out of sight (up out of the frame, down into the ground,
	 * faded out); on the second, it reappears above, under or beside its target and strikes.
	 */
	private static boolean semi(Actor actor, Actor target, String move, String way, java.util.Set<String> tags) {
		actor.engaged = false;
		if (ChargeTurns.charging(actor.entity, move, actor.entity.level().getGameTime())) {
			Vec3 shown = actor.motion.shown();
			switch (way) {
				case "up" -> play(actor, new Step.Vanish(shown.add(0, FLY_UP, 0)));
				case "down" -> play(actor, new Step.Vanish(shown.add(0, -DIG_DOWN, 0)));
				default -> {
					actor.step = null;
					actor.motion.restAt(shown);
					actor.hidden = true;
				}
			}
			actor.hiddenAge = 0;
			LOG.info("[Showtime anime] {} out of sight ({})", actor.local ? "local" : "opponent", move);
			return true;
		}
		boolean wasHidden = actor.hidden;
		unhide(actor);
		if (target == null) {
			actor.motion.restAt(atLayer(actor, actor.motion.home()));
			return false;
		}
		Vec3 aim = target.motion.shown();
		Vec3 contact = Step.contactSpot(actor.motion.shown(), aim, radius(actor), radius(target), Step.sideFor(move));
		if (wasHidden) {
			Vec3 from = switch (way) {
				case "up" -> contact.add(0, SWOOP_FROM, 0);
				case "down" -> new Vec3(contact.x, groundAt(target, aim) - DIG_DOWN, contact.z);
				default -> {
					Vec3 across = contact.subtract(aim);
					double length = Math.hypot(across.x, across.z);
					yield length < 1.0E-6 ? contact.add(FADE_BESIDE, 0, 0)
							: contact.add(-across.z / length * FADE_BESIDE, 0, across.x / length * FADE_BESIDE);
				}
			};
			actor.motion.jumpTo(from);
		}
		dash(actor, target, move, tags, true);
		return true;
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
		if (step instanceof Step.Vanish) {
			actor.hidden = true;
			actor.hiddenAge = 0;
			return;
		}
		if (actor.battle.doubles) {
			endedInDoubles(actor, step);
			return;
		}
		if (!step.engaged()) {
			return;
		}
		if (step instanceof Step.Dash dash && dash.pivot()) {
			// U-turn, Flip Turn: back toward its trainer for the recall.
			goHome(actor);
			return;
		}
		if (step instanceof Step.Dash && actor.missed) {
			// Its target dodged: nothing to stay in contact with.
			backOff(actor, false, 0, "missed");
			return;
		}
		if (step instanceof Step.Dash dash && dash.across()) {
			// No close quarters between the ground and the air: back to its distance, at its own layer (2026-12-07). From
			// a leap, one time in two it drops straight down and runs back along the ground instead of leaping back.
			if (dash.leapt() && !actor.layer.inAir() && java.util.concurrent.ThreadLocalRandom.current().nextBoolean()) {
				drop(actor);
			} else {
				backOff(actor, false, 0, "across layers");
			}
			return;
		}
		actor.engaged = true;
		LOG.info("[Showtime anime] {} engaged in close quarters", actor.local ? "local" : "opponent");
		if (step instanceof Step.Dash dash && dash.recoil() && dash.struck() && actor.opponent != null) {
			play(actor, new Step.Stagger(withinField(actor, Step.staggerSpot(actor.motion.shown(), ShownPosition.feet(actor.opponent)))));
		}
	}

	/**
	 * Doubles (2026-12-08): back to its own place after every move, never resting in close quarters with four Pokémon
	 * about. A recoil staggers it first; from a leap, one time in two it drops and runs back.
	 */
	private static void endedInDoubles(Actor actor, Step step) {
		if (actor.fainted || actor.hidden) {
			return;
		}
		Vec3 home = actor.motion.home();
		if (step instanceof Step.Dash dash && dash.engaged()) {
			if (dash.across() && dash.leapt() && !actor.layer.inAir() && java.util.concurrent.ThreadLocalRandom.current().nextBoolean()) {
				drop(actor);
				return;
			}
			if (dash.recoil() && dash.struck() && actor.opponent != null) {
				actor.motion.moveRest(home);
				play(actor, new Step.Stagger(withinField(actor, Step.staggerSpot(actor.motion.shown(), ShownPosition.feet(actor.opponent)))));
				return;
			}
		}
		if (!actor.motion.rest().equals(home)) {
			boolean blown = step instanceof Step.Blown;
			actor.engaged = false;
			play(actor, new Step.BackOff(home, blown, blown ? BLOWN_PAUSE : HOME_PAUSE));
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
		play(actor, new Step.Blown(settle(actor,
				Step.blownSpot(actor.motion.shown(), trainer, HomeSpot.SAFE_RADIUS + radius(actor) + 0.3))));
	}

	/**
	 * A move's hit lands on {@code entity} (Cobblemon's impact cue): it staggers (or, for Dragon Tail, is blown back to
	 * its trainer), and its attacker's dash goes on.
	 */
	public static void onHit(Entity entity) {
		Actor actor = BY_ENTITY.get(entity);
		logTiming("impact", actor != null);
		if (actor == null || actor.fainted || !actor.battle.doubles && actor.opponent == null) {
			return;
		}
		Actor attacker;
		if (actor.battle.doubles) {
			// Hit by whoever used the last move on it (a foe, or its ally), still out.
			attacker = actor.attackedBy != null && BY_ENTITY.get(actor.attackedBy.entity) == actor.attackedBy ? actor.attackedBy : null;
			if (attacker == null && actor.opponent == null) {
				return;
			}
		} else {
			attacker = BY_ENTITY.get(actor.opponent);
		}
		if (attacker != null && attacker.step != null) {
			attacker.step.hit();
		}
		if (attacker != null) {
			actor.layer.hitBy(attacker.lastMove);
			relayer(actor);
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
		play(actor, new Step.Stagger(withinField(actor, Step.staggerSpot(actor.motion.shown(), from))));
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
		unhide(actor);
		Vec3 shown = actor.motion.shown();
		double ground = groundAt(actor, shown);
		// A flyer falls to the ground under it; a knock-out during a knock-back's jolt comes down to where it rested.
		double y = actor.layer.inAir() || shown.y - ground > HomeSpot.AIRBORNE ? ground : Math.min(shown.y, actor.motion.rest().y);
		Vec3 fallen = new Vec3(shown.x, y, shown.z);
		actor.motion.restAt(fallen);
		actor.motion.shove(fallen);
	}

	/** The actor whose move started last: a "missed" message is about it. */
	private static Actor lastUser;

	/**
	 * Cobblemon's "But it missed." (it names no one): the last move's target dodges, jumping aside as the attack would
	 * land (2026-12-07).
	 */
	public static void onMissed() {
		Actor user = lastUser;
		if (user == null || BY_ENTITY.get(user.entity) != user) {
			return;
		}
		// Doubles: the foe its move aimed at (none for a move on every foe: no telling which one it missed).
		Actor target = user.battle.doubles ? user.aimed : user.opponent == null ? null : BY_ENTITY.get(user.opponent);
		if (target == null || BY_ENTITY.get(target.entity) != target || target.fainted || target.hidden) {
			return;
		}
		LOG.info("[Showtime anime] {} dodges", target.local ? "local" : "opponent");
		Vec3 from = user.motion.shown();
		Vec3 at = target.motion.shown();
		int side = java.util.concurrent.ThreadLocalRandom.current().nextBoolean() ? 1 : -1;
		Vec3 spot = withinField(target, Step.dodgeSpot(at, from, side));
		if (spot.distanceTo(at) < Step.Dodge.DISTANCE * 0.5) {
			spot = withinField(target, Step.dodgeSpot(at, from, -side));
		}
		user.missed = true;
		target.engaged = false;
		play(target, new Step.Dodge(spot, dodgeWait(user, at)));
	}

	/**
	 * Ticks before the dodge: at once, but for a dash still on its way, which it waits for. Cobblemon sends "missed" only
	 * once the move's effects are over, right when the hit would have landed (measured 2026-12-08: 1.3 s after a generic
	 * move's animation, its impact at 1.2 s): any wait on top made the dodge come after the attack.
	 */
	static int dodgeWait(boolean dashing, double distance) {
		if (!dashing) {
			return 0;
		}
		return (int) Math.round(Math.max(0, distance - 1.5) / ActorMotion.SPEED_MAX);
	}

	private static int dodgeWait(Actor user, Vec3 target) {
		return dodgeWait(user.step instanceof Step.Dash, user.motion.shown().distanceTo(target));
	}

	/**
	 * A battle message naming a move ({@code target}: the Pokémon it names as the target, null when none): the timings of
	 * what follows are measured from it, and in doubles its animation aims at that target.
	 */
	public static void onMoveMessage(String user, String target) {
		if (BY_ENTITY.isEmpty()) {
			return;
		}
		messageUser = user;
		messageTarget = target;
		messageStage = com.mystaria.showtime.battle.BattleCameraDirector.stage();
		long now = System.currentTimeMillis();
		if (messageAt != 0) {
			LOG.info("[Showtime anime timing] next move message +{} ms", now - messageAt);
		}
		messageAt = now;
		LOG.info("[Showtime anime timing] move message ({})", user);
	}

	/** What a move's message said of its target: {@code known} false with no fresh message about this user. */
	private record Aim(boolean known, Entity entity) {
	}

	private static Aim aim(Actor actor) {
		BattleStage stage = messageStage;
		if (messageUser == null || stage != actor.battle.stage || System.currentTimeMillis() - messageAt > MESSAGE_FRESH_MS
				|| stage.pokemonAt(messageUser) != actor.entity) {
			return new Aim(false, null);
		}
		messageUser = null;
		return new Aim(true, messageTarget == null ? null : stage.pokemonAt(messageTarget));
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
		if (actor.fainted || actor.hidden) {
			return;
		}
		LOG.info("[Showtime anime] {} backs off ({})", actor.local ? "local" : "opponent", why);
		play(actor, new Step.BackOff(launchSpot(actor), walk, pause));
	}

	/** After a leap up to a flyer: straight down to the ground under it, then back to its distance along the ground. */
	private static void drop(Actor actor) {
		actor.engaged = false;
		if (actor.fainted || actor.hidden) {
			return;
		}
		LOG.info("[Showtime anime] {} drops back to the ground", actor.local ? "local" : "opponent");
		Vec3 shown = actor.motion.shown();
		play(actor, new Step.Drop(new Vec3(shown.x, groundAt(actor, shown), shown.z), launchSpot(actor)));
	}

	/** Where it backs off to: a launch distance from its opponent, checked against the field (home with no field). */
	private static Vec3 launchSpot(Actor actor) {
		if (actor.battle.grid == null || actor.opponent == null || actor.battle.doubles) {
			// Doubles: its place is its home (2026-12-08).
			return actor.motion.home();
		}
		Vec3 opponent = ShownPosition.feet(actor.opponent);
		Actor other = BY_ENTITY.get(actor.opponent);
		double gap = actor.motion.home().distanceTo(other != null ? other.motion.home() : opponent);
		Vec3 spot = Step.backOffSpot(actor.motion.shown(), opponent, Math.max(LAUNCH_MIN, gap * LAUNCH_SHARE));
		return settle(actor, spot);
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
		if (actor == null || own == null || actor.fainted) {
			return null;
		}
		boolean moving = actor.motion.moving() && (actor.step == null || actor.step.walks());
		boolean air = own == com.cobblemon.mod.common.entity.PoseType.HOVER || own == com.cobblemon.mod.common.entity.PoseType.FLY;
		if (actor.flies && actor.layer.inAir()) {
			// Shown in the air while its entity may stand: hovering, flying on its way (plan §7).
			return moving ? com.cobblemon.mod.common.entity.PoseType.FLY : com.cobblemon.mod.common.entity.PoseType.HOVER;
		}
		if (actor.flies && air) {
			// Landed (Roost, Smack Down) while its entity hovers: standing, walking on its way.
			return moving ? com.cobblemon.mod.common.entity.PoseType.WALK : com.cobblemon.mod.common.entity.PoseType.STAND;
		}
		if (!moving) {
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

	/** Whether a battling Pokémon is out of sight (between the two turns of Fly, Dig, Phantom Force): not drawn. */
	public static boolean hidden(Entity entity) {
		Actor actor = BY_ENTITY.get(entity);
		return actor != null && actor.hidden;
	}

	/** Disconnect, world change, or another camera chosen: every battle forgets its movement. */
	public static void reset() {
		ChargeTurns.reset();
		BATTLES.clear();
		BY_ENTITY.clear();
		messageAt = 0;
		messageUser = null;
		messageTarget = null;
		messageStage = null;
		lastUser = null;
	}
}
