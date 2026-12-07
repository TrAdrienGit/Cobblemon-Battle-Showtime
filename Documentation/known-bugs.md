# Known bugs and limits

Each entry: what happens, where, and how to fix it. Remove an entry when its fix is checked in game; add one as soon
as a bug is found and not fixed right away.

## To verify

| Item | Why it is open |
|---|---|
| Mega / Z / Tera set pieces in classic battles | The fix (owned Pokémon names unwrapped, handlers at HEAD) can only be checked on a server that allows these mechanics, such as Cobblemon Academy with DeltaClient. Base Cobblemon has none. |
| First-throw camera shot of a classic NPC battle | Written, never seen in game (in player vs player the intro hides it). |
| Trainers not facing each other in a player vs player intro | Seen once (2026-11-09), not reproduced. If it comes back: note the intro and the scene, the stand-ins' angles are set per scene in `BattleIntroScreen`. |
| Side effects for a spectator | Screens and hazards are placed "ally / opponent" from the local player's view; a spectator of a classic battle may see them swapped. Check what Cobblemon sends spectators; if needed, derive the side from the message's `p1` / `p2`. |

## Bugs

| Bug | Effect | How to fix |
|---|---|---|
| Choosing "no ambiance" in the menu near a battle seen from afar stops that battle's ambiance | Rare | In `BattleAmbiance.preview`, do nothing when the id is `none` and a non-preview ambiance plays. |
| Cobblemon logs an error at every move for models whose data names an animation they lack (Moltres' "special") | Log noise, not ours | Cobblemon's own lookup; Showtime caches its own check (`MoveLunge.KNOWN`). Report upstream. |

## Performance

| Item | Effect | How to fix |
|---|---|---|
| `TrainerEmotes.facingYaw` scans every entity, per trainer and per frame, when the opponent is not a player | Light cost in a crowded world | Cache the opponent entity by UUID, refreshed every second. |
| `PlayerAnimatorEmotes` checks "shaders on?" by reflection for every bent bone | Light cost | Read Iris' state once per frame and keep it. |

## Polish

| Item | Effect | How to fix |
|---|---|---|
| Close-up shots read the Pokémon's position without interpolation between ticks | Slight judder when the Pokémon flies or moves | Use `entity.getPosition(partialTick)` in `closeUp`, `following` and `actionShot`. |
| Menu preview framed with the FOV setting, not the effective FOV (sprint, effects) | Character slightly off-centre while sprinting | Read the FOV through `GameRenderer#getFov`. |
| Trainers out of sight at a battle's end stay in memory until the next battle | None visible | Clear a trainer's state at `end()` when unseen for a while. |
| `MoveLunge.hasAnimation` makes Cobblemon log a MoLang error with a stack trace for a model without a `special` (or `physical`) animation (Heatran, Moltres, 2026-12-07) | Log noise only: Cobblemon catches it, the move plays | Ask the model whether the animation exists before `getAnimation` (its animation map, or `PosableModel.getAnimation` only when the key is known), or cache the species that failed so it is asked once. |
| First camera (v1) kept as a fallback | Unused by default | Delete its shots in `BattleCameraDirector` (and `unclip`) once nobody needs it; keep the version setting for later cameras. |

## Limits (by design or external)

| Limit | Reason |
|---|---|
| The opponent's team size is unknown in a classic player vs player intro: no balls are drawn for them | Cobblemon only sends a client its opponents' active Pokémon. Read from Cobblemon Battle Extras when its server side is installed; Phantasmon gives it for its battles. |
| Elbows and knees stay straight under shader packs | Bending (bendy-lib) turned the skin's outer layer black under shaders. Revisit if a way to bend without it appears. |
| The cosmos ambiance hides the whole world as soon as the player is inside the field's circle | With Sodium, hiding only the blocks inside the circle is not simple. |
| Cobblemon's move sounds and poses are kept | They come from the server; only particles are replaced. |
| Spectators of a foreign battle don't get the battle's ambiance | The API only forces it on the players; the driving mod would need to pass it on. |
| Pyro Ball is redrawn only when Cinderace uses it; Scorbunny and Raboot keep Cobblemon's burst | Cobblemon's generic Pyro Ball sends the "special" pose and Flamethrower's particles, nothing named after the move. Mapping it would mean guessing the move from a borrowed particle. |
