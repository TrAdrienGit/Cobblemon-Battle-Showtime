# Anime-style movement: plan

Status: **step 3 done and checked in game** (2026-12-07); **step 4 done and checked in game** (2026-12-07):
a Pokémon Cobblemon makes fly, or with Levitate in its ability pool, rests at a height by its size (1.5, 2.5 or 3.5
blocks above its ground) with a slow bob, hovering, flying on its way; a swimmer that can't walk may rest on water.
`AirLayer` keeps each Pokémon's layer: Roost lands it until its next move, Smack Down, Thousand Arrows and Ingrain until
it is switched out, Gravity everyone for ten moves; Magnet Rise lifts its user for five of its moves, Telekinesis its
target for three. Contact across layers: a ground attacker leaps in an arc (a flyer above its reach, its height × 1.5
+ 1, swoops down to meet it), a flyer dives onto a ground target; both go back to their distance at their own layer
after the hit, never engaged across layers (from a leap, one time in two it drops straight down and runs back along
the ground instead, `Step.Drop`). A flyer comes out of its ball at its flying height. Fly, Bounce and Sky Drop rise 14 blocks out of the frame, Dig and Dive sink
3 blocks, Phantom Force and Shadow Force fade at once; hidden until the second turn, they reappear above, under or
beside the target and strike (the first turn draws only the move's gathering layers). A knocked-out flyer falls to the
ground under it.
After the first video of step 4 (2026-12-07): the layer is read once the Pokémon has landed (on its first ticks the
client did not know its species: every Pokémon walked), from Cobblemon's data or a hovering pose; the glide now speeds
up and brakes (top 0.6 block a tick, 0.12 more a tick) instead of setting off at full speed; the field is **surveyed**
when it is built: sized from the trainers' distance and the bigger Pokémon, then cut down to the flat ground joined to
the sent-out spots (steps of at most 0.6 block, at most 0.6 above a sent-out floor, room under any ceiling), so walls,
stands and lava are left out, and knock-backs and blows stay on it. **Step 5 brought forward** and checked in game with
them (2026-12-07): the camera's anchors follow where the Pokémon are shown and snap only on a switch, a move is
filmed from the side of the line between user and target and its hit from the same side, and the eye backs out of any
Pokémon's body. A second in-game check (2026-12-07) brought the flyers table (`air_species.json`: on a server the
client has no behaviour data, so every Pokémon walked), flyers coming out of their ball in the air, a slower recovery
after a hit, a dodge on a miss and the drop-and-run return from a leap; checked in game the same day. **Step 6 done (2026-12-08)**: a battle seen from afar is staged through
`ShowtimeHooks.stageDistantBattle` (Phantasmon declares each of its field scenes), under the viewer's own camera choice;
a spectator (`BattleCameraDirector.setSpectating`, set for classic battles from Cobblemon and by Phantasmon) gets
choosing shots from the side of the field (`grandstand`, `lateralDolly`), the action shots staying Animation's. Checked in
game the same day. **Step 7 done (2026-12-08)**: doubles. A move aims at the
target its battle message names (the nearest foe in a battle seen from afar, which has no messages); a move on every
foe (no target named) plays in place; a move on the ally turns its user to it, an attack on it is a step toward it and
back, never close quarters; every Pokémon goes back to its own place after each move; paths go round the other
Pokémon's bodies (`ActorMotion.avoid` with one radius per zone). Checked in game the same day.
Step 3: every row of §8 is played from the move's
category and its tags in `choreography.json` (`MovePlan`): a physical move from afar or a status move on the opponent
steps forward (1.5 blocks, keeping 4 from it); a special move plants; a move on itself hops in place; Protect and
Substitute go home first; a two-turn move goes home on its first use and fires as its kind on the next (`ChargeTurns`: Cobblemon sends the
same animation on both turns, so the first use draws only the move's gathering layers, with every camera); a priority dash
is a blink; each hit of a multi-hit move holds the contact again; a recoil move staggers its user; U-turn heads home
after the hit and Volt Switch 15 ticks after the move began; Roar and Dragon Tail blow the target to its trainer, where
it then rests (a knock-back no longer cuts the blast: the target came straight back, 2026-12-07); a knock-out stops the Pokémon where it is, on the ground, until it is recalled. Left
for later: crash damage and confusion self-hits (they need battle messages), the Substitute doll's spot, Fly and Dig
(step 4), the recharge turn's panting (no movement). **Step 2 done and checked in game** (2026-12-07): the dash, the walk pose and the facing look right. Close quarters, backing off (§8), the stronger knock-back and the sent-out spot kept near the trainer checked in game the same day. Steps 0 and 1 done and checked in game. Step 0 (done): `move.anime.ShownPosition` is read
by every effect, camera shot and ambiance aiming at a Pokémon, the render mixin draws the model there, and each staged
battle has its own `BattleMovement`; trainers, the field frame (`BattleStage.sidePosition`) and the hall reflections
keep the entity's own position. Step 1: `battle.BattleField` (the frame, shared by v1, v2 and the movement),
`FieldGrid` + `WorldGround` (cells read from the real world's blocks), `HomeSpot` (rules of §5), `ActorMotion` (glide
and watchdog), `Choreographer` (per battle, singles, V3 only) and `BattleCameraV3`, the new default, which films with
v2's shots until step 5. The home spot is the entity's position once it has landed (20 ticks after it is first seen
active), which is its send-out spot. First in-game check (2026-12-07): the field was made bigger (6 blocks past each
home, 8 across at least), a home moved away from a trainer goes in front of them, a home is chosen again only when a
trainer stands on it or frees the sent-out spot (not at every step of a walking trainer), and the glide goes round the
trainers' safe zones by their tangents instead of through them. Step 2: a physical move plays `Step.Dash` (to a contact spot in front of
the target, a little to one side chosen by the move's name, hit held on Cobblemon's impact cue; without a cue, ended
after 25 ticks at contact) instead of `MoveLunge`'s lunge, and the attacker stays there, engaged (`ActorMotion`'s rest
spot); the target plays `Step.Stagger` (1.5 back with a jolt, shoved faster than a glide, still for 12 ticks, then dragging itself back to its rest spot at a walking pace);
`Step.BackOff` takes an engaged Pokémon to a launch distance (§8).
While gliding, `PokemonEntityPoseMixin` gives the model its walk, fly or swim pose; `Facing` turns it toward its
opponent, or toward its way home, at most 45° a tick. The shadow and labels follow the render offset;
`EntityRendererShownLightMixin` lights the model where it is shown and `EntityRendererCinematicMixin` keeps a moved
model drawn when its real box is off screen. Timings: `Choreographer` logs `[Showtime anime timing]` lines (message,
animation and impact ticks) to tune the dash: the impact cue comes about 1.2 s after the animation (Body Press, Knock Off), and some physical moves send none (Bullet Punch). Starting point: the design notes of the
same day, rewritten against the code.

