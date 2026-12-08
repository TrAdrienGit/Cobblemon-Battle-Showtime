package com.mystaria.showtime.battle;

import java.util.List;
import java.util.Random;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import com.mystaria.showtime.api.BattleStage;

import com.mystaria.showtime.move.anime.ShownPosition;

/**
 * Staged camera during a battle (2026-10-05): the match is filmed, on the {@link BattleStage} its scene gives.
 *
 * <ul>
 *   <li><b>Choosing</b> (players pick their moves): a sequence of shots round the field — its centre is halfway
 *   between the two active Pokémon — picked at random every few seconds: slow orbit, low dolly, high crane, over a
 *   trainer's shoulder, close-up on one Pokémon; each one blends in or cuts.</li>
 *   <li><b>Action</b> (a move plays): behind the attacker, panning onto the target; a close-up for a move on itself.
 *   Send-outs and faints get a close-up too.</li>
 * </ul>
 *
 * The player takes their camera back, and gives it again, with the battle camera key (works over Cobblemon's battle
 * screen too). Applied by {@code CameraMixin} after {@link BattleCinematic}'s intro shots. Client thread only.
 */
public final class BattleCameraDirector {

	private static final float BLEND_SECONDS = 2.0f;
	private static final float ACTION_HOLD_SECONDS = 3.2f;
	private static final float FOCUS_HOLD_SECONDS = 2.6f;
	private static final float KNOCK_OUT_HOLD_SECONDS = 3.0f;
	private static final float OPENING_HOLD_SECONDS = 3.6f;

	private enum Kind { ORBIT, DOLLY, CRANE, SHOULDER, CLOSE_UP, SWEEP, LOW_ANGLE, SPIRAL }

	/** One shot: where the camera is {@code t} seconds after it began. */
	private interface Shot {
		BattleCinematic.CameraPose pose(BattleField field, float t);
	}

	private static final Random RANDOM = new Random();

	private static boolean battleActive;
	private static BattleStage stage;
	private static boolean enabled = true;
	/**
	 * The staged camera was switched off because the player hid Cobblemon's battle screen (its R key) to walk about;
	 * showing the screen again switches it back on. A camera the player had switched off themselves stays off.
	 */
	private static boolean offWhileHidden;
	/** Cobblemon's battle screen hidden (R) at the last tick. */
	private static boolean wasHidden;
	private static com.mystaria.showtime.config.ShowtimeConfig.Kind battleKind;
	/** The match's first throw hasn't been filmed yet. */
	private static boolean openingPending;

	private static Shot shot;
	private static long shotStart;
	private static float shotLength;
	private static Shot previous;
	private static long previousStart;
	private static long blendStart;
	private static float blendLength;
	private static Kind lastKind;
	/** Until then, an action / focus shot holds before the choosing shots come back. */
	private static long holdUntil;

	private BattleCameraDirector() {
	}

	// =====================================================================
	// Lifecycle and events
	// =====================================================================

	/** Battle scene built (its first packet): the director takes over once the send-out shots are over. */
	public static void start(BattleStage battleStage) {
		start(battleStage, com.mystaria.showtime.config.ShowtimeConfig.Kind.GHOST);
	}

	/** Same, for this kind of battle: the camera starts staged or free as the player set it (settings screen). */
	public static void start(BattleStage battleStage, com.mystaria.showtime.config.ShowtimeConfig.Kind kind) {
		enabled = com.mystaria.showtime.config.ShowtimeConfig.battle(kind).stagedCamera;
		offWhileHidden = false;
		wasHidden = hidden();
		battleKind = kind;
		openingPending = true;
		spectating = false;
		if (stage != battleStage) {
			com.mystaria.showtime.move.anime.ShownPosition.end(stage);
		}
		com.mystaria.showtime.move.anime.ShownPosition.begin(battleStage);
		stage = battleStage;
		battleActive = battleStage != null;
		shot = null;
		previous = null;
		holdUntil = 0;
		BattleCameraV2.reset();
	}

