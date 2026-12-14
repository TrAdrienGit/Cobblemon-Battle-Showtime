# Completed features

Everything here is in 1.0.0 and was checked in game unless marked otherwise. When a feature lands, add it here and
remove it from roadmap.md.

## Battles staged

| Battle | Intro | Camera | Music | Moves, balls, effects | Mega / Z / Tera |
|---|---|---|---|---|---|
| Player vs player | Yes | Yes | Yes | Yes | Yes (when the server allows them) |
| NPC trainer | No | Yes | Yes | Yes | Yes (when the server allows them) |
| Wild Pokémon | No (by design) | No | No | No | No |
| Foreign battle through the API | Driven by that mod | Yes | Yes | Yes | Yes |

## Camera (`battle/BattleCameraDirector`, `battle/BattleCameraV2`, `battle/BattleCameraV3`, `battle/BattleCinematic`)

- **Third camera (v3, "anime", default since 2026-12-07, `BattleCameraV3`)**: the Pokémon move about the field
  (`move.anime`, singles and doubles; see anime-movement-plan.md). Each Pokémon has a home spot on a surveyed field
  (the flat ground between the arena's walls, under no low ceiling, sized from the trainers and the Pokémon); a
  physical move dashes it into close quarters, where fighters stay until a move at range, a fall or a calm spell makes
  them back off; hits knock the target back (it holds still, then drags itself back), a missed move is dodged (as soon as Cobblemon says it missed, which is when the hit would land), Roar and
  Dragon Tail blow it to its trainer, U-turn heads home, two-turn moves charge first. Flyers (read from
  `air_species.json`) come out of their ball at their height and hover there; ground and air meet by leaps (back by a
  leap or by a drop and a run along the ground) and dives;
  Roost, Smack Down, Gravity and Magnet Rise change layers; Fly, Dig and Phantom Force leave sight between their turns.
  Every glide speeds up and brakes. Its shots film a move from the side of the line between the two Pokémon, follow
  them as they move and keep the eye out of their bodies. Validated in game 2026-12-07 (steps 0 to 5).
  Battles seen from afar (declared by another mod through `ShowtimeHooks.stageDistantBattle`) move the same way when
  the viewer's own camera is Animation; a missed move is not dodged there (no battle messages reach the viewer). A
  spectator gets choosing shots from the side of the field (a high grandstand view facing mid-field, or a lateral
  dolly), the action shots staying Animation's. Validated in game 2026-12-08 (step 6).
  Doubles (step 7, validated 2026-12-08): a move aims at the target its battle message names (the nearest foe in a
  battle seen from afar); a move on every foe plays in place; a move on the ally turns its user to it (an attack on it
  is a step toward it and back); every Pokémon goes back to its own place after each move, and paths go round the other
  Pokémon's bodies. Bigger battles keep still Pokémon.
- **Second camera (v2, default from 2026-11-09 to 2026-12-07, `BattleCameraV2`)**, after Pokémon Battle Revolution: low shots at the
  Pokémon's height, each drifting slowly, joined by clean cuts. A move is a three-quarter shot behind the attacker,
  then a cut onto the target when the hit lands (Cobblemon's impact cue, or 1.6 s), held while it reacts. Shots are
  checked before they start (sampled along their length; inside blocks or blocks hiding the subjects → a mirrored,
  closer or higher variant); while one plays, a spring arm keeps the eye in front of anything that comes between it
  and its subject; the field's anchors and the eye and aim are damped springs, so lunges and bobs don't shake the
  frame. People around the field (trainers, players, NPCs) count as obstacles too. Validated in game 2026-11-09.
- **Camera version setting:** "Battle camera: latest (Animation) / Legacy / Revolution / Animation" (v1, v2, v3 in the
  code and config; players only see the names, `settings.camera_name_<n>`). "Latest" (the default, stored as 0) always
  plays the newest camera, so a fresh install gets each new version; a number stays on that one. The first camera is
  kept as a fallback.
- **First camera (v1):**

- Cinematic camera during the battle: wide shots, the attacker then the target, close-ups on hits, switch-ins and
  knock-outs (3 s).
- First throw of a classic battle filmed (not visible in player vs player with an intro, which hides it).
- Free camera ⇄ cinematic with one click on the battle screen; per-battle-kind default in the settings.
- Hiding the battle screen with Cobblemon's R key frees the camera too; showing it again brings the cinematic camera
  back, unless the player had switched it off themselves (2026-11-11).
- No first-person hand during cinematic shots, and no crosshair while Showtime films.
- Doubles battles (2026-11-27): the cameras frame the middle of a side's two active Pokémon
  (`BattleStage.activePokemons`), and the battle panel keeps clear of Cobblemon's doubles tiles.
- Effect speed (API 1.8, 2026-11-30): another mod may speed up or slow down the staged effects
  (`ShowtimeHooks.setEffectSpeed`, 0.25 to 8; Phantasmon's replays at ×2 and ×5).

## Intros (`battle/BattleIntroScreen`)

- **Sixteen intros**, each with its own length and the generation of the game it is after:
  - 2D: X/Y (eyes-meet box, diamond wipe, panel), Sword/Shield (diagonal VS split), Diamond/Pearl (Poké Ball wipe,
    burst, platforms), Emerald (rolling ball), Battle Revolution **match card** (blue stage, team cards, VS, ball wipe),
    Sun/Moon **vortex** (rainbow burst, the opponent posing in a turning vortex, their throw), Ultra Sun/Moon
    **surge** (colour starburst, out of the white into a ring of lightning, iris closing on a Poké Ball), Omega Ruby/Alpha
    Sapphire **silhouette** (checker of diamonds, balls rolling across the black, the silhouette taking its colours).
  - Retro revisits, the old 2D transitions redrawn over a 3D battlefield (2026-11-10): Red/Blue **clock** (two hands
    sweeping to black, the field in Game Boy greens, the colour flooding in), Gold/Silver **stairs** (flashes, a
    staircase of raised blocks, warm Johto light, silhouettes taking colour), Diamond/Pearl **blinds** (two flashes,
    a spinning Poké Ball, blinds sliding shut and open). Their shared battlefield (`backdrop`, `platform`) has a layered
    sky, sun, clouds, hills, mown ground and grass, and platforms with shadow and thickness.
  - World camera: Colosseum **twisting world** (the view spinning into a spiral, a wide shot of the opponent, both
    from the ground), Black/White (zoom into the opponent), Battle Revolution **entrance** (wide orbit under
    "<biome> Colosseum", close shots with names and lines), Battle Revolution **face-off** (montage of rising and
    arcing close shots, both in profile round a "VS"), Scarlet/Violet **showdown** (over each shoulder, name tags, a
    crane rising on "Battle start!", no screen at all).
- **Intros page in the menu**, as the music's: generation filters, favourites, on / off, "only play my favourites",
  enable / disable all, and a preview (in a world, outside a battle; back to the page after). A player vs player battle
  picks among the player's enabled intros; all off = no intro. Choices in `config/cobblemon_battle_showtime-intros.json`.
- Battles staged through the API (Phantasmon) keep the intro their mod picks: the ordinal is shared, new intros always
  go at the end of `BattleCinematic.Intro`.
- **Other mods' intros** (1.2.0): a mod registers its own (`ShowtimeHooks.registerIntro`), drawn on the same screen
  with Showtime's helpers; they come after Showtime's, under a "Special" filter in the menu, and play by name.
- **Reserved content** (1.2.0): an intro or an ambiance may be reserved; it then shows in the menus and is picked only
  for the players another mod unlocks it for (`ShowtimeHooks.setUnlocks`). Imposed on a battle, it plays for both. An
  intro can name its star, whose intro it is, so that it features them on both screens.
- The trainers are drawn at any distance during the intro; the stand-ins keep their own angle.
- The battle runs underneath; Cobblemon's battle screen comes back when the intro ends.
- After an intro, the filmed send-outs (opponent's Pokémon, then ours over the shoulder) blend straight into the
  battle camera's first shot when it films the battle (2026-11-25), back to the player's view only when it is off.

## Moves (`move/`)

- 884 moves redrawn: 181 hand-tuned specs, 669 composed from each move's data, 34 Z-Moves in three acts (charge,
  attack, finale; bigger and longer). Every move is a move file played by `LayeredMove`; Shadow Ball, once a class of
  its own, is a motif like the others since 2026-11-26 (same look, without the squid-ink squares).
- More than 70 motifs: blows, claws, swords, punches, kicks, fangs, hammers, tails, wings, projectiles, beams, jets, waves,
  coins, meteors, rocks, tornadoes, the Fire Blast star, the Moon…, with real Minecraft blocks and items.
- Signature motifs (`move/Signatures`, 2026-11-26): the 50 most played moves (Smogon National Dex) get a drawing of
  their own, reviewed with the move capture tool. Earthquake heaves the ground in waves of real blocks, Stealth Rock and
  Stone Edge are pointed crystals, Swords Dance gathers real swords into a crown, Substitute pops a wool doll, Draco
  Meteor slants burning blocks onto the field, Future Sight opens a racing clock over the foe, Make It Rain pours gold,
  Power Whip lashes a vine of moss and leaves, and so on for the others. Their Dark and Poison moves no longer leave
  black squares (squid ink), Flamethrower and Heat Wave no longer leave lava smoke.
- Second batch of signature motifs (`move/Signatures2`, 2026-11-26): moves 51 to 100 by the same ranking. The
  elemental punches wear their element (Ice Punch seals the foe in ice that bursts, Thunder Punch throws bolts all
  round), Surf rolls a great wave across the field, Sacred Sword plunges a giant blade of light, Trick Room unfolds a
  wireframe room over the field, Draining Kiss sends a heart and pulls small hearts back, Iron Defense locks iron
  plates round the user, Leech Seed grows vines up the foe, and so on. Heavy Slam and Solar Beam keep their drawing.
- Third batch of signature motifs (`move/Signatures3`, 2026-11-26): moves 101 to 150 by the same ranking. Rock Slide
  and Head Smash throw real rock blocks, Thunder gathers a storm cloud and drops a huge bolt, Hydro Pump blasts twin
  jets of water, Waterfall climbs a column of water, Reflect and Light Screen raise glass panes turned to the viewer,
  Malignant Chain coils glowing links round the foe, Foul Play raises a shadow hand behind it, Moonlight hangs a
  crescent over the user, Healing Wish rises as a star and rains pink ones, Sticky Web spins a web round the foe's
  feet, and so on. Fire Blast keeps its drawing with flames instead of lava smoke.
  A particle a move borrows from another (Pyro Ball's burst is Flamethrower's) now counts as its hit cue, so Pyro
  Ball's fire bursts on Cinderace's kick.
- Physical moves strike up close, special moves travel; timing follows Cobblemon's own cues. A hit cue arriving after a
  long Cobblemon timeline starts the hit then (it used to start at the latest expected moment and play half over).
- Pokémon whose model has no attack animation lunge (physical), recoil and thrust (special) or hop (status), with a
  40 % chance of a cry.
- Resource packs can add or replace a move (`assets/<namespace>/moves/<move>.json`).

## Poké Balls (`classic/BallSignals`, `move/BallOpening`, `move/BallRecall`)

- Trainers throw and recall in time with Cobblemon's beam.
- Send-out: flash, rays, light column, ground waves, rising particles, tinted after the ball.
- Recall: halo, closing ring, particles drawn back to the trainer.
- Knock-out: white burst, heavy waves, ashes, close-up.
- "Ball effects" switch per battle kind (the trainer animations and shots stay). No capture effects (by design).

## Lasting effects

- **Field** (`move/FieldEffects`): grassy (real grass and flowers), electric, psychic (runes) and misty terrains; Trick
  Room, Magic Room, Wonder Room, Gravity; sun, rain, sandstorm, snow, hail, and the primal weathers (drawn as sun and
  rain); per side: Stealth Rock, Spikes and Toxic Spikes by layer, Sticky Web, Reflect, Light Screen, Aurora Veil,
  Tailwind, Safeguard, Mist. Court Change swaps the sides.
- **On one Pokémon** (`move/PokemonEffects`): Substitute, Leech Seed, confusion, Taunt, Torment, Encore, Yawn, Perish
  Song (one pearl per turn left), Stockpile (1-3), Curse, Ingrain, Aqua Ring, Focus Energy, Magnet Rise, Charge, Salt
  Cure, Protosynthesis, Quark Drive, Flash Fire, Attract, Nightmare, Disable, Heal Block, Embargo, Laser Focus, Smack
  Down, Tar Shot, Octolock, No Retreat, Telekinesis, Uproar, Syrup Bomb, Future Sight, Doom Desire, Imprison. They end
  with their message or when the Pokémon leaves the field.
- **End-of-turn damage**: Cobblemon's own effects for Leech Seed, Fire Spin and Infestation; Magma Storm plays Fire
  Spin's.

## Set pieces (`battle/BattleShowtime`, `battle/SetPieceScene`, `battle/ShowtimeOverlay`)

- Mega Evolution, Primal Reversion, Z-Power and Terastallization each have a set piece on both clients; the battle
  screen steps aside meanwhile.
- A player who put the battle screen away (Cobblemon's R, to move around) keeps their camera (2026-12-13): the change
  plays in the world only, as for a battle seen from afar; putting the screen away mid-way ends the set piece at once.
- Since 2026-11-25 they are staged in the world, like the games' cut scenes, instead of a 2D layer: each starts on the
  trainer (the stage's trainer nearest to the Pokémon), follows the power to the Pokémon, then stays on it. The 2D
  layer keeps only the letterbox and the flashes between moments.
  - Mega (7.2 s): Key Stone on the wrist, rainbow link, black silhouettes of trainer and Pokémon on a pink burst,
    faceted shell wrapped in ribbons that cracks with gold and shatters into its facets (model switch), light rays
    and the emblem (Ω / α for Primal) over the new form.
  - Z-Move (6.2 s): Z-Crystal and golden spirals, stream of power, golden blaze under a giant Z with a dolly zoom,
    pillar of light and shockwaves.
  - Tera (7.4 s): Tera Orb charged above the trainer's head under a night sky, thrown, crystal star, hexagonal
    prisms growing round the Pokémon, shatter into a shard spray, the Pokémon crystalline under its Tera jewel.
- The trainer (a player, with Player Animation Library) gestures meanwhile: `special_mega` touches the Key Stone and
  thrusts the arm forward, `special_z` crosses the arms then thrusts one forward, `special_tera` raises both arms to
  the sky round the orb, then throws it.
- The Mega shell fills in until it hides the Pokémon, which curls up inside it meanwhile (drawn smaller, so nothing
  sticks out); the shatter is the reveal, the new form bursting back to its size. The
  Z-Move shows its emblem, a Z-Crystal with a bold Z, over the Pokémon until the release.
- During the most stylised moments the world's blocks, the stadium and every other entity are hidden behind the set's
  backdrop (`hidesWorld`, `hides`).
- A terastallized Pokémon keeps a crystal tint of its Tera type (`LivingEntityRendererTintMixin`) and glows in its
  colour until the end of the battle.

## Ambiances (`ambiance/`)

- Eighteen ambiances: disco, cosmos, storm, spectral, nature (meadow), night (starry), arcade, fairy, silver screen
  (old film), corrupted, inferno, abyss, sakura (festival), blizzard, mirage, synthwave, ultra space, champion
  (Champion's Stage).
- Layers: time and day speed, sky, fog, clouds, stars, a backdrop hiding the world (cosmos), rainbow, spotlights,
  floor lights, floating blocks (they shrink away near the camera), lightning, auroras, shooting stars, rifts, strobe,
  ambient sound and occasional sounds, screen filters (black and white, pixels, glitch, ripple, old TV, old film);
  since the 2026-11-10 quality pass also a mirror ball and dance floor, a neon grid, 8-bit sprites, butterflies,
  nebulae, a galaxy band, detailed planets, ground mist, veins (the veins and the neon grid follow the block
  grid since 2026-11-20: strips through the blocks' middles, laid on each top, down each step; the mist, the
  floor glows, dance floor, caustics and court lines too, cut along the blocks' edges and flat on each top, and every
  layer follows the stadium's ground past the field, not the hidden world's), sky cracks, glitch cubes, will-o'-wisps and fireflies,
  ghosts, a moon, darkness flickers, soap bubbles, glowing mushrooms, a double rainbow, film scratches and dust,
  embers, a volcano, lava cracks, sea-floor caustics, light shafts, kelp, rising paper lanterns, real fireworks,
  ice glints, a fog wall, a horizon mirage, circling birds, a striped 80s sun, palm silhouettes, wormholes, floating
  islands, the field's own floating island (its top laid on the hidden ground), a court marked between the trainers,
  stands with a cheering crowd and camera flashes, light towers, followspots on the Pokémon, flame fountains,
  confetti, a fanfare. Far things on the sky
  (moon, volcano, sun, mirage) are drawn without fog, so a close fog never swallows them.
- Particle budget: at most 10 ambiance particles per tick, all kinds together; beyond it every kind is scaled down.
- Reactions to battle moments: send-out, attack, critical hit, knock-out, victory.
- Placed on the floor of the battle (2026-11-10): its height is the lowest of the trainers and the active Pokémon,
  and floor lights are laid point by point on the block surface below them, following hollows, steps and slopes.
- Seen from afar: a player near a battle's field sees its decorations; the world-wide parts (time, sky, weather,
  filter, sound) apply once inside the field's circle. Its stadium is not built there (2026-11-22): the real whole
  blocks round the field are dressed in the stadium's blocks, lit by the world's own light, with Minecraft's plants on
  top; no block is added, so the people around still walk where they did. Another mod can impose an ambiance on a
  battle seen from afar (`ShowtimeHooks.addDistantAmbianceOverride`).
- Resource packs can add ambiances. Another mod can force one for a battle (`ShowtimeHooks.setAmbianceOverride`).
- Stadiums and ambiances split (2026-11-19, [stadiums.md](stadiums.md)): a **stadium** is the place (the void, Ultra
  Island, the arena, a cave vault, a volcanic den), an **ambiance** what is added on top; any of one goes with any of
  the other, and "None" keeps a player's own arena. Presets pair them under one name (Cosmos, Ultra Space,
  Champion's Stage unchanged; Grotto, Crystal Grotto, Dark Crystal Grotto, Dragon's Lair). Ambiances bring props that
  find their own surfaces (stalactites under a ceiling, crystals on walls or floors, else floating round the field),
  from the stadium's vault or a scan of the real blocks. The menu's Scene page has three tabs: Ambiances (only those
  without a place), Stadiums (previewed alone when no ambiance is chosen), Presets.
- The sea (2026-11-19, League Reborn's waters): two stadiums, **Sea** (the field on a sand islet, rocks on its shore,
  water rolling to the horizon, foam breaking on the beach, the sun glittering) and **Seabed** (the field on the sand
  at the bottom, dunes, caustics, the surface rippling bright overhead, rocks, schools of fish). The ambiance sets the
  water: blue and clear (Water Surface), dark and oily with rainbow slicks (Murkwater), frozen still with cracks and
  floes (Icy). Presets: Open Sea, Polluted Sea, Frozen Sea, Deep Sea. Every surface coloured per vertex.
- League Reborn's other places (2026-11-19): land stadiums Meadow, Forest, Badlands, Swamp, Desert, Canyon,
  Scrapyard, Summit (cliffs over a sea of clouds), Temple (columns above the clouds), Ashen Shore; hall stadiums
  Factory Hall (conveyor, crates, gears, presses), Chessboard (giant pieces), Big Top (striped tent and its crowd),
  Mirror Hall. Ambiances change them: grass and flowers grow, a wildfire burns the forest, snow covers the summit, a
  power cut stops the plant. Twenty more field ambiances (Electric and Psychic Terrain, Chess, Big Top, Swamp,
  Rainbow, Desert, Rocky, Wasteland, Ashen Beach, Holy, Mirror, Fairy Tale, Starlight, Inverse, Flower Garden I to V)
  and 24 presets pairing them. Every League Reborn field now has its ambiance and, when asked, its stadium.
  Then: the Chessboard level with big squares, the Mirror Hall's mirrors reflecting the room and the battle (not
  under a shader pack), the stands level all round (Big Top, Arena), Ultra Space's islands shaded per vertex like
  the Reborn stadiums, the Inverse filter softer and looping without a jerk.
- Land stadiums built of Minecraft's blocks (2026-11-19, `ambiance/blocks/`): the nine lands (Meadow, Forest,
  Desert, Badlands, Canyon, Swamp, Summit, Temple, Scrapyard) laid block by block out of the game's own blocks:
  textured grass, sand, terracotta bands, mud; trees of logs and leaves in Minecraft's shapes (oak, birch, spruce,
  dark oak...); real grass, ferns, flowers, dead bushes, cacti, sugar cane, lily pads; water pools, lava cracks,
  snow layers, quartz columns and paving, scrap of barrels, anvils and copper; the ranges as real mountains. Built
  once in the background with Minecraft's block renderer (ambient occlusion, biome colours, block light from lava
  and fire), coarser far off (2 then 4 blocks a cell), replayed each frame for the pieces in view only, in the render
  types of falling blocks: shader packs light and shade them like the world.