## 1. Goal

Today the Pokémon stand where the server put them and only move in place (`MoveLunge`, Cobblemon's own attack
animations). The goal is a battle that looks like the anime: each Pokémon rests in its half of the field, facing its
opponent in front of its trainer, and **travels across the field** with the moves it uses and receives: it dashes in
for a physical move, jumps back before a ranged one, staggers when hit, falls when knocked out, then settles again.

The battle stays turn-based and untouched. Movement is a picture of what Cobblemon decided, never a rule: no dodging,
no range, no collision that changes anything.

## 2. Decisions (2026-12-07)

| Question | Decision |
|---|---|
| Where a Pokémon rests | **Where the fight left it** (2026-12-07): in contact after a physical move, at a launch distance after backing off. Its home spot is where it starts and where faults send it. **Home spot**: where it was sent out (usually in front of its trainer), recorded at the send-out, corrected by Showtime only when it is unusable (too close to or too far from its opponent, in the other half, in a block). See §5. |
| Pace | **Fast, anime-like**: dashes, leaps, quick recoils, timed on the move's cues (start, travel, impact). The server doesn't wait for Showtime, so every movement fits in the time the move already has. |
| First version | **Singles only.** Doubles keep today's behaviour until a later step (step 7, 2026-12-08: a move on every foe plays in place, a move on the ally turns its user to it, every Pokémon goes back to its own place after each move, the nearest foe in a battle seen from afar). |
| How players get it | **A new battle camera, V3 ("anime")**, the **default** from its release (it becomes "latest"): every player who never picked a camera gets it, movement included. Movement exists only with V3; V1 and V2 stay as they are and can still be chosen. |
| Phantasmon's battles | They get the movement too when V3 plays (decided 2026-12-07, an exception to the rule that a Showtime change leaves them identical). Whatever Phantasmon draws at a Pokémon's position must then read the shown position from Showtime's API: a Phantasmon change, made after Showtime's and announced first. |
| A Pokémon pushed during the battle (another mod) | Its home spot stays where it was sent out: the model is drawn there whatever its real position. |
| Spectators | **Yes**: a player watching a battle sees the movement too, through a spectator camera built from V3 in step 6. |
| Battles seen from afar | **Yes, if cheap**: it is (§12). |
| Models without the animation needed | **A generic set** of whole-model motions for every Pokémon, walking or flying, used when its own animation is missing (§6). |
| Trainers | **A safe zone around each trainer**: no Pokémon ever enters it (§5). |