	private static boolean spectating;

	/**
	 * The player watches this battle without fighting in it (2026-12-08): under the Animation camera, the shots while
	 * players choose film the field from its side, as the public sees it, rather than from the first trainer's side.
	 * Call it after {@link #start}, which sets it back to false.
	 */
	public static void setSpectating(boolean watching) {
		spectating = watching;
	}

	public static boolean spectating() {
		return spectating;
	}

	/** The newest battle camera: raise it with each new version (its class beside {@link BattleCameraV2}). */
	public static final int LATEST_CAMERA = 3;

	/** The camera version playing: the player's choice, or the latest when they chose none (0) or an unknown one. */
	public static int cameraVersion() {
		int chosen = com.mystaria.showtime.config.ShowtimeConfig.cameraVersion();
		return chosen <= 0 || chosen > LATEST_CAMERA ? LATEST_CAMERA : chosen;
	}

	/**
	 * Whether the second camera's shots film the battle: v2, and v3 ({@link BattleCameraV3}), which keeps them until it
	 * gets its own (anime-movement-plan.md, step 5) and adds the anime-style movement.
	 */
	private static boolean v2() {
		return cameraVersion() >= 2;
	}

	public static void stop() {
		battleActive = false;
		com.mystaria.showtime.move.anime.ShownPosition.end(stage);
		stage = null;
		shot = null;
		previous = null;
	}

	/**
	 * Every client tick: follows Cobblemon's R key (hide / show the battle screen). Hiding it to take the player back
	 * switches the staged camera off, so one key frees both the mouse and the view; showing it again brings the
	 * camera back, unless the player had switched it off before.
	 */
	public static void tick() {
		if (!battleActive) {
			wasHidden = false;
			offWhileHidden = false;
			return;
		}
		boolean hidden = hidden();
		if (hidden && !wasHidden && enabled) {
			offWhileHidden = true;
			setEnabled(false);
		} else if (!hidden && wasHidden && offWhileHidden) {
			offWhileHidden = false;
			setEnabled(true);
		}
		wasHidden = hidden;
	}

	private static boolean hidden() {
		var battle = com.cobblemon.mod.common.client.CobblemonClient.INSTANCE.getBattle();
		return battle != null && battle.getMinimised();
	}

	/** The battle camera key: player's own camera ⇄ staged camera. */
	public static void toggle() {
		// A choice of the player's: R no longer brings the camera back on its own.
		offWhileHidden = false;
		setEnabled(!enabled);
	}

	private static void setEnabled(boolean on) {
		enabled = on;
		if (enabled) {
			shot = null; // a fresh shot, cut in
			BattleCameraV2.reset();
		}
		var player = Minecraft.getInstance().player;
		if (player != null) {
			player.displayClientMessage(Component.translatable(enabled ? "cobblemon_battle_showtime.camera.on" : "cobblemon_battle_showtime.camera.off")
					.withStyle(ChatFormatting.AQUA), true);
		}
	}

	public static boolean active() {
		return battleActive && enabled;
	}

	/** Whether a battle is being filmed (the camera button only shows then). */
	public static boolean inBattle() {
		return battleActive;
	}

	/** The stage being filmed, or null: the set pieces find their Pokémon on it. */
	public static BattleStage stage() {
		return stage;
	}

	/** Players have to choose again: back to the choosing shots, once any action shot is over. */
	public static void onChoosing() {
		BattleCameraV2.onChoosing();
		holdUntil = Math.min(holdUntil, System.currentTimeMillis() + 600);
	}

