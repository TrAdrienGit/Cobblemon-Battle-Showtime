package com.mystaria.showtime.battle;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import com.mystaria.showtime.api.BattleStage;

import com.mystaria.showtime.move.anime.ShownPosition;

/**
 * The battle camera, second version (2026-11-09), after Pokémon Battle Revolution's: low shots at the Pokémon's height,
 * each one drifting slowly (dolly, orbit, push-in), joined by clean cuts rather than long flights across the field. A
 * move is two shots: three-quarter behind the attacker with its target beyond, then a cut onto the target when the hit
 * lands, held while it reacts. {@link BattleCameraDirector} keeps the battle's state and forwards here when the player
 * chose this camera; the first version stays as it was.
 *
 * <p>Three things keep it smooth whatever the world around the field:
 * <ul>
 *   <li><b>Shots are checked before they start.</b> Each candidate is sampled along its length; a camera inside blocks
 *   or with blocks between it and its subjects is set aside for a mirrored, closer or higher variant.</li>
 *   <li><b>A spring arm while it plays.</b> If something comes between the camera and what it looks at, the camera
 *   moves in front of it, from the subject's side, instead of seeing through or jumping.</li>
 *   <li><b>Everything is damped.</b> The field's anchors follow the Pokémon slowly (a lunge or a bob doesn't shake the
 *   frame), and the camera's eye and aim are critically damped springs, snapped only on a cut.</li>
 * </ul>
 * Client thread only.
 */
final class BattleCameraV2 {

	/** What a shot asks for at a moment: where the eye is, what it aims at, what must stay in sight. */
	record Frame(Vec3 eye, Vec3 look, List<Vec3> subjects) {
	}

	interface Shot {
		Frame frame(BattleField field, float t);
	}

	private static final float CHOOSING_MIN = 5.5f;
	private static final float CHOOSING_MAX = 8.5f;
	private static final float WINDUP_MAX = 1.6f;
	private static final float WINDUP_MIN = 0.55f;
	private static final float IMPACT_HOLD = 2.4f;
	private static final float SELF_HOLD = 3.0f;
	private static final float FOCUS_HOLD = 2.8f;
	private static final float KNOCK_OUT_HOLD = 3.2f;
	/** Spring times, in seconds: the eye, the aim, the field's anchors. */
	private static final double EYE_SMOOTH = 0.16;
	private static final double LOOK_SMOOTH = 0.12;
	private static final double ANCHOR_TAU = 0.6;

	private static final Random RANDOM = new Random();

	private static Shot shot;
	private static long shotStart;
	private static float shotLength;
	private static long holdUntil;
	private static int lastChoosing = -1;
	private static boolean cut = true;

	/** A move being filmed: its user and target, and when its hit landed (0: not yet). */
	private static String actionUserPnx;
	/** The side of the line between the two the V3 films a move from, kept from the windup to the impact (180° rule). */
	private static int actionSide = 1;
	private static Entity actionTarget;
	private static String actionTargetPnx;
	private static long actionStart;
	private static long hitAt;
	private static boolean impactShown = true;

	/** A change of scene (an ambiance turning into another) being filmed wide, until then; the shake on it. */
	private static long sceneUntil;
	private static float shake;
	private static long shakeStart;
	private static long shakeEnd;

	private static Vec3 anchorLocal;
	private static Vec3 anchorOpponent;
	private static Vec3 eye;
	private static Vec3 look;
	private static Vec3 eyeVelocity = Vec3.ZERO;
	private static Vec3 lookVelocity = Vec3.ZERO;
	private static long lastFrame;

	private BattleCameraV2() {
	}

	// =====================================================================
	// Events (from BattleCameraDirector)
	// =====================================================================

	static void reset() {
		shot = null;
		holdUntil = 0;
		anchorLocal = null;
		anchorLocalMon = null;
		anchorOpponentMon = null;
		anchorOpponent = null;
		eye = null;
		look = null;
		actionTarget = null;
		impactShown = true;
		sceneUntil = 0;
		shakeEnd = 0;
	}

	static void onChoosing() {
		holdUntil = Math.max(sceneUntil, Math.min(holdUntil, System.currentTimeMillis() + 600));
	}

	/** Whether the change of scene is still being filmed: the other shots wait (a knock-out alone cuts in). */
	private static boolean filmingScene(long now) {
		return now < sceneUntil;
	}

