# Roadmap

Features not built yet, by priority. Nothing here is promised; each item says what it needs. When one lands, move it to
features.md.

## Next

1. **Hand-made polish of the most used moves** (in progress). Since 2026-11-26 moves are redone in batches of 50, by
   National Dex usage (`move-usage.csv`), filmed before and after with the capture tool: 151 done so far, the list in
   [move-redraws.md](move-redraws.md). Each gets a hand-tuned spec in `tools/moves.py`, with a signature motif
   (`move/Signatures*`) for the ones that deserve their own drawing.
2. **Move preview in the menu.** A "Moves" section in the menu that plays any move on the preview, replacing the
   removed `/showtime preview move` (its code was deleted on 2026-11-10: `MoveEffects.create` and a fixed target
   point ahead of the player are enough to rebuild it).
3. **Anime-style movement and a V3 camera.** The Pokémon travel across the field with their moves (dash, leap, recoil),
   singles first, through a new "anime" camera. Steps 0 to 5 done (2026-12-07); left: battles seen from afar and
   spectators (6), doubles (7): [anime-movement-plan.md](anime-movement-plan.md).
4. **Release on Modrinth and CurseForge.** Everything is ready in `Documentation/publication/`; gallery to record.

## Later

- **Per-ambiance music**: an ambiance may name a music folder, used when the player's pack has one.
- **More intros**, each after another game's style (favourites and "only play my favourites" already exist).
- **Capture effects** for wild battles, as an option, if wild battles ever get staged (they are left alone on
  purpose today: they are frequent and short).
- **Spectator camera**: cinematic shots for a player watching a classic battle (planned in step 6 of the anime-style movement).
- **Configurable keybind actions** in battle (toggle camera, next track) without the mouse.

## Ideas to evaluate

- NeoForge build (Cobblemon ships for both loaders); needs the mixins checked against NeoForge's Cobblemon.
- Triple battles: doubles are framed since 2026-11-27 (`BattleStage.activePokemons`); triples were never tried.