	/** A move animation starts: film it. */
	public static void onAction(List<String> users, List<String> targets) {
		if (!battleActive || users == null || users.isEmpty()) {
			return;
		}
		String user = users.get(0);
		String target = targets == null || targets.isEmpty() ? null : targets.get(0);
		com.mystaria.showtime.move.anime.Choreographer.onMoveMessage(user, target);
		if (v2()) {
			if (stage != null) {
				BattleCameraV2.onAction(stage, user, target);
			}
			return;
		}
		if (target == null || target.equals(user)) {
			cutTo(closeUp(user), ACTION_HOLD_SECONDS, true);
		} else {
			cutTo(actionShot(user, target), ACTION_HOLD_SECONDS, true);
		}
	}

	/** A Pokémon comes in or faints: a close-up. */
	public static void onFocus(String pnx) {
		if (battleActive && pnx != null && v2()) {
			if (stage != null) {
				BattleCameraV2.onFocus(stage, pnx);
			}
		} else if (battleActive && pnx != null) {
			cutTo(closeUp(pnx), FOCUS_HOLD_SECONDS, false);
		}
	}

	/**
	 * The place changes round the battle (2026-11-20, an ambiance turning into another): the second camera pulls back to
	 * film the whole field, {@code reach} blocks round its centre, for {@code seconds}, with a shake ({@code shake}
	 * blocks at first, over {@code shakeSeconds}; 0 for none). The first camera keeps its course.
	 */
	public static void onSceneChange(float seconds, double reach, float shake, float shakeSeconds) {
		if (battleActive && v2() && stage != null && seconds > 0) {
			BattleCameraV2.onSceneChange(seconds, reach, shake, shakeSeconds);
		}
	}

	/** The second camera shakes: {@code amount} blocks at first, dying out over {@code seconds}. */
	public static void shake(float amount, float seconds) {
		if (battleActive && v2()) {
			BattleCameraV2.shake(amount, seconds);
		}
	}

	/** A move's hit lands on {@code entity} (Cobblemon's impact cue): the second camera cuts onto it. */
	public static void onHit(Entity entity) {
		if (battleActive && v2()) {
			BattleCameraV2.onHit(entity);
		}
	}

	/** A Pokémon is knocked out: the moment of the match, cut straight to it. */
	public static void onKnockOut(Entity entity) {
		com.mystaria.showtime.move.anime.Choreographer.onKnockOut(entity);
		if (battleActive && entity != null && v2()) {
			BattleCameraV2.onKnockOut(entity);
		} else if (battleActive && entity != null) {
			cutTo(following(entity), KNOCK_OUT_HOLD_SECONDS, true);
		}
	}

	/**
	 * A ball is thrown: the match's first is filmed. An intro or Phantasmon's filmed send-outs keep the camera meanwhile
	 * (they come first in {@code CameraMixin}): this shot simply isn't seen then.
	 */
	public static void onThrow(Entity entity) {
		if (battleActive && openingPending && entity != null) {
			openingPending = false;
			if (v2()) {
				BattleCameraV2.onThrow(entity, OPENING_HOLD_SECONDS);
				return;
			}
			cutTo(following(entity), OPENING_HOLD_SECONDS, true);
		}
	}

	private static Shot following(Entity entity) {
		return (field, t) -> {
			Vec3 at = ShownPosition.feet(entity);
			Vec3 other = at.distanceToSqr(field.local()) < at.distanceToSqr(field.opponent()) ? field.opponent() : field.local();
			return closeUpPose(at, other, entity, t);
		};
	}

	/** Whether this battle plays the Ball effects (a battle seen from afar, with no settings of its own, does). */
	public static boolean ballEffects() {
		return !battleActive || battleKind == null || com.mystaria.showtime.config.ShowtimeConfig.battle(battleKind).ballEffects;
	}

	// =====================================================================
	// Camera (CameraMixin)
	// =====================================================================