	static void onAction(BattleStage stage, String user, String target) {
		long now = System.currentTimeMillis();
		if (filmingScene(now)) {
			return;
		}
		if (target == null || target.equals(user)) {
			impactShown = true;
			actionTarget = null;
			cutTo(pick(List.of(() -> selfShot(stage, user, 1), () -> selfShot(stage, user, -1))), SELF_HOLD, now);
			return;
		}
		actionTargetPnx = target;
		actionUserPnx = user;
		actionTarget = stage.pokemonAt(target);
		actionStart = now;
		hitAt = 0;
		impactShown = false;
		if (BattleCameraV3.active()) {
			// V3: from the side of the line between the two, following them as they move (plan §9).
			int s = RANDOM.nextBoolean() ? 1 : -1;
			actionSide = s;
			cutTo(pick(List.of(() -> sideTwoShot(stage, user, target, s), () -> sideTwoShot(stage, user, target, -s),
					() -> windupWide(stage, user, target, s))), WINDUP_MAX + IMPACT_HOLD, now);
			return;
		}
		cutTo(pick(List.of(() -> windup(stage, user, target, 1), () -> windup(stage, user, target, -1),
				() -> windupWide(stage, user, target, 1), () -> windupWide(stage, user, target, -1))), WINDUP_MAX + IMPACT_HOLD, now);
	}

	/** A move's hit landed on {@code entity} (Cobblemon's impact cue): the cut onto the target can come. */
	static void onHit(Entity entity) {
		if (!impactShown && entity != null && entity == actionTarget && hitAt == 0) {
			hitAt = System.currentTimeMillis();
		}
	}

	static void onFocus(BattleStage stage, String pnx) {
		if (filmingScene(System.currentTimeMillis())) {
			return;
		}
		impactShown = true;
		cutTo(pick(List.of(() -> portrait(() -> stage.pokemonAt(pnx), 1, 1.0), () -> portrait(() -> stage.pokemonAt(pnx), -1, 1.0),
				() -> portrait(() -> stage.pokemonAt(pnx), 1, 0.75))), FOCUS_HOLD, System.currentTimeMillis());
	}

	static void onKnockOut(Entity entity) {
		impactShown = true;
		sceneUntil = 0;
		cutTo(pick(List.of(() -> knockOut(entity, 1), () -> knockOut(entity, -1))), KNOCK_OUT_HOLD, System.currentTimeMillis());
	}

	static void onThrow(Entity entity, float hold) {
		if (filmingScene(System.currentTimeMillis())) {
			return;
		}
		impactShown = true;
		cutTo(pick(List.of(() -> portrait(() -> entity, 1, 1.1), () -> portrait(() -> entity, -1, 1.1))), hold, System.currentTimeMillis());
	}

	/**
	 * The place changes round the battle (2026-11-20): the camera pulls back from where it is, up and away, to take in
	 * the whole field for {@code seconds}, circling slowly, a shake on it. No cut: the flow of shots goes on.
	 *
	 * @param reach how far the field reaches round its centre, in blocks (the shot frames all of it)
	 */
	static void onSceneChange(float seconds, double reach, float shakeAmount, float shakeSeconds) {
		long now = System.currentTimeMillis();
		BattleField f = currentField;
		Vec3 fromEye = eye;
		Vec3 fromLook = look;
		float startDegrees = f != null && fromEye != null
				? (float) Math.toDegrees(Math.atan2(fromEye.z - f.center().z, fromEye.x - f.center().x))
				: RANDOM.nextFloat() * 360f;
		int direction = RANDOM.nextBoolean() ? 1 : -1;
		impactShown = true;
		actionTarget = null;
		cutTo(pick(List.of(() -> sceneWide(startDegrees, direction, reach, fromEye, fromLook),
				() -> sceneWide(startDegrees + 50 * direction, direction, reach, fromEye, fromLook),
				() -> sceneWide(startDegrees - 50 * direction, direction, reach, fromEye, fromLook))), seconds, now);
		sceneUntil = holdUntil;
		shake(shakeAmount, shakeSeconds);
	}

	/** A jolt: {@code amount} blocks at first, dying out over {@code seconds}; a weaker one never cuts a stronger short. */
	static void shake(float amount, float seconds) {
		long now = System.currentTimeMillis();
		if (amount <= 0 || seconds <= 0) {
			return;
		}
		if (now < shakeEnd) {
			double p = (now - shakeStart) / (double) Math.max(1, shakeEnd - shakeStart);
			if (shake * (1 - p) * (1 - p) > amount) {
				return;
			}
		}
		shake = amount;
		shakeStart = now;
		shakeEnd = now + (long) (seconds * 1000);
	}

	/** Up and away from where the camera was, to a high wide circle round the whole field. */
	private static Shot sceneWide(float startDegrees, int direction, double reach, Vec3 fromEye, Vec3 fromLook) {
		return (f, t) -> {
			double radius = Math.max(reach * 0.95, 5.0 + f.gap());
			double angle = Math.toRadians(startDegrees + direction * 9.0 * t);
			Vec3 wide = f.center().add(Math.cos(angle) * radius, radius * (0.42 + 0.03 * t), Math.sin(angle) * radius);
			Vec3 aim = f.center().add(0, 0.3, 0);
			double k = Math.min(1.0, t / 0.8);
			k = k * k * (3 - 2 * k);
			Vec3 eyeAt = fromEye == null ? wide : fromEye.lerp(wide, k);
			Vec3 lookAt = fromLook == null ? aim : fromLook.lerp(aim, k);
			return new Frame(eyeAt, lookAt, subjects(f));
		};
	}