Kept from the design notes:

1. Cobblemon is the authority: actions, order, accuracy, damage and results come from it.
2. The real entities never move: only their model is drawn elsewhere.
3. Each side's half is a preference, not a wall.
4. Readable and repeatable beats physical.
5. No tactical movement while the players choose: idle only.

## 3. What already exists

| Need | In the code today |
|---|---|
| Moving a model without moving the entity | `MoveLunge` + `PokemonLungeRenderMixin`: offsets the `PoseStack` before the Pokémon renderer draws it. |
| The field's frame | `BattleCameraV2.Field`: both Pokémon, centre, axis between the sides, side axis, gap, with damped anchors. |
| Who uses which move on whom | `ClassicBattles` reads each battle message, `BattleCameraDirector.onAction(users, targets)`. |
| A move's timing | `MoveEffects`: Cobblemon's particles are used as cues (`start`, travel parts, `impact`); `onHit`. |
| Send out, recall, knock-out | `BallSignals`, `ClassicBattleFaintHandlerMixin`, `BattleCameraDirector.onKnockOut`. |
| How a species moves | Cobblemon's `behaviour.moving` (walk, fly, swim, can walk on water). Clients never receive it from a server, so the flyers come from `air_species.json`, generated from Cobblemon's species files (2026-12-07). |
| Camera versions | `BattleCameraDirector.LATEST_CAMERA`, `ShowtimeConfig.cameraVersion`, menu choice. |
| The ground | Stadiums built of blocks (`SceneLevel`) or the real world: both can be asked for a height. |

## 4. The hard points

1. **One "shown position" for everything.** About 90 places (move effects, Pokémon effects, the camera, ambiances)
   read the entity's real position. A moving model needs one accessor, `ShowtimeHooks`-level, that gives where the
   Pokémon is drawn (real position + offset), and every one of those places must use it. Otherwise a Shadow Ball
   leaves from where the Pokémon no longer is. This refactor comes first and changes nothing visible on its own.
2. **Walking and flying poses.** Cobblemon picks a model's pose from the server's `POSE_TYPE` (stand, walk, hover,
   fly...). A Pokémon moved only on screen would slide in its standing pose. A client mixin on
   `getCurrentPoseType()` can ask for the walk or fly pose while Showtime moves it. To verify on real models (some
   have no walk pose).
