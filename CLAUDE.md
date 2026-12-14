# Cobblemon Battle Showtime: agent context

Load this file before working on the mod. It is the short version; the details live in `Documentation/`.

## What it is

A **client-only** Fabric mod (Minecraft 1.21.1, Cobblemon 1.8.1, Java 21) that stages Cobblemon battles: cinematic
camera, drawn intros, 884 redrawn moves, Z-Move / Mega / Tera set pieces, Poké Ball effects, lasting field and
Pokémon effects, battle ambiances, trainer animations and resource-pack battle music. It never needs anything on the
server, and every client stages its own view from the packets Cobblemon already sends.

Two kinds of battle feed it:

- **Classic Cobblemon battles** (player vs player, NPC trainers; wild battles are deliberately left alone), read from
  Cobblemon's client packet handlers (`classic/`, `mixin/Classic*`).
- **Battles staged by another mod through the public API** (`api/`): Phantasmon's locally simulated "Ghost" battles.
  Their packets go through the same Cobblemon handlers, flagged by `ShowtimeHooks.handlingForeignPacket()`.

## Project sheet

| Setting | Value |
|---|---|
| Distribution | public GitHub and CurseForge (Modrinth dropped 2026-12-14) |
| Main branch | main |
| Commit | after her in-game validation |
| Push | with the commit |
| Deployment | automatic (see the family `CLAUDE.md`) |
| Release | on her order; she publishes on the mod platforms |
| Version | `gradle.properties` |
| Code and commit language | English |
| Documentation language | English |
| License | Apache-2.0 |

## Where to read next

| Need | File |
|---|---|
| How the code is organised, the battle flow, the mixins | [`Documentation/architecture.md`](Documentation/architecture.md) |
| What is done (feature list) | [`Documentation/features.md`](Documentation/features.md) |
| Known bugs and how to fix them | [`Documentation/known-bugs.md`](Documentation/known-bugs.md) |
| What to build next | [`Documentation/roadmap.md`](Documentation/roadmap.md) |
| The public API other mods use | [`Documentation/api.md`](Documentation/api.md) |
| JSON formats: moves, ambiances, animations, music, config | [`Documentation/data-formats.md`](Documentation/data-formats.md) |
| Other mods we must live with (DeltaClient, Iris, Battle Extras…) | [`Documentation/compatibility.md`](Documentation/compatibility.md) |
| Building, running, testing in game | [`Documentation/testing.md`](Documentation/testing.md) |
| Publishing on CurseForge | [`Documentation/publication/`](Documentation/publication/) |

## Build

- Gradle needs **JDK 25** to run (Loom); the bytecode targets Java 21. Do not "fix" the toolchain to 21.
- `./gradlew build` → `build/libs/cobblemon-battle-showtime-<version>.jar`.
- `./gradlew build publishToMavenLocal` when a dependent mod (Phantasmon) must compile against the new jar.
- Version: `version` in `gradle.properties`.

## Hard rules

1. **Client only.** No server code, no packets of our own, no commands. Everything is read from what Cobblemon sends.
2. **One key, one menu.** Every setting goes in the menu (`gui/ShowtimeMenuScreen`), opened by its key (unbound by
   default since 2026-12-06) or from Mod Menu. Never add a chat command.
3. **The public API is a contract.** Dependent mods may only use the `api` package and the public static methods of
   `BattleCinematic`, `BattleCameraDirector` and `BattleShowtime`. Changing them breaks those mods: keep them
   backward compatible, or bump the major version.
4. **Foreign battles stay intact.** Every change must keep battles staged through the API working exactly as before.
5. **Never block the battle.** The server does not wait for the show. Effects play alongside; nothing may hold a packet
   or a choice.
6. **No game assets.** Effects are built from Minecraft's own particles, blocks and items. Nothing ripped from Pokémon
   games.
7. **Optional dependencies stay optional.** Player Animation Library, Mod Menu, Iris, Battle Extras: detect with
   `FabricLoader.isModLoaded`, load their classes by name, degrade silently.
8. **Hook Cobblemon's handlers at HEAD, priority 500.** DeltaClient (Cobblemon Academy modpack) cancels several of
   Cobblemon's battle handlers; injections at RETURN, or at HEAD with a higher priority, never run when it does.
9. **One vertex buffer at a time.** Never keep a `VertexConsumer` across a call that asks the buffer source for another
   one (rendering a block or an item does). It crashes with "Not building!" without Iris.
10. **English everywhere**: code, comments, docs, commit messages. Player-facing text goes through the lang files
    (`en_us.json`, `fr_fr.json`), both kept complete.