	public static BattleCinematic.CameraPose cameraPose(Camera camera, float partialTick) {
		if (!active()) {
			return null;
		}
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			return null;
		}
		if (v2()) {
			return BattleCameraV2.cameraPose(stage, partialTick);
		}
		BattleField field = field(partialTick);
		if (field == null) {
			return null;
		}
		long now = System.currentTimeMillis();
		if (shot == null || (now >= holdUntil && (now - shotStart) / 1000f >= shotLength)) {
			nextChoosingShot(now);
		}
		BattleCinematic.CameraPose pose = shot.pose(field, (now - shotStart) / 1000f);
		if (previous != null && now - blendStart < blendLength * 1000) {
			float k = (now - blendStart) / (blendLength * 1000f);
			float s = k * k * (3 - 2 * k);
			BattleCinematic.CameraPose from = previous.pose(field, (now - previousStart) / 1000f);
			pose = new BattleCinematic.CameraPose(from.position().lerp(pose.position(), s),
					Mth.rotLerp(s, from.yaw(), pose.yaw()), Mth.lerp(s, from.pitch(), pose.pitch()), true);
		}
		return unclip(level, pose, field.center().add(0, 0.8, 0));
	}

	// =====================================================================
	// Shots
	// =====================================================================

	private static void nextChoosingShot(long now) {
		Kind kind;
		do {
			kind = Kind.values()[RANDOM.nextInt(Kind.values().length)];
		} while (kind == lastKind);
		lastKind = kind;
		Shot next = switch (kind) {
			case ORBIT -> orbit(RANDOM.nextFloat() * 360f, RANDOM.nextBoolean() ? 1 : -1, 2.2 + RANDOM.nextDouble() * 2.0);
			case DOLLY -> dolly(RANDOM.nextBoolean() ? 1 : -1);
			case CRANE -> crane(RANDOM.nextBoolean() ? 1 : -1);
			case SHOULDER -> shoulder(RANDOM.nextBoolean());
			case CLOSE_UP -> RANDOM.nextBoolean() ? closeUpOf(true) : closeUpOf(false);
			case SWEEP -> sweep(RANDOM.nextBoolean() ? 1 : -1, RANDOM.nextBoolean() ? 1 : -1);
			case LOW_ANGLE -> lowAngle(RANDOM.nextBoolean(), RANDOM.nextBoolean() ? 1 : -1);
			case SPIRAL -> spiral(RANDOM.nextFloat() * 360f, RANDOM.nextBoolean() ? 1 : -1);
		};
		boolean cut = shot == null || RANDOM.nextFloat() < 0.3f;
		switchTo(next, 5f + RANDOM.nextFloat() * 5f, cut, now);
	}

	private static void cutTo(Shot next, float hold, boolean cut) {
		long now = System.currentTimeMillis();
		switchTo(next, hold, cut, now);
		holdUntil = now + (long) (hold * 1000);
	}

	private static void switchTo(Shot next, float length, boolean cut, long now) {
		if (!cut && shot != null) {
			previous = shot;
			previousStart = shotStart;
			blendStart = now;
			blendLength = BLEND_SECONDS;
		} else {
			previous = null;
		}
		shot = next;
		shotStart = now;
		shotLength = length;
	}

	/** Slow circle round the field's centre. */
	private static Shot orbit(float startDegrees, int direction, double height) {
		return (field, t) -> {
			double radius = 3.5 + field.gap() * 0.75;
			double angle = Math.toRadians(startDegrees + direction * 9.0 * t);
			Vec3 position = field.center().add(Math.cos(angle) * radius, height + field.gap() * 0.12, Math.sin(angle) * radius);
			return lookAt(position, field.center().add(0, 0.6, 0));
		};
	}

	/** Low travelling shot along the side of the field, tracking its centre. */
	private static Shot dolly(int sideSign) {
		return (field, t) -> {
			double reach = 1.0 + field.gap() * 0.55;
			double along = Mth.clamp(-reach + t * reach * 0.22, -reach, reach);
			Vec3 position = field.center().add(field.side().scale(sideSign * (3.0 + field.gap() * 0.65)))
					.add(field.axis().scale(along)).add(0, 0.9, 0);
			return lookAt(position, field.center().add(0, 0.7, 0));
		};
	}

	/** High wide shot slowly coming down. */
	private static Shot crane(int sideSign) {
		return (field, t) -> {
			double top = 4.0 + field.gap() * 0.6;
			double bottom = 3.0 + field.gap() * 0.25;
			double height = Math.max(bottom, top - t * (top - bottom) / 8.0);
			Vec3 position = field.center().add(field.side().scale(sideSign * (2.0 + field.gap() * 0.4))).add(0, height, 0);
			return lookAt(position, field.center());
		};
	}

	/** Behind one side's Pokémon, over its shoulder, on the other one. */
	private static Shot shoulder(boolean localSide) {
		return (field, t) -> {
			Vec3 from = localSide ? field.local() : field.opponent();
			Vec3 to = localSide ? field.opponent() : field.local();
			Vec3 forward = horizontal(to.subtract(from));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double back = 4.4 - Math.min(0.9, t * 0.12);
			Vec3 position = from.subtract(forward.scale(back)).add(right.scale(2.5)).add(0, 2.3, 0);
			return lookAt(position, to.add(0, 0.8, 0));
		};
	}

	/** Diagonal pass across the field, from one end to the other, tracking its centre. */
	private static Shot sweep(int sideSign, int direction) {
		return (field, t) -> {
			double reach = 3.0 + field.gap() * 0.6;
			float k = Mth.clamp(t / 9f, 0f, 1f);
			double along = direction * Mth.lerp(k, -reach, reach);
			double across = sideSign * Mth.lerp(k, reach * 0.9, reach * 0.35);
			Vec3 position = field.center().add(field.axis().scale(along)).add(field.side().scale(across)).add(0, 2.4 + field.gap() * 0.1, 0);
			return lookAt(position, field.center().add(0, 0.6, 0));
		};
	}

	/** Close to the ground beside one side's Pokémon, looking up across the field, slowly arcing. */
	private static Shot lowAngle(boolean localSide, int sideSign) {
		return (field, t) -> {
			Vec3 from = localSide ? field.local() : field.opponent();
			Vec3 to = localSide ? field.opponent() : field.local();
			Vec3 forward = horizontal(to.subtract(from));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double arc = Math.toRadians(sideSign * (20 + t * 4));
			double distance = 2.0 + field.gap() * 0.15;
			Vec3 offset = right.scale(Math.cos(arc) * distance).add(forward.scale(-Math.sin(arc) * distance * 0.6));
			return lookAt(from.add(offset).add(0, 0.35, 0), to.add(0, 1.4, 0));
		};
	}

	/** Orbit closing in while rising. */
	private static Shot spiral(float startDegrees, int direction) {
		return (field, t) -> {
			float k = Mth.clamp(t / 10f, 0f, 1f);
			double radius = (3.5 + field.gap() * 0.75) * Mth.lerp(k, 1.3f, 0.75f);
			double angle = Math.toRadians(startDegrees + direction * 14.0 * t);
			double height = Mth.lerp(k, 1.0f, 4.5f) + field.gap() * 0.1;
			Vec3 position = field.center().add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
			return lookAt(position, field.center().add(0, 0.6, 0));
		};
	}

	private static Shot closeUpOf(boolean localSide) {
		return (field, t) -> closeUpPose(localSide ? field.local() : field.opponent(),
				localSide ? field.opponent() : field.local(), localSide ? field.localMon() : field.opponentMon(), t);
	}

	/** Front three-quarter close-up of the Pokémon at {@code pnx}, slow push-in. */
	private static Shot closeUp(String pnx) {
		return (field, t) -> {
			Entity entity = stage == null ? null : stage.pokemonAt(pnx);
			if (entity == null) {
				return lookAt(field.center().add(field.side().scale(6)).add(0, 2, 0), field.center());
			}
			Vec3 at = ShownPosition.feet(entity);
			Vec3 other = at.distanceToSqr(field.local()) < at.distanceToSqr(field.opponent()) ? field.opponent() : field.local();
			return closeUpPose(at, other, entity, t);
		};
	}

	private static BattleCinematic.CameraPose closeUpPose(Vec3 at, Vec3 facing, Entity entity, float t) {
		double size = entity == null ? 1.0 : Math.max(entity.getBbHeight(), entity.getBbWidth());
		Vec3 forward = horizontal(facing.subtract(at));
		Vec3 right = new Vec3(-forward.z, 0, forward.x);
		double distance = (2.6 + size * 1.6) * (1.0 - Math.min(0.15, t * 0.04));
		Vec3 position = at.add(forward.scale(distance)).add(right.scale(distance * 0.45)).add(0, 0.6 + size * 0.5, 0);
		return lookAt(position, at.add(0, size * 0.55, 0));
	}

	/** Behind the attacker, panning from it onto its target. */
	private static Shot actionShot(String userPnx, String targetPnx) {
		return (field, t) -> {
			Entity user = stage == null ? null : stage.pokemonAt(userPnx);
			Entity target = stage == null ? null : stage.pokemonAt(targetPnx);
			if (user == null || target == null) {
				return lookAt(field.center().add(field.side().scale(6)).add(0, 2, 0), field.center());
			}
			Vec3 from = ShownPosition.feet(user);
			Vec3 to = ShownPosition.feet(target);
			Vec3 forward = horizontal(to.subtract(from));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double size = Math.max(user.getBbHeight(), user.getBbWidth());
			Vec3 position = from.subtract(forward.scale(2.4 + size)).add(right.scale(1.6 + size * 0.5)).add(0, 1.2 + size * 0.6, 0);
			float pan = Mth.clamp((t - 0.3f) / 1.2f, 0f, 1f);
			float ease = pan * pan * (3 - 2 * pan);
			Vec3 look = from.add(0, user.getBbHeight() * 0.6, 0).lerp(to.add(0, target.getBbHeight() * 0.5, 0), 0.35 + 0.5 * ease);
			return lookAt(position, look);
		};
	}

	// =====================================================================
	// Helpers
	// =====================================================================

	/** The two active Pokémon (or, failing that, the trainers) and the field they define. */
	private static BattleField field(float partialTick) {
		if (stage == null) {
			return null;
		}
		Entity localMon = stage.activePokemon(true);
		Entity opponentMon = stage.activePokemon(false);
		// The middle of each side's active Pokémon: both of them in doubles.
		Vec3 local = stage.sidePosition(true, partialTick);
		Vec3 opponent = stage.sidePosition(false, partialTick);
		if (local == null || opponent == null) {
			return null;
		}
		Vec3 axis = horizontal(opponent.subtract(local));
		Vec3 side = new Vec3(-axis.z, 0, axis.x);
		return new BattleField(local, opponent, local.add(opponent).scale(0.5), axis, side,
				Math.sqrt(local.distanceToSqr(opponent)), localMon, opponentMon);
	}

	/** If the camera ended up inside a block, slide it toward what it looks at until it's free. */
	private static BattleCinematic.CameraPose unclip(ClientLevel level, BattleCinematic.CameraPose pose, Vec3 target) {
		Vec3 position = pose.position();
		for (int i = 0; i < 24 && blocked(level, position); i++) {
			position = position.lerp(target, 0.12).add(0, 0.15, 0);
		}
		return position == pose.position() ? pose : lookAt(position, target);
	}

	private static boolean blocked(ClientLevel level, Vec3 position) {
		BlockPos pos = BlockPos.containing(position);
		return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	private static BattleCinematic.CameraPose lookAt(Vec3 position, Vec3 target) {
		Vec3 d = target.subtract(position);
		float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
		return new BattleCinematic.CameraPose(position, yaw, pitch, true);
	}

	private static Vec3 horizontal(Vec3 vector) {
		Vec3 flat = new Vec3(vector.x, 0, vector.z);
		return flat.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : flat.normalize();
	}
}