3. **Time.** The server sends the next message on its own schedule. A movement starts on a cue and must end before
   the next one; if a new move starts early, the current movement is cut short and blended, never queued.
4. **The same picture for both players, without a network.** Showtime is client-only and each client stages the
   battle alone from the same messages. Every random choice is seeded by the battle, the turn and the move, so both
   clients draw the same paths. Players without Showtime see the Pokémon still, as today. Two limits: a cue reaches
   each client at its own moment (lag), so the same path may start a little earlier on one screen; and a player who
   picked another stadium has other ground under the field, so the paths may differ where the grounds differ.
5. **What Minecraft draws at the real position.** Moving the model through the `PoseStack` leaves behind everything
   drawn from the entity's own position: its **shadow**, its **name tag** and the labels other mods draw over it
   (Battle Extras, catchindicator), the **light** it is lit with (sampled at the real block), and the **culling** (an
   entity whose real box is off screen is not drawn at all, even if its model is moved into view). Each needs a hook:
   shadow and labels moved or hidden, light sampled at the shown position, the render box widened while moved.
   Cobblemon's own send-out and recall beam must be checked too (drawn toward the model or toward the entity).
6. **The field moves.** Trainers may walk during a battle; the field re-centres in steps (`BattleAmbiance`,
   `FIELD_STEP`). Safe zones follow the trainers, and the cells are rebuilt when the field moves; home spots are kept
   if still usable.

## 5. The field

- **Frame**: from `BattleCameraV2.Field`, extracted to a shared `BattleField` (the camera and movement read the same
  one). Local coordinates: `x` along the axis from side A to side B, `z` across, `y` up.