11. No personal names in code or docs. Explain a decision by its reason; a date is enough to place it.

## Code conventions

- Package `com.mystaria.showtime`; tabs; one public class per file; client thread unless a comment says otherwise.
- Comments explain *why* (the constraint, the bug avoided); the code says what.
- Static singletons per feature (`MoveEffects`, `FieldEffects`, `BattleAmbiance`…) with `tick()`, `render(...)` and
  `reset()`. Every one is reset when a battle starts and when it ends, on disconnect and on a world change.
- Config writes are atomic (`ShowtimeConfig.write`). A missing or broken file means defaults.
- Generated data is rewritten by the scripts in `tools/`, never edited by hand (see data-formats.md).

## Battle camera versions

`BattleCameraDirector` keeps the battle's state and forwards to the camera version playing (players only see their
names: Legacy, Revolution, Animation): v1 is its own shots, v2 is `BattleCameraV2` (Pokémon Battle Revolution style, block and people avoidance, damped), v3 is `BattleCameraV3` (anime:
the Pokémon move about the field, `move.anime`, with its own shots that film from the side of the two Pokémon). All
three read the same `BattleField`. The setting stores 0 for
"latest", the default: a new camera becomes the default for everyone who never picked one. To add a v3: a new class
beside `BattleCameraV2`, forward to it like v2, and raise `LATEST_CAMERA`. Never delete an older camera in the same
change that adds a new one.

## Update check

`UpdateChecker` reads the latest GitHub release of this repository (constant `API`, its tag `v<version>`) and links to
the CurseForge page (constant `PAGE`). Version numbers are compared numerically (`1.10.0` > `1.9.2`), so keep `version`
in `gradle.properties`, the release tag and the CurseForge file version identical.

## The music resource pack

"Cobblemon Battle Showtime Resource Pack" brings the battle music. Its tracks are copyrighted game music: **never commit
them**, the repository only holds the empty template (`resourcepack-template/`). The full pack lives in the test
instances' `resourcepacks/` folders.

- **Folders:** `battle` (from the intro to the end), `victory`, `defeat`. There is no intro folder: the battle music
  starts with the intro.
- **Lobby music is not Showtime's.** Showtime alone has no lobby. A mod with one turns the `lobby` track on
  (`ShowtimeHooks.enableLobbyMusic()`); only then does its tab show in the menus. Phantasmon does, and its own
  "Phantasmon Additional Resources" pack brings the tracks (`assets/phantasmon/sounds/music/lobby/`, 101 encounter
  themes; since 2026-12-13 it also holds the new Mega models).
  Never mention the lobby in Showtime's player-facing texts.
- **Names:** `<game>_<title>.ogg`, lower case, no "pokemon", "ost", quality tags or numbers (`oras_vs_wally.ogg`). Game
  codes and their generations are in `BattleMusic.GAMES` / `GENERATIONS`; the menu shows "ORAS · Vs Wally" and filters
  by generation. `tools/music_names.py` renames downloaded tracks to this convention.
- **Version:** in `pack.mcmeta`'s description and the pack's `README.txt` (v1 = 281 tracks with the lobby; v2 = 180, the lobby moved to the Phantasmon pack, 2026-11-09). Raise it when
  tracks are added, removed, renamed or moved.
- **Loudness:** every track is normalised to **−14 LUFS integrated, true peak ≤ −1.5 dBTP** (EBU R128) with
  `tools/normalize_music.py` (two-pass ffmpeg `loudnorm`, linear gain when the peak allows it, re-encoded as Ogg
  Vorbis q6, 48 kHz). Before normalising, the v1 tracks spread over 32 dB (−38.5 to −6.8 LUFS, many battle tracks
  clipping above 0 dBTP). Normalise every new track the same way before adding it, or volumes drift apart again.
- The audio scripts use the ffmpeg bundled by the `imageio-ffmpeg` Python package.
- Player choices (unticked tracks, favourites, "only my favourites") are in `config/cobblemon_battle_showtime-music.json`.
  A folder with every track unticked plays silence on purpose (Cobblemon's and Minecraft's music stay off).

## Working on it

- Before saying something works, test it in game: most of the mod is visual and depends on real server packets
  (testing.md has the checklist).
- When a bug is found and not fixed, add it to `Documentation/known-bugs.md` with how to fix it. When a feature lands,
  move it from `roadmap.md` to `features.md`.
- When an in-game result contradicts the code, look for another mod hooking the same Cobblemon class (scan the
  modpack's jars) before changing the logic.