- Sea and cave stadiums built of blocks (2026-11-19): Sea and Ashen Shore (a sand or gravel islet, Minecraft's water
  coloured by the ambiance out to the horizon, rocks on the shore, ice, snow and floes when frozen), Seabed (sand and
  gravel, seagrass, kelp, sea pickles, coral, the water overhead), Cave and Volcanic Den (the vault's inner skin of
  rock in strata, pillars, pointed dripstone, a lava lake over magma; lit by hidden light blocks and the lava, so dark
  where no light reaches; a camera outside the vault sees through it). The Volcanic Den's hoard (gold blocks, a bone
  fossil in the lava) and the cave ambiances' stalactites and stalagmites (pointed dripstone) are blocks too.
- Halls built of blocks (2026-11-19): Factory Hall (concrete walls, iron pilasters and beams, lanterns on chains),
  Big Top (a tent of red and white wool, a stepped cone, a sandstone ring), Chessboard (quartz and blackstone tiles,
  obsidian walls, froglights), Mirror Hall (a deepslate checkerboard, glass mirrors with the room and everyone in it
  reflected behind them, also under shader packs: the reflection is real blocks; a wainscot and cornice, chandeliers,
  pedestals with azaleas and amethyst, a red carpet round the room). A camera outside
  the room sees in; a power cut puts the lamps and the room's light out.