- **Home spot**: recorded at each send-out (`BallSignals`, beam mode 1): where the Pokémon came out, usually in front
  of its trainer. It is the anchor of everything:
  - the spot it settles back on after a move, and the one moves aim for when they back off (Protect, Detect, a
    special move from range: "back home" first, another spot only if home doesn't fit);
  - **the fallback**: if anything goes wrong (its offset grows absurd, a path is lost, a move is cut, nothing heard
    for a while), the model glides back home. A watchdog checks it every tick.

  A home spot is corrected only when unusable: closer to the opponent than a minimum gap, farther than the stadium,
  in the other half, inside a block or over a hole. Then it moves to the nearest usable cell, in front of its trainer.
- **Safe zones**: a cylinder around each trainer (about 2 blocks, more for a big Pokémon) that no path and no spot
  may enter. It avoids models walking through the players and keeps the camera's shots behind the trainers clear.
- **Sizes**: each Pokémon is a cylinder (radius from its bounding box width, height from its height).
  Contact distance = radius A + radius B + margin.
- **A grid for choosing, curves for moving.** The field is cut into cells of one block (Minecraft's own grid), built
  once when the field is set: each cell knows its ground height and whether it is usable (inside the field, not in a
  safe zone, not in a block, not over a hole, water or not). Choosing a spot ("contact with X", "back off", "home")
  is then a cheap search among cells, the same on both clients. The movement itself is not cell to cell: a smooth
  curve between the start and the chosen cell's centre, its height read from the cells it crosses. Cell-to-cell
  steps would look robotic, the anime look comes from the curves.
- **Limits**: a spot outside the usable cells is moved to the nearest usable one, or the movement is dropped (the move
  still plays, from where the Pokémon stands).

## 6. Movement

- **Controller** (`move.anime.Choreographer` or similar): for each Pokémon, current offset, target, path, progress.
  It never decides anything about the battle: it is given an intention ("dash to contact with X", "back off to
  range", "stagger away from X", "return home") and moves the model.
- **Paths**: smoothstep for a step, Bézier arcs for leaps and flights, a short overshoot and settle on arrival. Speed
  from the movement profile.
- **Profiles**, from `behaviour.moving`: walker, flyer (keeps a height above the ground, set levels), swimmer on water,
  floater (Ghosts, Psychic floaters: glides, no steps). One generic profile first.
- **Animations**, in this order:
  1. the species' own Cobblemon animations, played by name: Cobblemon 1.8.1 ships 977 animation files, with
     `ground_walk` (600), `ground_run` (220), `air_fly` (111), `physical` (106), `special` (97), `status` (98),
     `recoil` (216), `faint` (224), `battle_idle` (431). The walk and fly poses come through `POSE_TYPE` (§4);
  2. otherwise **the generic set**: whole-model motions that need no bone, as `MoveLunge` does, so they fit every
     model: a bounding run (hops), a glide, a dash with a lean, a leap, a recoil, a stagger, a fall. One set for
     walkers, one for flyers and floaters.

  LeagueWay (checked in its jar, 0.7.0): its Pokémon animations are copies of Cobblemon's own files (101 species in
  `assets/leagueway/animations/cobblemon/`, the same names: `ground_walk`, `physical`, `recoil`...), played through
  GeckoLib for its pets and its battle screen. It uses no outside animation library: the same files are already in
  every player's Cobblemon, so Showtime reads them from there, nothing to copy.

  Community animation packs (searched 2026-12-07; which one LeagueWay's next version uses is not known): CobbleMotion,
  Fresh Motion (MPL-2.0), Oj's Animations, DeCubes MoAnimations add per-species animations (idle, walk, fly, some
  attacks) to models that lack them, as resource packs in Cobblemon's own format. None is a generic set for every
  Pokémon. Since Showtime plays animations by name through Cobblemon, a player who installs one of those packs gets
  its animations in step 1 for free. Showtime ships none of them (their licences differ, and Cobblemon's format lets
  players choose).

  **CobbleMotion is recommended, optional** (decided 2026-12-07): it gives a walk, run or fly cycle to many of the
  models that have none, so Showtime's movement looks animated on them. Showtime still draws every path; CobbleMotion
  only animates the body on the way. It is declared as an optional dependency on Modrinth and recommended in the
  description; never required (a resource pack, not a mod) and never bundled.
- **Facing**: the model turns toward its target while it moves (the same idea as `LivingEntityRendererFacingMixin`
  for trainers).

## 7. Ground and air

Two layers of movement, in **one** space (one field, the same cells, the same limits), not two arenas:

- **Ground**: walkers, and swimmers on water cells.
- **Air**: flyers and floaters. Their home spot is above their home cell, at a set height (two or three levels by
  size: a Pidgey low, a Rayquaza high), with a slow bob. They move by glides and arcs, never steps.

Each Pokémon has a layer, from `behaviour.moving`, that can change during the battle:

| Event | Layer |
|---|---|
| Roost, Smack Down, Thousand Arrows, Gravity, Ingrain | lands (ground) until the effect ends or it is switched out |
| Magnet Rise, Telekinesis | rises (air) for the effect's turns |
| Fly, Bounce (first turn) | leaves the frame upward, comes down on the target on the second turn |
| Dig, Dive (first turn) | sinks out of sight (into the ground, the water), comes up under the target |
| Phantom Force, Shadow Force (first turn) | fades out, reappears beside the target |

The layer only says where the Pokémon prefers to be. It never decides whether a move hits: the battle does.

**Contact across layers** (a physical move between ground and air):

| Attacker → target | Picture |
|---|---|
| Ground → air (Close Combat on a Charizard) | the attacker leaps in an arc to the target's height; if the target is too high for the attacker's size, the target swoops down to meet it on the impact, then climbs back; the attacker leaps back, or (one time in two) drops straight down and runs back along the ground |
| Air → ground (Brave Bird on a Garchomp) | a dive onto the target, a pull-up after the hit, back to its height |
| Air → air | a dash at height, as on the ground |
| Ground move on a flyer (Earthquake, Spikes) | Cobblemon says it doesn't affect it: no hit shown, the flyer holds |

A special move across layers only turns and aims: no climb or dive is needed.

## 8. Choreography by kind of move

| Kind | Before | On impact | After |
|---|---|---|---|
| Physical, contact | dash to contact distance, slight side offset (already in contact: strikes there) | the hit (move effect), the target is knocked back 1.5 blocks with a jolt, stays still a moment, then drags itself back slowly | the attacker stays in contact, engaged |
| Physical, no contact (Earthquake, Rock Slide) | short step forward, or a leap for falling moves | target staggers | settle |
| Special | an engaged Pokémon (either side's) backs off to a launch distance, still facing its opponent, and rests there | target staggers or holds | settle |
| Protection (Protect, Detect, King's Shield...) | back home first, then holds | the hit is blocked in front of it | holds home |
| Status on self | from home, a hop (as `MoveLunge`) | — | — |
| Status on the opponent | a step forward | — | settle |
| Missed | same approach | the target dodges: it waits for the attack, jumps 1.3 blocks aside with a hop, holds, goes back (Cobblemon's "But it missed.", 2026-12-07) | the attacker backs off, never engaged |
| Failed / protected | same approach, the hit is blocked | — | settle |
| Knock-out | — | the fall, where it stands (a flyer falls to the ground) | stays there until recalled |

Close quarters (2026-12-07): fighters stay at close range and ranged Pokémon keep their distance, decided by the move
used, not by the species. A non-physical move makes its user back off first when it is engaged or in close quarters (it was come at),
and an engaged opponent backs off too: quickly, to 0.75 × the gap between the homes from its opponent, 4 blocks at
least, checked like a home spot. When its opponent falls or is recalled, an engaged Pokémon waits a moment (the fall),
then walks home at a calm pace; after 6 s with no move in the battle it walks back to a launch distance. Its home spot
is only for faults, knock-outs and trainers walking onto spots. While one side has no Pokémon out (a knock-out, a
switch), the other keeps its place: dropping it had snapped it back to its entity like a teleport.

Sent-out spot (2026-12-07): where Cobblemon sends a Pokémon out is kept even inside its trainer's safe zone, unless the
trainer touches its body (`HomeSpot.settleSentOut`); a big Pokémon slid away at once otherwise. A model inside a zone
heading away from its centre goes straight out.

Recall and field effects (2026-12-07, checked in game): a Pokémon going back into its ball is kept where it was shown until its entity
is removed (it had jumped back to its entity's spot). In V3 the lasting side effects (hazards, screens, tailwind) and the
field-wide ones (terrain, weather, rooms) stand on the field built from the sent-out spots
(`Choreographer.sideAnchor`), not on the moving Pokémon. An engaged Pokémon backs off by itself after 15 s of calm, not
6 (it left before the next turn began). Still to check in game: the Terastal, Mega and Z set pieces on a moved
Pokémon.

Moves that need their own rule (each is a line in the choreography table, data-driven like the move specs):

| Moves | Picture |
|---|---|
| Multi-hit (Double Kick, Bullet Seed, Rock Blast...) | stays in contact, one stagger per hit, back after the last |
| Two-turn (Solar Beam, Sky Attack, Meteor Beam) | charges at home on the first turn, fires on the second |
| Recharge (Hyper Beam, Giga Impact) | holds still, panting, the turn after |
| Priority (Quick Attack, Extreme Speed, Aqua Jet) | a much faster dash, close to a blink |
| Pivot (U-turn, Volt Switch, Flip Turn) | hits, then heads back toward its trainer for the recall |
| Forced switch (Roar, Whirlwind, Dragon Tail, Circle Throw) | the target is blown back toward its trainer before the recall |
| Recoil, crash, confusion self-hit | the user staggers after its own move |
| Substitute | the doll stands on the home spot, the Pokémon steps aside behind it |
| Counter, Mirror Coat, Metal Burst | waits at home, strikes back on its turn |
| Teleport, Baton Pass | no travel: the recall |

The move effect (signature, motif) keeps its own drawing; it just starts and lands where the Pokémon are drawn.
`MoveLunge` is kept for the other cameras and becomes the "in place" part of a V3 movement.

## 9. The V3 camera

Built on V2 (low shots, clean cuts, spring arm, checked shots), plus shots made for movement: following a dash from
the side, a wide two-shot when both move, a push-in on the impact, the attacker's landing. It frames the shown
positions, not the real ones. Choosing V3 turns movement on; the other cameras keep today's behaviour.

## 10. Steps

| Step | What | Done when |
|---|---|---|
| 0 | Shown-position accessor used everywhere; movement state kept per battle, not in one static (§12) (no visible change) | every effect, camera and ambiance reads it; tests pass; a battle looks the same |
| 1 | `BattleField` shared, the field's cells, safe zones, home spots and the watchdog, V3 camera = V2 copy | in V3, both Pokémon stand on their home spots, on the ground, facing each other; a forced fault sends them home |
| 2 | Measure first: the time between a move's message, its animation, its impact cue and the next message, on real servers (the budget every movement fits in). Then the movement controller, poses, facing, shadow / labels / light / culling (§4.5): physical dash and return | a Tackle dashes in, hits on the impact cue and comes back, in walk pose; also with CobbleMotion installed (it replaces the posers of the species it animates: the walk pose must still be asked) |
| 3 | Special, status, miss, knock-out choreographies, then the special rules (multi-hit, two-turn, pivot...) | every row of §8 |
| 4 | The air layer and swimmers: heights, layer changes, contact across layers (§7) | a Charizard holds its height; a Machamp's Close Combat on it leaps up; its Brave Bird dives; Roost lands it; Fly leaves the frame |
| 5 | V3 shots made for movement | §9 |
| 6 | Battles seen from afar, spectators and their camera (from V3; the roadmap's spectator camera) | a battle watched or seen from afar moves as the players' own |
| 7 | Doubles | four Pokémon avoid each other |

Each step is tested and validated in game before the next. The capture tool (`tools/move_capture.py`) films the same
moves before and after.

## 11. Tests

- Unit tests for everything without Minecraft: the field frame, home spots, contact distance, paths, the seeded
  choices (same seed → same path), the time budget (a movement fits between two cues).
- In game: a move of each kind, with and without a stadium, near walls and water, against a big and a small
  Pokémon, both players watching (same picture on both screens).

## 12. Battles seen from afar: the cost

What "seen from afar" is today: a mod drives Showtime for battles the player doesn't watch (Phantasmon's field view:
other players' battles around, `BattleAmbiance.startDistant`). Those battles already play their send-outs, moves
(`MoveAnimationMixin`, the particle cues) and set pieces here; only the camera, the screen and the music are left out.

So the inputs are already there: who moves (the animation packet's entity), on whom (the impact cue), send-outs (the
beam). Only two things cost:

1. **Several battles at once.** Today Showtime keeps one battle's state in statics. The movement state must be kept
   per battle from step 0 (a map battle → choreographer), or adding battles seen from afar later means rewriting it.
   Done from the start, it costs little.
2. **No battle message.** Without the messages, a move's kind (physical, special, status) comes from Cobblemon's move
   data, and a miss can't be told from a hit: a battle seen from afar always shows the hit. Acceptable from afar.

Estimate: **cheap** if per-battle state is in step 0, about a tenth of the work of steps 1 to 3, mostly tests (two
battles side by side). The per-frame cost is a few models per battle. Classic Cobblemon battles of other players
nearby (not driven by a mod) are not covered: Showtime doesn't stage them today.

## 13. Open questions

None at the design level (2026-12-07). The measures of step 2 (time budget) and the checks of §4 (poses, beam,
shadow, culling) may reopen some.