	/** The shake on the camera: sharp at first, dying out; smooth noise, never a jump. */
	private static Vec3[] shaken(Vec3 at, Vec3 aim, long now) {
		if (now >= shakeEnd || shake <= 0) {
			return new Vec3[] {at, aim};
		}
		double p = (now - shakeStart) / (double) Math.max(1, shakeEnd - shakeStart);
		double amount = shake * (1 - p) * (1 - p);
		double s = (now - shakeStart) / 1000.0;
		Vec3 move = new Vec3(Math.sin(s * 31) + 0.6 * Math.sin(s * 53 + 1.3), 0.7 * Math.sin(s * 41 + 2.1) + 0.4 * Math.sin(s * 67),
				Math.sin(s * 37 + 0.7) + 0.6 * Math.sin(s * 59 + 2.9)).scale(amount * 0.5);
		Vec3 turn = new Vec3(Math.sin(s * 23 + 0.4), Math.sin(s * 29 + 1.7), Math.sin(s * 19 + 2.2)).scale(amount * 0.6);
		return new Vec3[] {at.add(move), aim.add(move).add(turn)};
	}

	// =====================================================================
	// Camera
	// =====================================================================

	static BattleCinematic.CameraPose cameraPose(BattleStage stage, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || stage == null) {
			return null;
		}
		long nanos = System.nanoTime();
		double dt = lastFrame == 0 ? 0 : Math.min(0.1, (nanos - lastFrame) / 1.0E9);
		lastFrame = nanos;
		BattleField field = field(stage, partialTick, dt);
		if (field == null) {
			return null;
		}
		currentField = field;
		long now = System.currentTimeMillis();
		// The move's second shot: when the hit lands (or a while after the move began, if no cue came).
		if (!impactShown) {
			long since = now - actionStart;
			boolean hit = hitAt != 0 && since >= WINDUP_MIN * 1000;
			if (hit || since >= WINDUP_MAX * 1000) {
				impactShown = true;
				Entity target = actionTarget != null && !actionTarget.isRemoved() ? actionTarget : stage.pokemonAt(actionTargetPnx);
				Entity user = actionUserPnx == null ? null : stage.pokemonAt(actionUserPnx);
				if (target != null && BattleCameraV3.active() && user != null && user != target) {
					int s = actionSide;
					cutTo(pick(List.of(() -> impactSide(target, user, s), () -> impactSide(target, user, -s),
							() -> impactWide(target, s))), IMPACT_HOLD, now);
				} else if (target != null) {
					cutTo(pick(List.of(() -> impact(target, 1), () -> impact(target, -1), () -> impactWide(target, 1),
							() -> impactWide(target, -1))), IMPACT_HOLD, now);
				}
			}
		}
		if (shot == null || (now >= holdUntil && (now - shotStart) / 1000f >= shotLength)) {
			nextChoosingShot(now);
		}
		Frame frame = shot.frame(field, (now - shotStart) / 1000f);
		Vec3 wantedLook = frame.look();
		Vec3 wantedEye = frame.eye();
		if (BattleCameraV3.active()) {
			// The Pokémon move about: the camera never ends inside one (2026-12-07, it filmed from inside them).
			wantedEye = outOfBodies(bodies(stage), wantedEye, wantedLook);
		}
		wantedEye = springArm(level, field, wantedEye, wantedLook);
		if (cut || eye == null) {
			eye = wantedEye;
			look = wantedLook;
			eyeVelocity = Vec3.ZERO;
			lookVelocity = Vec3.ZERO;
			cut = false;
		} else {
			Vec3[] e = smoothDamp(eye, wantedEye, eyeVelocity, EYE_SMOOTH, dt);
			eye = e[0];
			eyeVelocity = e[1];
			Vec3[] l = smoothDamp(look, wantedLook, lookVelocity, LOOK_SMOOTH, dt);
			look = l[0];
			lookVelocity = l[1];
		}
		Vec3[] shown = shaken(eye, look, now);
		return lookAt(shown[0], shown[1]);
	}

	private static BattleField currentField;

	// =====================================================================
	// Choosing shots
	// =====================================================================

	private static void nextChoosingShot(long now) {
		int kind;
		do {
			kind = RANDOM.nextInt(5);
		} while (kind == lastChoosing);
		lastChoosing = kind;
		int s = RANDOM.nextBoolean() ? 1 : -1;
		if (BattleCameraDirector.spectating() && BattleCameraV3.active()) {
			// A spectator is the public: the field seen from its side, neither trainer's side favoured.
			List<Supplier<Shot>> stand = kind % 2 == 0
					? List.of(() -> lateralDolly(s), () -> lateralDolly(-s))
					: List.of(() -> grandstand(s), () -> grandstand(-s));
			switchTo(pick(stand), CHOOSING_MIN + RANDOM.nextFloat() * (CHOOSING_MAX - CHOOSING_MIN), now);
			return;
		}
		List<Supplier<Shot>> options = switch (kind) {
			case 0 -> List.of(() -> lateralDolly(s), () -> lateralDolly(-s));
			case 1 -> {
				float start = RANDOM.nextFloat() * 360f;
				yield List.of(() -> lowOrbit(start, s), () -> lowOrbit(start + 90, s), () -> lowOrbit(start + 180, s), () -> lowOrbit(start + 270, s));
			}
			case 2 -> List.of(() -> overShoulder(true, s), () -> overShoulder(true, -s), () -> overShoulder(false, s));
			case 3 -> {
				boolean local = RANDOM.nextBoolean();
				yield List.of(() -> portraitOf(local, s), () -> portraitOf(local, -s), () -> portraitOf(!local, s));
			}
			default -> List.of(() -> establishing(s), () -> establishing(-s));
		};
		switchTo(pick(options), CHOOSING_MIN + RANDOM.nextFloat() * (CHOOSING_MAX - CHOOSING_MIN), now);
	}

	/** Low beside the field, sliding slowly along it, both Pokémon in frame. */
	private static Shot lateralDolly(int sideSign) {
		float drift = RANDOM.nextBoolean() ? 1 : -1;
		return (f, t) -> {
			double distance = 3.6 + f.gap() * 0.62;
			double along = drift * (-0.25 * f.gap() + t * 0.22);
			Vec3 eye = f.center().add(f.side().scale(sideSign * distance)).add(f.axis().scale(along)).add(0, 1.1, 0);
			return new Frame(eye, f.center().add(0, 0.8, 0), subjects(f));
		};
	}

	/** A slow circle round the field, low. */
	private static Shot lowOrbit(float startDegrees, int direction) {
		return (f, t) -> {
			double radius = 3.4 + f.gap() * 0.7;
			double angle = Math.toRadians(startDegrees + direction * 4.5 * t);
			Vec3 eye = f.center().add(Math.cos(angle) * radius, 1.3 + f.gap() * 0.06, Math.sin(angle) * radius);
			return new Frame(eye, f.center().add(0, 0.7, 0), subjects(f));
		};
	}

	/** Behind one side's Pokémon, a little to the side, on the other: a slow push-in. */
	private static Shot overShoulder(boolean localSide, int sideSign) {
		return (f, t) -> {
			Vec3 from = localSide ? f.local() : f.opponent();
			Vec3 to = localSide ? f.opponent() : f.local();
			Entity mon = localSide ? f.localMon() : f.opponentMon();
			double size = size(mon);
			Vec3 forward = horizontal(to.subtract(from));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double back = 2.6 + size * 1.1 - Math.min(0.8, t * 0.1);
			Vec3 eye = from.subtract(forward.scale(back)).add(right.scale(sideSign * (1.1 + size * 0.45))).add(0, 0.9 + size * 0.55, 0);
			return new Frame(eye, to.add(0, 0.7, 0), List.of(to.add(0, 0.6, 0)));
		};
	}

	private static Shot portraitOf(boolean localSide, int sideSign) {
		return (f, t) -> portrait(() -> localSide ? f.localMon() : f.opponentMon(), sideSign, 1.0).frame(f, t);
	}

	/** From the stands: wide, higher, square to the middle of the field, slowly pushing in (a spectator's view). */
	private static Shot grandstand(int sideSign) {
		return (f, t) -> {
			double distance = (5.5 + f.gap() * 0.85) * (1.0 - Math.min(0.15, t * 0.02));
			Vec3 eye = f.center().add(f.side().scale(sideSign * distance)).add(0, 3.0 + f.gap() * 0.14, 0);
			return new Frame(eye, f.center().add(0, 0.6, 0), subjects(f));
		};
	}

	/** Wide, a little higher, from a corner: the whole field, slowly pushing in. */
	private static Shot establishing(int sideSign) {
		return (f, t) -> {
			double distance = (5.0 + f.gap() * 0.9) * (1.0 - Math.min(0.18, t * 0.025));
			Vec3 eye = f.center().add(f.side().scale(sideSign * distance * 0.8)).add(f.axis().scale(-distance * 0.6))
					.add(0, 2.6 + f.gap() * 0.12, 0);
			return new Frame(eye, f.center().add(0, 0.6, 0), subjects(f));
		};
	}

	// =====================================================================
	// Action shots
	// =====================================================================

	/** Three-quarter behind the attacker, low, its target beyond: a slow push toward it. */
	private static Shot windup(BattleStage stage, String userPnx, String targetPnx, int sideSign) {
		return (f, t) -> {
			Entity user = stage.pokemonAt(userPnx);
			Entity target = stage.pokemonAt(targetPnx);
			if (user == null || target == null) {
				return fallback(f);
			}
			Vec3 from = ShownPosition.feet(user);
			Vec3 to = ShownPosition.feet(target);
			double size = size(user);
			Vec3 forward = horizontal(to.subtract(from));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double back = 2.1 + size * 1.0 - Math.min(0.5, t * 0.35);
			Vec3 eye = from.subtract(forward.scale(back)).add(right.scale(sideSign * (1.2 + size * 0.4))).add(0, 0.5 + size * 0.5, 0);
			Vec3 aim = from.add(0, user.getBbHeight() * 0.55, 0).lerp(to.add(0, target.getBbHeight() * 0.5, 0), 0.55);
			return new Frame(eye, aim, List.of(from.add(0, user.getBbHeight() * 0.5, 0), to.add(0, target.getBbHeight() * 0.5, 0)));
		};
	}

	/** The same moment from the side, both Pokémon across the frame: when the close one is blocked. */
	private static Shot windupWide(BattleStage stage, String userPnx, String targetPnx, int sideSign) {
		return (f, t) -> {
			Entity user = stage.pokemonAt(userPnx);
			Entity target = stage.pokemonAt(targetPnx);
			if (user == null || target == null) {
				return fallback(f);
			}
			Vec3 from = ShownPosition.feet(user);
			Vec3 to = ShownPosition.feet(target);
			Vec3 mid = from.lerp(to, 0.4);
			Vec3 forward = horizontal(to.subtract(from));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double distance = 3.0 + Math.sqrt(from.distanceToSqr(to)) * 0.55;
			Vec3 eye = mid.add(right.scale(sideSign * distance)).add(forward.scale(-0.8 + t * 0.2)).add(0, 1.2, 0);
			return new Frame(eye, mid.add(0, 0.8, 0), List.of(from.add(0, 0.6, 0), to.add(0, 0.6, 0)));
		};
	}

	/** Three-quarter front of the target, low, drifting sideways while it takes the hit. */
	private static Shot impact(Entity target, int sideSign) {
		return (f, t) -> {
			if (target.isRemoved()) {
				return fallback(f);
			}
			Vec3 at = ShownPosition.feet(target);
			Vec3 facing = at.distanceToSqr(f.local()) < at.distanceToSqr(f.opponent()) ? f.opponent() : f.local();
			double size = size(target);
			Vec3 forward = horizontal(facing.subtract(at));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double distance = 2.2 + size * 1.5;
			Vec3 eye = at.add(forward.scale(distance)).add(right.scale(sideSign * (distance * 0.5 + t * 0.25))).add(0, 0.4 + size * 0.45, 0);
			Vec3 aim = at.add(0, target.getBbHeight() * 0.5, 0);
			return new Frame(eye, aim, List.of(aim));
		};
	}

	private static Shot impactWide(Entity target, int sideSign) {
		return (f, t) -> {
			if (target.isRemoved()) {
				return fallback(f);
			}
			Vec3 at = ShownPosition.feet(target);
			double size = size(target);
			Vec3 right = f.side();
			double distance = 3.2 + size * 1.8;
			Vec3 eye = at.add(right.scale(sideSign * distance)).add(f.axis().scale(t * 0.2)).add(0, 1.0 + size * 0.5, 0);
			Vec3 aim = at.add(0, target.getBbHeight() * 0.5, 0);
			return new Frame(eye, aim, List.of(aim));
		};
	}

	/**
	 * V3: a move between two Pokémon filmed from the side of the line between them, both in frame, the user a little
	 * nearer; it follows them as they close in (a dash) or part (a back-off), so it never has to cut.
	 */
	private static Shot sideTwoShot(BattleStage stage, String userPnx, String targetPnx, int sideSign) {
		return (f, t) -> {
			Entity user = stage.pokemonAt(userPnx);
			Entity target = stage.pokemonAt(targetPnx);
			if (user == null || target == null) {
				return fallback(f);
			}
			// Out of sight (Fly, Dig): filmed where it took off from, not up in the sky.
			boolean hidden = com.mystaria.showtime.move.anime.Choreographer.hidden(user);
			Vec3 from = hidden ? user.position() : ShownPosition.feet(user);
			Vec3 to = ShownPosition.feet(target);
			Vec3 forward = horizontal(to.subtract(from));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double gap = Math.hypot(to.x - from.x, to.z - from.z);
			double size = Math.max(size(user), size(target));
			double distance = 2.8 + gap * 0.55 + size * 0.9;
			Vec3 mid = from.lerp(to, 0.45);
			Vec3 eye = mid.add(right.scale(sideSign * distance)).subtract(forward.scale(0.6 + gap * 0.1 - t * 0.15))
					.add(0, 1.0 + size * 0.35, 0);
			Vec3 a = hidden ? from.add(0, user.getBbHeight() * 0.5, 0) : ShownPosition.centre(user);
			Vec3 b = ShownPosition.centre(target);
			return new Frame(eye, a.lerp(b, 0.5), List.of(a, b));
		};
	}

	/**
	 * V3: the hit, from the side of the line between the target and its attacker (never along it: the attacker may
	 * stand right there after a dash), on the same side as the move's first shot, the attacker at the frame's edge.
	 */
	private static Shot impactSide(Entity target, Entity attacker, int sideSign) {
		return (f, t) -> {
			if (target.isRemoved()) {
				return fallback(f);
			}
			Vec3 at = ShownPosition.feet(target);
			Vec3 other = attacker.isRemoved() ? (at.distanceToSqr(f.local()) < at.distanceToSqr(f.opponent()) ? f.opponent() : f.local())
					: ShownPosition.feet(attacker);
			double size = size(target);
			Vec3 forward = horizontal(other.subtract(at));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double distance = 2.3 + size * 1.5;
			Vec3 eye = at.add(right.scale(sideSign * (distance + t * 0.2))).add(forward.scale(distance * 0.35))
					.add(0, 0.5 + size * 0.4, 0);
			Vec3 aim = ShownPosition.centre(target);
			Vec3 look = attacker.isRemoved() ? aim : aim.lerp(ShownPosition.centre(attacker), 0.25);
			return new Frame(eye, look, List.of(aim));
		};
	}

	/** A move on itself: from the front, a slow push-in. */
	private static Shot selfShot(BattleStage stage, String pnx, int sideSign) {
		return portrait(() -> stage.pokemonAt(pnx), sideSign, 0.85);
	}

	/** Three-quarter front, low, a slow sideways drift. */
	private static Shot portrait(Supplier<Entity> who, int sideSign, double scale) {
		return (f, t) -> {
			Entity entity = who.get();
			if (entity == null || entity.isRemoved()) {
				return fallback(f);
			}
			Vec3 at = ShownPosition.feet(entity);
			Vec3 facing = at.distanceToSqr(f.local()) < at.distanceToSqr(f.opponent()) ? f.opponent() : f.local();
			double size = size(entity);
			Vec3 forward = horizontal(facing.subtract(at));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double distance = (2.4 + size * 1.5) * scale * (1.0 - Math.min(0.12, t * 0.03));
			Vec3 eye = at.add(forward.scale(distance)).add(right.scale(sideSign * (distance * 0.45 + t * 0.12)))
					.add(0, 0.35 + size * 0.45, 0);
			Vec3 aim = at.add(0, entity.getBbHeight() * 0.55, 0);
			return new Frame(eye, aim, List.of(aim));
		};
	}

	/** A knock-out: low, close, slowly pulling back. */
	private static Shot knockOut(Entity entity, int sideSign) {
		return (f, t) -> {
			Vec3 at = ShownPosition.feet(entity);
			Vec3 facing = at.distanceToSqr(f.local()) < at.distanceToSqr(f.opponent()) ? f.opponent() : f.local();
			double size = size(entity);
			Vec3 forward = horizontal(facing.subtract(at));
			Vec3 right = new Vec3(-forward.z, 0, forward.x);
			double distance = (1.9 + size * 1.3) * (1.0 + Math.min(0.3, t * 0.09));
			Vec3 eye = at.add(forward.scale(distance)).add(right.scale(sideSign * distance * 0.6)).add(0, 0.3 + size * 0.3, 0);
			Vec3 aim = at.add(0, entity.getBbHeight() * 0.4, 0);
			return new Frame(eye, aim, List.of(aim));
		};
	}

	private static Frame fallback(BattleField f) {
		Vec3 eye = f.center().add(f.side().scale(4.5 + f.gap() * 0.6)).add(0, 2.2, 0);
		return new Frame(eye, f.center().add(0, 0.6, 0), subjects(f));
	}

	// =====================================================================
	// Picking a clear shot, keeping it clear
	// =====================================================================

	/**
	 * The first option whose camera stays out of blocks with its subjects in sight, sampled along its length; failing
	 * that, the one that does best. Options are tried as given, then a closer and a higher take of each.
	 */
	private static Shot pick(List<Supplier<Shot>> options) {
		ClientLevel level = Minecraft.getInstance().level;
		BattleField field = currentField;
		List<Shot> candidates = new ArrayList<>();
		for (Supplier<Shot> option : options) {
			candidates.add(option.get());
		}
		for (Supplier<Shot> option : options) {
			candidates.add(closer(option.get(), 0.7));
			candidates.add(higher(option.get(), 1.4));
		}
		if (level == null || field == null) {
			return candidates.get(0);
		}
		Shot best = candidates.get(0);
		int bestScore = Integer.MAX_VALUE;
		for (Shot candidate : candidates) {
			int score = score(level, field, candidate);
			if (score == 0) {
				return candidate;
			}
			if (score < bestScore) {
				bestScore = score;
				best = candidate;
			}
		}
		return best;
	}

	/**
	 * People around the field (trainers, players watching, NPCs; not the Pokémon): the camera must not stand in them
	 * or film through them (2026-11-09: a trainer's body filled half a shot).
	 */
	private static List<net.minecraft.world.phys.AABB> obstacles(ClientLevel level, BattleField field) {
		List<net.minecraft.world.phys.AABB> boxes = new ArrayList<>();
		net.minecraft.world.phys.AABB area = new net.minecraft.world.phys.AABB(field.center(), field.center()).inflate(24 + field.gap());
		for (Entity entity : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, area,
				each -> !(each instanceof com.cobblemon.mod.common.entity.pokemon.PokemonEntity) && !each.isInvisible())) {
			boxes.add(entity.getBoundingBox().inflate(0.35));
		}
		return boxes;
	}

	private static int score(ClientLevel level, BattleField field, Shot shot) {
		List<net.minecraft.world.phys.AABB> people = obstacles(level, field);
		int score = 0;
		for (float t : new float[] {0f, 2f, 5f}) {
			Frame frame;
			try {
				frame = shot.frame(field, t);
			} catch (RuntimeException ex) {
				return 1000;
			}
			if (inside(level, frame.eye())) {
				score += 4;
			}
			BattleStage stage = BattleCameraDirector.stage();
			if (BattleCameraV3.active() && stage != null) {
				for (net.minecraft.world.phys.AABB body : bodies(stage)) {
					if (body.contains(frame.eye())) {
						score += 4;
					}
				}
			}
			for (net.minecraft.world.phys.AABB box : people) {
				if (box.inflate(0.4).contains(frame.eye())) {
					score += 4;
				}
			}
			for (Vec3 subject : frame.subjects()) {
				if (blocked(level, frame.eye(), subject)) {
					score += 2;
				}
				for (net.minecraft.world.phys.AABB box : people) {
					if (!box.contains(subject) && box.clip(frame.eye(), subject).isPresent()) {
						score += 2;
					}
				}
			}
		}
		return score;
	}

	/** The same shot with its eye pulled toward what it looks at. */
	private static Shot closer(Shot base, double factor) {
		return (f, t) -> {
			Frame frame = base.frame(f, t);
			return new Frame(frame.look().add(frame.eye().subtract(frame.look()).scale(factor)), frame.look(), frame.subjects());
		};
	}

	/** The same shot raised, looking a little down. */
	private static Shot higher(Shot base, double lift) {
		return (f, t) -> {
			Frame frame = base.frame(f, t);
			return new Frame(frame.eye().add(0, lift, 0), frame.look(), frame.subjects());
		};
	}

	/** Something between the eye and what it looks at: the eye comes in front of it, on the subject's side. */
	private static Vec3 springArm(ClientLevel level, BattleField field, Vec3 wanted, Vec3 look) {
		Vec3 toward = wanted.subtract(look);
		double length = toward.length();
		if (length < 1.0E-3) {
			return wanted;
		}
		double free = length;
		HitResult hit = level.clip(new ClipContext(look, wanted, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
				CollisionContext.empty()));
		if (hit.getType() != HitResult.Type.MISS) {
			free = hit.getLocation().distanceTo(look);
		}
		// People too: a trainer between the subject and the camera, or the camera inside one.
		for (net.minecraft.world.phys.AABB box : obstacles(level, field)) {
			if (box.contains(look)) {
				continue;
			}
			var through = box.clip(look, wanted);
			if (through.isPresent()) {
				free = Math.min(free, through.get().distanceTo(look));
			} else if (box.contains(wanted)) {
				free = Math.min(free, length * 0.6);
			}
		}
		if (free >= length) {
			return wanted;
		}
		double reach = Math.max(0.6, free - 0.35);
		return look.add(toward.scale(Math.min(1.0, reach / length)));
	}

	private static boolean blocked(ClientLevel level, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()))
				.getType() != HitResult.Type.MISS;
	}

	/** The eye or a point around it inside a block (the near plane would show its inside). */
	private static boolean inside(ClientLevel level, Vec3 eye) {
		for (double dx = -0.25; dx <= 0.25; dx += 0.5) {
			for (double dz = -0.25; dz <= 0.25; dz += 0.5) {
				Vec3 point = eye.add(dx, 0, dz);
				BlockPos pos = BlockPos.containing(point);
				if (!level.getBlockState(pos).getVisualShape(level, pos, CollisionContext.empty()).isEmpty()) {
					return true;
				}
			}
		}
		return false;
	}

	// =====================================================================
	// Field, springs, helpers
	// =====================================================================

	/** The two active Pokémon, through anchors that follow them slowly; a switch (a far jump) snaps them. */
	private static BattleField field(BattleStage stage, float partialTick, double dt) {
		Entity localMon = stage.activePokemon(true);
		Entity opponentMon = stage.activePokemon(false);
		// The middle of each side's active Pokémon (both of them in doubles), where they are shown.
		Vec3 local = shownSide(stage, true, partialTick);
		Vec3 opponent = shownSide(stage, false, partialTick);
		if (local == null || opponent == null) {
			return null;
		}
		boolean v3 = BattleCameraV3.active();
		anchorLocal = follow(anchorLocal, local, dt, v3 ? localMon != anchorLocalMon : anchorLocal != null && anchorLocal.distanceToSqr(local) > 16);
		anchorOpponent = follow(anchorOpponent, opponent, dt,
				v3 ? opponentMon != anchorOpponentMon : anchorOpponent != null && anchorOpponent.distanceToSqr(opponent) > 16);
		anchorLocalMon = localMon;
		anchorOpponentMon = opponentMon;
		Vec3 axis = horizontal(anchorOpponent.subtract(anchorLocal));
		Vec3 side = new Vec3(-axis.z, 0, axis.x);
		return new BattleField(anchorLocal, anchorOpponent, anchorLocal.add(anchorOpponent).scale(0.5), axis, side,
				Math.sqrt(anchorLocal.distanceToSqr(anchorOpponent)), localMon, opponentMon);
	}

	/**
	 * An anchor following its side slowly; {@code snap}: it jumps there (a switch). V2 snapped on any jump of more than
	 * 4 blocks, which in V3 is just a dash: there, only a new Pokémon snaps it (the camera jerked, 2026-12-07).
	 */
	private static Vec3 follow(Vec3 anchor, Vec3 target, double dt, boolean snap) {
		if (anchor == null || snap) {
			return target;
		}
		return anchor.lerp(target, 1 - Math.exp(-dt / ANCHOR_TAU));
	}

	private static Entity anchorLocalMon;
	private static Entity anchorOpponentMon;

	/** Where a side's Pokémon are shown (their middle in doubles); the trainer's spot when none is out. */
	private static Vec3 shownSide(BattleStage stage, boolean local, float partialTick) {
		List<Entity> active = stage.activePokemons(local);
		if (active.isEmpty()) {
			return stage.sidePosition(local, partialTick);
		}
		Vec3 sum = Vec3.ZERO;
		for (Entity entity : active) {
			sum = sum.add(ShownPosition.feet(entity, partialTick));
		}
		return sum.scale(1.0 / active.size());
	}

	/** The battling Pokémon's bodies where they are shown, a little wider than their boxes (models overhang them). */
	private static List<net.minecraft.world.phys.AABB> bodies(BattleStage stage) {
		List<net.minecraft.world.phys.AABB> boxes = new ArrayList<>();
		for (boolean local : new boolean[] {true, false}) {
			for (Entity entity : stage.activePokemons(local)) {
				if (entity != null && !entity.isRemoved() && !com.mystaria.showtime.move.anime.Choreographer.hidden(entity)) {
					boxes.add(ShownPosition.box(entity).inflate(0.45 + 0.15 * size(entity)));
				}
			}
		}
		return boxes;
	}

	/**
	 * An eye inside a Pokémon's body backs away along its line of sight until it is out of every body, at most a few
	 * blocks; the eye's spring makes it a glide, not a jump.
	 */
	static Vec3 outOfBodies(List<net.minecraft.world.phys.AABB> bodies, Vec3 eye, Vec3 look) {
		Vec3 toward = eye.subtract(look);
		double length = toward.length();
		if (length < 1.0E-3) {
			return eye;
		}
		Vec3 dir = toward.scale(1 / length);
		for (double extra = 0; extra <= 6; extra += 0.25) {
			Vec3 at = look.add(dir.scale(length + extra));
			boolean inside = false;
			for (net.minecraft.world.phys.AABB body : bodies) {
				inside |= body.contains(at);
			}
			if (!inside) {
				return at;
			}
		}
		return eye;
	}

	/** A critically damped spring (as game engines' SmoothDamp): returns the new value and velocity. */
	private static Vec3[] smoothDamp(Vec3 current, Vec3 target, Vec3 velocity, double smoothTime, double dt) {
		if (dt <= 0) {
			return new Vec3[] {current, velocity};
		}
		double omega = 2.0 / smoothTime;
		double x = omega * dt;
		double exp = 1.0 / (1.0 + x + 0.48 * x * x + 0.235 * x * x * x);
		Vec3 change = current.subtract(target);
		Vec3 temp = velocity.add(change.scale(omega)).scale(dt);
		Vec3 newVelocity = velocity.subtract(temp.scale(omega)).scale(exp);
		Vec3 value = target.add(change.add(temp).scale(exp));
		return new Vec3[] {value, newVelocity};
	}

	private static List<Vec3> subjects(BattleField f) {
		return List.of(f.local().add(0, 0.6, 0), f.opponent().add(0, 0.6, 0));
	}

	private static double size(Entity entity) {
		return entity == null ? 1.0 : Mth.clamp(Math.max(entity.getBbHeight(), entity.getBbWidth()), 0.4, 4.0);
	}

	private static void cutTo(Shot next, float hold, long now) {
		switchTo(next, hold, now);
		holdUntil = now + (long) (hold * 1000);
	}

	private static void switchTo(Shot next, float length, long now) {
		shot = next;
		shotStart = now;
		shotLength = length;
		cut = true;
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