- Four more hall stadiums (2026-11-20), for the League Reborn fields that had none: Power Station (copper, redstone
  lamps, lightning rods; electric terrain), Psychic Sanctum (purpur, amethyst checkerboard, froglight chandeliers;
  psychic terrain), Glitch Room (the missing texture's black and magenta squares, mismatched walls; glitch), Negative
  Hall (black floor, white walls, wither roses; inverse). Presets: `charged_station`, `mind_sanctum`, `glitched_room`,
  `negative_hall`.
- Grounds in blocks (2026-11-19): every stadium's ground is laid block by block (the smooth grounds and the menu
  setting choosing them were removed on 2026-11-20). The field stays put: it follows the trainers only once they are 4 blocks off, and its
  size changes by steps of 4, so the place is no longer rebuilt at every step.
- Scene by biome (2026-11-19, 1.5, box on the menu's scene page, API `ShowtimeHooks.setBiomeScenes`): a battle's
  stadium and ambiance follow the place the player stands in, modded biomes included (tags, name, climate), plus
  the Nether, the End, underground, under water, peaks, thunderstorms and the night (`ambiance/BiomeScenes`).
- Ambiances laid on a place (2026-11-19, API `ShowtimeHooks.setAreaAmbiance`): outside battles, a box of the world
  another mod names (Phantasmon Events: a hub) plays an ambiance for whoever stands in it, fixed to the box, not to the
  player: 24-block tiles, every floor of each with its own effects, none over voids or liquids; a battle takes over and the place's comes back after.
- Transitions between two ambiances (2026-11-20, `ambiance/Transitions`, format in data-formats.md): when the
  ambiance another mod imposes changes during a battle (a League Reborn field turning into another), a scene of two or
  three seconds plays instead of a cut behind a flash: the second camera pulls back and circles the field, the ground
  shakes, the old place's props leave (crystals shatter, veins die out) while the new one rises. Departures to no
  ambiance and arrivals from none too (2026-11-21). The content lives in the driving mod (Phantasmon Events: one file
  per Reborn field change). Validated in game.
- The Temple's marble pavement (2026-11-19): 2-block tiles on the world's grid, each its own shade, joints between
  them, grey veins running across; in blocks whatever the ground setting (land option `tiles`).

## Trainers (`emote/`, needs Player Animation Library)

- Moments: guard (idle loop), throw, recall, attack order, victory, defeat.
- Animation profile: 3 guards, 3 throws, 2 recalls, 3 attack orders, 3 victories, 2 defeats; packs can add more.
- Trainers face their opponent during the battle, whatever their player looks at.
- Without the library, everything else works.

## Music (`audio/`)

- Tracks from resource packs per moment: battle (from the intro on), victory, defeat (jingles capped at 10 s). A mod
  with a battle lobby can turn on a lobby track (see api.md). The older
  `assets/phantasmon/sounds/music/` layout is still read.
- A pack track replaces the music the server plays through Cobblemon; without one, Cobblemon's stays.
- In battle: current track (click → list, wheel to scroll, click to play), volume − / bar / +, next track.
  Drawn in screen pixels (2026-11-30): half-transparent keys with one-pixel edges and nothing behind them, labels centred in the uniform
  font at two screen pixels per font pixel (smaller before being cut), a button's state in its label's colour; the
  colours are Showtime's or those another mod gives (`ShowtimeHooks.setPanelStyle`).
- Music page of the menu: filter by generation (All, Gen I to IX, Other for spin-offs and fan games), from the
  `<game>_` prefix of the file names, and a Favourites filter. Untick tracks there, star favourites, enable or
  disable every track shown at once, and "Only play my favourites" (a folder without a ticked favourite plays all its
  ticked tracks). Volume on top of Minecraft's Music slider.
- The tracks are grouped by game (2026-12-13), under every filter: a raised separator per game with its full name
  (`music.game.<code>` in the lang files), how many of its tracks are on (`7/9`), a switch for all of them, and a fold
  arrow. Groups are sorted by their name in the player's language, unknown games last ("Other"); folded games are
  remembered (`MusicGroups`, `MusicSettings.collapsed`). Phantasmon's music page does the same.

## Menu and settings (`gui/`, `config/`)

- One key, unbound by default since 2026-12-06 (bind it in Options → Controls), and Mod Menu; no commands.
- Sections: trainer animation profile, ambiance, music, settings; live preview in the real world (not during a
  battle).
- Lists scroll with the mouse wheel and a draggable scrollbar (click on its track to jump).
- Settings per battle kind: cinematic camera at start, intro, music, ball effects.
- Calm effects (global, off by default): no strobe, no darkness flickers, flashes much softer (ambiance moments and
  the intro's closing flash), no screen filter on battle moments, an ambiance's moving filter dropped
  (`calm_filter`), half the ambiance particles. For photosensitive players and anyone who wants a quieter show. Saved atomically in
  `config/cobblemon_battle_showtime.json` and `config/cobblemon_battle_showtime-music.json`.
- English and French translations.

## Update check (`UpdateChecker`)

- At launch, off the main thread, GitHub is asked for the latest release of the repository (its tag, `v1.7.95`). A newer
  one gets one chat message per session, on joining a world, with a link to the CurseForge page. Silent without network.
  Switch in the menu settings. Until 2026-12-10 it asked Modrinth, where the project does not exist: it never told
  anyone, and versions up to 1.7.95 never will.

## Compatibility

- Shaders (Iris): ambiances and effects render correctly; elbows and knees stay straight under shaders (see
  known-bugs.md).
- DeltaClient (Cobblemon Academy modpack): staging survives its cancelled handlers.
- Cobblemon Battle Extras: the panel moves aside and draws under its overlays.
- LeagueWay (2026-11-19): Showtime's intro plays and LeagueWay's is skipped, unless the player picks "LeagueWay's
  intro" in the Intros page (`leagueWayIntro`); see compatibility.md.
