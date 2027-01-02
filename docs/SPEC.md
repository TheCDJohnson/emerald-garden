# Sonic and Chao dual-screen app: build spec

Dec 25, 2026 · @CD

## What we are building

An Android app for dual-screen handhelds that plays the user’s own 2D Sonic games and turns enemy kills into items for the Chao Garden in Sonic Adventure 2: Battle (SA2B).

1. The player runs a 2D Sonic level on the top screen.
2. Every defeated enemy drops an animal or a crystal, which fill slots on the bottom screen: up to 10 in total.
3. After the level, the app moves the player into the SA2B Chao Garden as Sonic, holding what they collected.
4. The player gives the items to their chao and leaves, back to the main menu, where the next level is one tap away.

“Crystals” are SA2B’s Chaos Drives. This spec uses “crystal” in the interface and `drive` in code.

**In scope for version 1:** three games, Sonic 1, 2 and 3 on Genesis, with SA2B on GameCube as the garden. More Sonic games follow once version 1 is out and people are testing it. Sonic & Knuckles, alone and with Sonic 2 or 3 on it, came with version 0.60 of the app, Sonic CD with 0.62, and Sonic Advance 1, 2 and 3 on Game Boy Advance with 0.65. The Tiny Chao Garden on Sonic Advance came with 0.66.

**Out of scope for version 1:** every other Sonic game (including the ones above that follow later, Spinball, Mean Bean Machine, 3D Blast, Sonic Battle and Pinball Party), Sega CD except Sonic CD, 32X, Game Gear, playing SA2B’s own stages, online features and phones without a gamepad.

## First milestone: prove one loop

Build one complete trip through the loop before adding any second game. Use Sonic the Hedgehog 2 (Genesis), Emerald Hill Zone Act 1.

The milestone passes when a tester can do this on an AYN Thor without a debugger or manual file edits:

- [ ] Pick a Sonic 2 ROM and a US SA2B disc image in the app.
- [ ] Play Emerald Hill Act 1 on the top screen and see kills fill slots on the bottom screen.
- [ ] Die after a checkpoint and lose only the items collected since it.
- [ ] Finish the act and arrive in the garden as Sonic, with the collected items available.
- [ ] Give one animal and one crystal to a chao and see its stats change.
- [ ] Leave the garden and continue into a new random act.
- [ ] Force-close and reopen the app, then find the chao’s new stats still there.

Target time from the end of the act’s score tally to a controllable garden: 10 seconds or less. Record the measured time even if it misses.

## Devices and user files

The app is tested on five devices, three with two screens and two with one. The AYN Thor comes first.

| Device | Priority | Notes |
| --- | --- | --- |
| AYN Thor | Primary | All milestones are tested here first |
| Retroid Pocket Duo | Works, tested 2026-12-28 | 5.5″ 1920×1080 top, 4.5″ 1280×960 bottom, Android 16 ([specs](https://androidpctv.com/retroid-pocket-duo/)) |
| Anbernic RG DDS | Works, tested 2026-12-28 | Snapdragon G2 Gen 2, 8 or 12 GB memory ([comparison](https://techtactician.com/best-dual-screen-android-handhelds/)) |
| Retroid Pocket Nova | Works, tested 2026-12-28 | One screen, 4:3 |
| AYN Odin 3 Portal | Works, tested 2026-12-28 | One screen, 16:9 |
| Retroid Pocket Duo Lite | Not supported | One [preview](https://heldgames.com/guides/retroid-pocket-duo-preview) rules out GameCube emulation on it |

Read screen sizes and display IDs at runtime. Never hardcode them per device, and let the user swap which screen shows the game.

**The user supplies every game file:**

- Sonic ROMs for Genesis and GBA, identified by SHA-1 so each revision maps to the right profile.
- A US SA2B disc image, game ID `GSNE8P`. Other regions are rejected in version 1 with a clear message, because the decompilation we rely on covers the US release.
- Optionally, an existing SA2B Chao Garden save (`.gci`). The app imports a copy and never writes to the original.

The app and its repository contain no ROMs, disc data, ripped art, save states or download links.

## Architecture

Start from a fork of [PokeDaisy](https://gitlab.com/pokedaisy/pokedaisy), which already runs mGBA inside a dual-screen Android app. Confirm which repository is the official upstream before forking. If its Pokemon code proves too tangled to remove, start fresh and reuse only its display handling.

| Module | Responsibility |
| --- | --- |
| `app` | Home screen, library, setup, settings, screen assignment (Kotlin, Jetpack Compose) |
| `core-api` | One interface for 2D cores: load, run frame, read memory, hook an address, save and load state |
| `core-gba` | mGBA behind `core-api` |
| `core-genesis` | The chosen Genesis core behind `core-api` |
| `profiles` | One data file per ROM revision, plus the engine that turns memory into game events |
| `haul` | Drops, slots, checkpoint banking and the saved journal. Pure Kotlin, no Android dependencies |
| `companion` | Bottom-screen interface |
| `garden-api` | One interface for the garden: prepare, start as Sonic, deliver items, detect save, stop |
| `garden-dolphin` | First garden implementation, using Dolphin |

### Windows version

The user asked for a Windows version, and later a separate Linux one. A computer always gets the layout for one screen, in one window: the item slots and menus lie over the game. There is no Screens setting and there are no touch controls; the keyboard, a controller and the mouse work. It is the same Kotlin code as on Android, on a small layer in `desktop/`, with the same cores and the same Dolphin changes plus `garden/patches/windows.patch`. The player's files are in `%LOCALAPPDATA%\Emerald Garden`. A release can hold the APK and the Windows ZIP, and each app looks only for its own. Files are chosen in a picker of the app's own, which works with a controller and shows only what fits; the dialog of Windows is one button away. On a computer the update button opens the download page.

### Linux version and Steam Deck

Asked for by the user in January 2027, to support the Steam Deck. The same as the Windows version, built by `tools/build-linux.sh` for x86-64 into a `.tar.gz`, with `garden/patches/linux.patch` on top: Java and Dolphin both catch memory faults in this process, so Dolphin passes on those that are not its own. The player's files are in `~/.local/share/emerald-garden`. In Steam's Gaming Mode the app always fills the screen and does not offer the system's file dialog. The picker lists SD cards, EmuDeck's games and Dolphin's saves. It needs glibc 2.38 (SteamOS 3.7, Ubuntu 24.04). UNVERIFIED on a real Steam Deck.

In Gaming Mode the window has the size of the screen of the Deck, 1280 x 800, as the only size it allows (`Desktop.fill`). Until 0.92 it only asked for full screen, and on a real Deck the sides of the menus were cut off. The games themselves are 16:9 or 4:3, so on this 16:10 screen there is a thin bar above and below.

### Game Boy Advance core

Use mGBA (MPL 2.0, which fits a GPLv3 app). `gba/advance.c` puts it behind the same interface as BlastEm and gathers what the app reads in one small block of memory. See [the notes](phase3/sonicadvance.md). It also runs the Tiny Chao Garden, alone and linked to SA2B: [notes](phase3/tinychaogarden.md).

### Genesis core

Use BlastEm. It must hold 60 fps on ARM64 with memory reads every frame.

| Candidate | License | Check first |
| --- | --- | --- |
| BlastEm | [GPLv3](https://www.retrodev.com/blastem/trac/wiki/Commercial%20Use?format=txt) | Whether it runs well on ARM64; not confirmed in research |
| ClownMDEmu | [AGPLv3](https://github.com/clownacy/clownmdemu-libretro) | Compatibility with the target Sonic games; written in portable C |
| Genesis Plus GX | [Non-commercial](https://docs.libretro.com/development/licenses/) | Do not use: conflicts with a GPL app and with paid distribution |

### Garden runtime

Use Dolphin first because it runs the user’s disc unmodified. Run it in its own Android process, so a garden crash cannot take down the 2D game. The two emulators never run at the same time.

Keep `garden-api` free of Dolphin types. A native port may replace it later:

- [A matching decompilation](https://github.com/urbanizedsquid/sonic-adventure-2-battle) of the US GameCube release reports every module byte-exact, under CC0. Use it as the map for memory addresses and garden logic.
- [Sonic Adventure 2 Battle: Recompiled](https://github.com/sonsegajp/Sonic-Adventure-2-Battle-Recompiled) runs natively on PC from the GameCube disc.
- [OpenSA2](https://github.com/kittycache9/OpenSA2) runs on Android, but needs the 2012 PC version instead of the GameCube disc.

## Game profiles

Each supported ROM revision gets one data file. Adding a game should mean adding a profile, not changing app code.

Sonic 2 has profiles for revisions 00, 01 and 02. The revision 01 in Sonic Classic Collection has 23 branches changed into codes for Sega's own emulator. The app turns them back in its private copy, from the list in the profile.

The profile engine emits these events: `ActStarted`, `EnemyDefeated`, `CheckpointReached`, `PlayerDied`, `GameOver`, `ActCleared` and `ReadyForGarden`. It also reports live progress, rings and time.

```json
{
  "id": "sonic2-genesis-rev01",
  "system": "genesis",
  "sha1": "TODO: from the user's verified ROM",
  "memory": {
    "playerX": "TODO", "playerY": "TODO", "zone": "TODO", "act": "TODO",
    "rings": "TODO", "timer": "TODO", "lastCheckpoint": "TODO"
  },
  "enemyDefeated": { "type": "hook", "address": "TODO", "spawnId": "TODO" },
  "acts": [
    {
      "name": "Emerald Hill Act 1", "start": "TODO",
      "enemyCount": "TODO",
      "progress": { "type": "horizontal", "startX": "TODO", "endX": "TODO" },
      "checkpoints": ["TODO"]
    }
  ]
}
```

Fill every `TODO` from a disassembly and confirm it in the running game. Do not guess addresses.

Each act’s `start` value tells the app how to begin that act directly, which the home screen’s level picker and random choice depend on.

### Detecting a defeated enemy

- Prefer a hook on the game routine that turns an enemy into an explosion.
- If a core cannot hook addresses, compare the object table between frames.
- Do not use score changes; bonuses and item boxes would trigger false drops.
- Record each enemy’s spawn ID, so one enemy cannot pay out twice in the same act.

### Tracking progress

- **Horizontal acts:** player position between the start and the signpost.
- **Vertical, looping or multi-path acts:** hand-placed waypoints; progress is the furthest one reached.

The bar never moves backward within an attempt.

### When the game itself crashes

An act counts as cleared only when the game moves on to the act that really comes next. If its memory changes in any other way, or a level stands still for 3 seconds without a pause, the app says that the game stopped working and offers a new try with the items from the last checkpoint.

### Game order

1. Sonic 2 (Genesis), as the prototype.
2. The original Sonic 3, then Sonic 1 (Genesis). Version 1 ends here.
3. After version 1: Sonic 3 & Knuckles, Sonic & Knuckles and Knuckles in Sonic 2 are in since 0.60, Sonic CD (USA, Sega CD) since 0.62, and Sonic Advance 1, 2 and 3 (USA, GBA) since 0.65. Each version of a game is a profile of its own.

References: [Sonic 1](https://github.com/sonicretro/s1disasm), [Sonic 2](https://github.com/sonicretro/s2disasm) and [Sonic 3 & Knuckles](https://github.com/sonicretro/skdisasm) disassemblies.

### Stages of Sonic Adventure 2

Everything here is **unverified on a real disc** until the user has played it. The numbers come from the decompilation.

- The SA2B disc the player adds for the garden also brings a game of its own, "Sonic Adventure 2": the stages of Sonic and Shadow and their bosses, 19 in all, with Green Hill. The stages of the other four characters, the karts, Cannon's Core and Finalhazard are out. The player needs no second file.
- Sonic plays his stages and Shadow plays his. They are part of Random level, Level select and Play in order, by the same rules: a boss never comes up at random, and opens in the level select once the stage before it is cleared. Every boss counts as a boss act, so the special item machine gives an egg 25% of the time after it. Each enemy drops one item. SA2B's own bosses drop nothing by themselves.
- Dolphin plays them, in a process of its own (`:stage`), with its own settings folder and an empty memory card made anew each time. Nothing that happens in a stage can reach the player's Chao Garden save. Rings and items go to the garden by the app's journal, as from any other game.
- The way in is the garden's: up to the game's main menu, and from there to a stage with no story running, so there is no film before or after. The game writes no save there. Sonic and Shadow have all their upgrades, because some stages cannot be finished without them.
- The app keeps a state of the main menu after the first start, which makes the next ones much shorter.
- **Every way out of a stage is watched.** The goal or a beaten boss clears the act and ends it before the game's results lead on. A death counts as one, and the game puts the player back at the checkpoint. A restart is a death without one. The last life, the game's own quit, the Chao Key, a menu and any other place the game wants to go to end the level as a game over, with "Try again". The Chao Key is taken away at once. Start opens the app's panel and not the game's pause menu, so its "Quit" is out of reach.
- Defeated enemies are counted by 13 instructions the app puts in front of the game's own function for it, in memory the game does not use. They note where the enemy was placed, which makes its number. The function begins with `mflr r0`, as the game's old compiler (GC/1.2.5n) writes it. If it begins in a way the app does not know, the app changes nothing, and the stage runs without drops. A start that takes more than five minutes of the game's time ends with a page that says so.
- Options has the same Graphics page as the garden: presets, resolution, anti-aliasing, shadows and depth of field. The stages and the garden share one set, so a change in one counts in the other. If a stage stops within five seconds of a change, the next start uses Low.

## Drops, slots and banking

The player can hold 10 items per act, animals and crystals together in any mix. That is as many as Sonic can carry in SA2B. In most acts the slots fill up, and the player chooses what to keep by locking it.

### Drop rate

Every defeated enemy drops exactly one item. The same enemy never drops twice, unless a death took its item away.

- Each item has an equal chance of being an animal or a crystal.
- Crystal color is random across the four types.
- Animal species is random across the 15 ordinary SA2B animals, each with the same chance. In 5% of animal drops it is instead one of the six rare ones: half fish, skeleton dog, bat, dragon, unicorn or phoenix, again each with the same chance. Rare animals sparkle on the bottom screen.
- **The player can pick a trait to raise: swim, fly, run or power.** From the next level on, 75% of the drops then come from the animals and the crystal that raise it, and the others from everything as above. Half of the drops are still animals. “Any” is the default and keeps the equal chances. The choice is in the General settings and in the chao settings of the garden.
- Keep all numbers in one config file, and use a seeded random generator so tests are repeatable.

### Crystal colors

| Color | Chao stat |
| --- | --- |
| Green | Run |
| Yellow | Swim |
| Purple | Fly |
| Red | Power |

### Full slots

When all 10 slots are full, a new drop replaces the item in the last slot that is not locked. That slot is marked in orange. Tapping an item locks it, and tapping it again unlocks it. If all 10 are locked, new drops are lost. The game never pauses for this.

### Checkpoint banking

Banking is a snapshot of the slots, their locks and the list of defeated enemies.

| Event | Result |
| --- | --- |
| Act starts | Take an empty snapshot |
| Checkpoint reached | Replace the snapshot with the current state |
| Player dies | Restore the last snapshot, including any items replaced since. Items that are still there keep their locks |
| Game over or quit | Restore the last snapshot and keep it for the next attempt at that act |
| Act cleared | Bank everything, with the rings Sonic still holds, and hand it to the garden |

Store the slots, snapshot and random seed inside each save state, so loading one cannot duplicate items. Disable rewind in version 1.

### Special items

The page after a cleared act has a “Special items” section: a slot machine in a square that spins and stops on one prize. The prize is chosen and saved together with the haul, so closing the app cannot lose it or roll again.

| Prize | Chance | What happens to it |
| --- | --- | --- |
| Fruit | 75% | Goes to the garden on the next visit |
| Seed | 10% | Goes to the garden on the next visit |
| Hat | 10% | Goes to the garden on the next visit |
| Chao egg | 5% | Goes to the garden on the next visit |

- Fruit, seeds and hats are the ones SA2B’s black market sells. Common ones come up 60% of the time, uncommon 28%, rare 10% and legendary 2%, going by [their price](https://chao-island.com/info-center/kindergarten/black-market.html).
- After an act that ends with a boss, eggs are 5 times as likely: 25%. The other prizes share the rest as before. The profiles mark these acts.
- Eggs have rarities of their own: common 70%, uncommon 22%, rare 7% (shiny) and legendary 1% (the rarest shiny ones, and gold, silver and jewel eggs).
- Every cleared act gives one emblem, and the machine gives none. The tally stops at 250 and belongs to the app. SA2B works out its own emblem count from finished missions, so the app does not change it.
- SA2B gets special items through its own list of things bought at the black market, which holds 5. An item with no room, such as an egg when there is no place for another chao, waits for a later visit.

### Cheats

The bottom screen has a Cheats menu during a level. Its first cheat is **Invincible Sonic**, and every supported game gets it. Nothing hurts Sonic, air and time never run out, and a fall into a pit puts him back where he last stood. Items still drop. The app remembers the setting.

The General settings have a Cheats part too. **Unlock all levels** opens every act of every added game in the level select. Acts still count as cleared only once the player clears them.

## Companion screen

The bottom screen has two jobs during a level: show how far the player has come, and show what they are carrying.

*Diagram: Level progress sits above ten slots shared by animals and crystals (Bottom screen during a level · layout sketch, not final art)*

Emerald Hill, Act 1 · Time 0:48 · Rings 32 · Start · Checkpoint · Sonic · Signpost\
Items · 6 of 10\
Solid outline: banked at a checkpoint. Dashed color: lost if Sonic dies. Dashed gray: empty.\
Circle: animal. Diamond: crystal.

- **Progress strip:** zone, act, time and rings, with a track from start to signpost. Checkpoints light up as they are reached.
- **Item slots:** 10 slots shared by animals and crystals, always visible without scrolling.
- **New item:** drops in from the top edge and lands in its slot in under half a second.
- **Rings and emblems:** always in the top right corner, here and on the other screens of the app. The ring count is SA2B’s total plus the rings on their way there, less what was spent in the Tiny Chao Garden since. The emblem count stands next to a sprout on an emerald, drawn for the app, and both signs are the same size.
- **Death:** unbanked items scatter and disappear.
- **Crystal types:** each color also has its own symbol, so color is never the only cue.
- **Touch:** the slots respond at any time during play. A tap locks or unlocks an item.

The layout must adapt to 4:3 and wider bottom screens. Touch targets are at least 48 dp; if 10 slots will not fit in one row at that size, use two rows of five.

During the garden visit, the bottom screen shows one chao at a time with its five main stats, a bar with its way from child to adult to its last cocoon, and a second page with its needs, its side and the form it would take. Below that are the items no chao has used yet and a “Save and quit” button. What the visit brought stands in the visit details. Leaving the garden always goes back to the main menu. While the garden loads, the bottom screen takes no touches. OpenGL draws the garden. Vulkan is left out, because the AYN Thor’s Vulkan driver stopped on first visits. When the memory card has no SA2B save, the app has the game make a new one behind the loading screen.

Use original artwork for items and icons, or read it from the user’s own disc at runtime. The app does the latter for the animals and chaos drives: once a disc is chosen, it reads the game’s own icons (`AL_PANEL.PRS`) and the table that assigns them, and keeps them on the device. It does this by itself, once for each disc, and says so. If it fails, the app shows its own drawings, gives the reason under Settings, Games and in reports, and tries again with its next version. Not yet confirmed with a real disc. The character select does the same with the characters’ life icons (`ZANKI_….GVR`), and shows a letter without them.

### Wide picture

Every game fills a 16:9 screen with more of its world, not with a stretched picture. This holds for every game added later too. One setting for all games: Automatic, 16:9 or 4:3. It starts at Automatic, which looks at the screen the game is on when it starts: 16:9 on one longer than 1.54 to 1, 4:3 on any other.

- **Sonic 1, 2 and 3:** 400 x 224 pixels instead of 320 x 224. The original picture stays as it is in the middle. The app draws the real level, its background and its sprites at both sides, and never shows anything left of the start of a level.
- Small changes in a private copy of the game make it put enemies and rings at the sides too. The user’s file never changes. If the app does not find the right places in a game file, that game stays at 4:3.
- **Chao Garden:** a widescreen code from Dolphin’s own list widens the camera.

### Frame rate

One setting for all games, next to the aspect ratio: Original, 60 or 120. It starts at 120. A game always runs at its normal speed.

- The Genesis games make 60 pictures a second by themselves, so Original and 60 are the same there.
- **120:** the app draws one more picture between every two, with everything halfway between its two places. Nothing is blended. When the app cannot tell what lies between, it shows the last picture twice.
- The Chao Garden stays at 60.
- **No slowdown** (on from the start): the Genesis gets a processor 1.75 times as fast, so a busy level does not slow down as on the real console. The game speed stays the same.

### Sharp or smooth picture

For the Sonic games, with or without the 2.5D look. **Sharp**, from the start, keeps the edges of the game’s pixels: neighbors mix only on the line between them, over less than one pixel of the screen, so all pixels look the same size and scrolling does not shimmer. **Smooth** is a plain, softer stretch. The player changes it under Settings > Graphics or under Options during a level. The picture fills the screen either way.

### 2.5D graphics

An experiment for the Sonic games, on from the start with a soft blur, shadows and lighting, and with depth off. The player changes it in the settings or under Options during a level. Background blur (off, soft, strong), depth (off, low, high), shadows and lighting each have their own switch. It changes only the picture, works the same in every Sonic game, and keeps everything the player can touch in its exact place.

### Options during a level

**One screen.** The app looks for a second display each time it starts something. Without one, the game gets the whole screen, held in landscape. An Options button at its bottom right opens the second screen’s pages over all of the game. A controller then moves through them instead of the game: the D-pad or the stick selects, A chooses, also locks an item, and B goes back a page and in the end closes them. In a level the 10 item slots lie in a bar along the bottom of the game, and new drops pop up into it. A level pauses while the pages are open; the garden goes on, because saving and the chao need the game, but it gets no input. After a level they open by themselves. In Chao World the rings and emblems stand at the top left of the game. While the player holds a chao, one card at the left shows its stats and one at the right its life, in place of the game’s own box: they come and go with that box, which waits beside the picture. Select opens and closes the options in a level and in the garden, on one screen or two, and a small line at the bottom of them says so on a device with a controller. “Screens” under Settings, Graphics, has Automatic, Dual screen and Single screen. With two screens the controls stay with the game, on whichever screen it is, with one exception: in the lobby and the gardens the D-pad moves through the panel on the other screen. While something is selected there, A chooses and B goes back. The left stick, another button, a touch on the panel or 8 seconds without a press give A and B back to the game. When the panel shows the tiny garden, the same buttons play that. In the game’s own menus and races the D-pad stays with the game.

**Touch controls.** Off at first. One setting for both games, in the setup guide, under Settings, and in the options during a level and in the garden. They lie over the game picture, on whichever screen it is: a D-pad, Jump and Start in a level; a stick, A, B, X, Y and Start in the garden, where a drag on a free place turns the camera. They hide while the game loads or the options are open, and a gamepad keeps working beside them. With one screen, the Options button moves away from the thumb while they are on: beside Start in a level, to the middle of the bottom edge in the garden.

The second screen has an Options page during a level: swap screens, the 2.5D graphics, a sharp or smooth picture, an FPS counter at the top right of the game, and No slowdown. New options for a running level go there.

## Updates

Each time the app starts, it asks GitHub for the latest release. When that is newer, the main menu asks once whether to download and install it. **Skip** keeps that version quiet, and **Check for updates** at the bottom of the settings always finds it. The app checks the download against GitHub's checksum, and Android's own installer asks the player before anything changes. Nothing about the player is sent, and without a connection the app starts as always.

## Home screen

The app opens on a home screen with three ways to play: play a random level, choose one in the level select, or go straight to the Chao Garden.

| Choice | What it does |
| --- | --- |
| Level select | First a row of large square cards, one for every game the app can play, that scrolls sideways with a bar underneath. Each has a pattern in the colors of the game’s box with the name in one style, or, once the official box art is there, the box alone in its own shape, and under it the name, the console, the year and the levels cleared. The ones the user has not added are gray, and open the file picker. A game that is there opens its levels by zone. Levels the player has cleared can be chosen, and so can the one after each of them, whether the player cleared it at random, in order or from here. The others are greyed out |
| Random level | Starts an act at random that is still on the knockout list, from all added games |
| Chao Garden | Opens the garden as the chosen character with no level first, for as long as the player likes |

- **The player picks Sonic, Tails or Knuckles on the main menu.** Random levels come from the acts that character can play. If no added game has them, or in a game without them, the game's own character plays.
- **Play in order** at the top of a game’s levels plays all its acts one after the other, with the boss acts. The app remembers the place for each game. In this mode there is no reroll. The haul, the prize and the emblem are the same as ever.
- **Leaving keeps the level in this mode.** The button reads "Save and exit" and goes back to the main menu. Leaving that way, closing the app, or switching away from it keeps the state of the whole console, with the items, in one file per game. "Resume game" loads it, and the level goes on from the same moment, paused for a second and a half so the player sees where they are. Clearing the level or losing the last life removes the file, and so does "From the start". A state only fits the same game file, and for Sonic Adventure 2 also the same version of the app. Otherwise the level starts over.
- **The very first playthrough always starts with Sonic 1, Green Hill Act 1.** Without Sonic 1 it is Emerald Hill Act 1 of Sonic 2, and without both the first act of Sonic 3. Nothing else is open until it is cleared. Once the player has cleared it, every level is a random act from a random game, including the first one each time the app opens.
- Every normal act is playable, with its boss fight where it has one. Beating the boss clears the act. Bonus stages and special stages are left out of every game.
- An act with only bosses and no enemies, such as Death Egg or the third acts of Sonic CD, never comes up at random. Like every act, it opens in the level select once the act before it is cleared.
- The menus use bold, straight shapes and quick animations in the spirit of Sonic Mania, and play an original tune in that style. All art and music is made for this app. The music fades in over a few seconds, and can be switched off.
- Small icons at the bottom right of the main menu open the creator’s YouTube, Discord, X, Patreon and Buy Me a Coffee pages. X shows once its address is known. While the player is in the menus, the bottom screen shows a chao on the garden’s green, with drifting stripes. “Report a bug” in the settings opens a new GitHub issue with the last report filled in, and the player sends it. “Copy report” copies the same report for pasting into Discord.
- A new player gets a setup guide with one step each for the aspect ratio, the Sonic games, the SA2B disc and the save. Every step can wait. The aspect ratio step shows a little 16:9 and a little 4:3 screen, with the one that fits the device already chosen. A file that does not fit gets a clear reason. The guide can be opened again from the settings.
- The setup guide and the Input settings ask which layout the controller has, Xbox (A below, B at the right) or Nintendo (B below, A at the right), draw it that way and light up what is pressed. The app goes by the letters: A jumps and chooses, B goes back. “Learn buttons” asks for A, B, X and Y one by one, for a controller that sends other letters than the ones printed on it. This counts for the menus, the Sonic games and both gardens.
- Tips turn up on the loading screens.
- **Backup** in the settings, and on the guide’s first page, puts the chao, the progress and the settings in one file, and restores them on another device or in another copy of the app. It never holds a game or the disc. What a restored backup replaces stays on the device.
- “Credits and licenses” in the settings names PokeDaisy, the emulators and every library in the app, with the text of each license.
- Every menu that has more than fits shows a see-through scroll bar at its right edge.
- **Official box art** is never part of the app or the repository. The app downloads it only after the player links an account of their own under Settings, General, Game art (also a step of the setup guide). IGDB works with the player’s own Twitch Client ID and Secret. The app takes the game of the same name, console and release year, because fan games share the names. ScreenScraper needs developer access for the app itself, which goes into `config/screenscraper.properties` (`devid`, `devpassword`, never committed). Until then the app says that it is not available. The account and the pictures stay on the device and out of backups and reports.
- Random works through a knockout list. Clearing a level, also from the level select, takes it off the list, and no level comes back until all of them are done. Then the list starts over. A level the player left unfinished stays on it, but does not come up within 5 levels while others are left.
- **Quit** in a level first asks "Are you sure?", with "Keep playing" as the choice a controller starts on. It says that items from the last checkpoint are safe for the next try at this act.
- A **Reroll** button on the bottom screen gives up the current level for another random one. It never brings back a level the player just turned down while others are left. After 10 seconds of play, or with items not yet banked, it asks for a second tap. Unbanked items are lost. A level left sooner than that does not count as played. The very first level cannot be rerolled, nor can the last one on the list.
- Only games the user has added and that have a tested profile appear. A game without a profile is shown as “not supported yet”.
- A picked or random level starts at its beginning with empty slots, and follows the same drop, checkpoint and garden rules as any other level.
- A level started from here never overwrites the player’s progress in that game’s normal playthrough.
- A garden visit from here delivers any haul still waiting in the journal. With none waiting, it adds nothing and leaves the garden as it was.
- Leaving a garden visit that started here returns to the home screen.
- **Settings** in the garden has:
  - **Character**: Sonic, Tails, Knuckles, Amy, Tikal, Shadow, Rouge, Eggman, Metal Sonic or Chaos. The app remembers the choice and gives the garden menus that character's color. The four walkers are left out, because the game cannot bring them into Chao World.
  - **Jukebox**: any of SA2B's 156 songs in the lobby and the gardens, or the garden's own music. The app remembers the choice.
  - **Chao settings**: make all chao hungry, or wake all chao and take away their need for sleep. For testing, children can grow up 5 or 20 times as fast.
  - **Graphics**: a Low, Medium or High preset. Each has its own resolution (1x to 4x), anti-aliasing (off, FXAA, MSAA 4x, SSAA 4x), shadow resolution (1x to 8x) and depth of field (off, soft, strong). The player can change any of them, and each preset remembers it. Low is the console's own picture. It starts at Medium. Depth of field is off in every preset until the player turns it on. Changes show at once.
  - **Swap screens** and the details of the visit.
- The Chao Garden choice needs only the SA2B disc, so it works before any Sonic game is added.

## Garden handoff

A crash at any point must never lose or duplicate a haul. The app keeps a small journal on disk and marks a haul delivered only after SA2B has saved.

*Diagram: Items count as delivered only after the garden saves (Garden handoff · 6 steps)*

1\. Play the act · 2D core is running\
2\. Record the haul · Status: pending\
3\. Pause the 2D game · Save state, stop the core\
4\. Start the garden · As Sonic, in the Chao World lobby\
5\. Deliver the items · In the first garden entered, up to 10 per visit\
6\. Garden saves · Status: delivered\
next act\
If the app closes during steps 3 to 5, the haul is still pending and is offered again.

### Requirements

- Wait for the act’s score tally to finish before leaving the 2D game. On return, show the main menu.
- The page after an act goes to the garden by itself after 10 seconds. Its garden button counts down, with a shaded part that grows. The player can go sooner, or pick the next level or the home screen instead.
- Let the player choose a garden visit after every act (default) or after every zone. In zone mode, hauls queue in the journal.
- Skip SA2B’s intro and menus with a runtime patch that opens Chao World with Sonic selected. Generate patches from addresses; do not ship modified game code.
- Sonic arrives in the lobby, and the player picks any garden that is open. The items and special items drop in the first garden Sonic enters. Rings count from the lobby on, so the black market can come first. Leaving without entering a garden keeps the items for the next visit.
- Put items into the same inventory SA2B uses for animals and drives picked up in its own stages.
- Carry the rings Sonic holds at the end of each cleared act into the garden. They add to SA2B’s own ring total, which its black market takes as money. That total is part of the game’s save, so it runs on from visit to visit. The app adds rings up to a total of 99,999.
- There is one purse for the levels, the app, the Chao Garden and the Tiny Chao Garden. What the player wins or spends in one place changes the total in all of them, at once while both gardens are open. The rings the tiny garden had before count once, on top. Sending a chao between the gardens never changes the total.
- Bring at most 10 items per visit, oldest first, because Sonic can carry no more. Special items come on top of these. Any others stay in the journal for the next visit.
- Never lose what is on the garden floor. SA2B deletes floor items when Sonic arrives carrying something, so he arrives with empty hands and gets the items just after. Deliver only as many as the floor has places for. What lies there from an earlier visit makes room and goes back to the journal, for the next visit. The rest stay in the journal.
- Start each visit from the memory card save. Do not use Dolphin save states inside the garden: one [Dolphin forum user](https://forums.dolphin-emu.org/Thread-sonic-adventure-2-battle-saving-problem?page=2) reported that they broke saving.
- Show a loading screen until Sonic can move in the garden. The app skips the intro and the menus by itself.
- The second screen has a “Save and quit” button that makes SA2B save before the app closes the garden. Leaving through the teleporter saves and closes the same way. The player never reaches SA2B’s main menu.
- Run the garden at normal speed, 60 fps. Only the hidden loading part may run faster.
- Keep a dedicated memory card file for the app, with a rolling backup of the last five versions.
- The right stick turns and tilts the garden camera freely around Sonic. The game itself only has L and R for this.
- While the player holds a chao, the second screen can give it a new name of up to 7 letters. The game saves it with the garden.
- Always offer “Skip”, so a garden failure cannot block the 2D game.

## Build phases

Finish and demonstrate each phase before starting the next. Phase 0 can stop or reshape the project, so it comes first.

| Phase | Build | Done when |
| --- | --- | --- |
| 0. Risk tests | Three throwaway tests: Genesis core on ARM64; Dolphin opening the garden as Sonic; adding one animal and one crystal to Sonic’s inventory | Each test has a written result with measured speed, and the core and garden approach are chosen |
| 1. One loop | Sonic 2’s nine acts without a boss, plain slots, checkpoint banking, cheats menu, garden trip and return | Every item in the first milestone passes on the Thor |
| 2. Companion screen | Home screen (level select, random, Chao Garden), final layout, menu music, naming a chao, animations, swapping, chao stats | Works on the AYN Thor, in 4:3 and wide layouts |
| 3. Full Sonic 1, Sonic 2 and Sonic 3 | Every normal act profiled, boss acts included, without bonus stages or special stages | Every stage on the list can be cleared with no missed or false drops in a recorded run |
| 4. Release of version 1 (the app stays private and the name open until the owner decides) | Setup flow, error messages, credits, licenses, source release | A new user can reach the garden using only the in-app instructions |
| 5. More games | Sonic 3 & Knuckles, Sonic & Knuckles and Knuckles in Sonic 2 (0.60), Sonic CD (0.62), Sonic Advance 1, 2 and 3 (0.65), the Tiny Chao Garden (0.66) | Each game ships only with a complete, tested profile |

A native garden to replace Dolphin is a separate later project. Consider it only if garden start time or performance is still a problem after phase 3.

## Licensing

Release the app as open source under GPLv3, with full source for every build.

- A PokeDaisy fork must [stay under GPLv3 and carry the credit](https://github.com/enchyrn/pokedaisy) “Based on PokeDaisy by Lidor Itzhari”.
- Check the license of every core and library before adding it, and list them all in the app.
- Treat disassemblies as reference only. The [Sonic 1 disassembly](https://github.com/sonicretro/s1disasm) prohibits commercial use, so do not copy its code or data into the repository.
- The app is called Emerald Garden, with the permanent id `app.emeraldgarden`. The key that signs it stays outside the repository. Use original artwork and an original icon. Do not use Sega’s names or characters as branding.
- Patreon can fund development, but nobody may be blocked from sharing the GPL builds. Get legal advice before charging for access.

## Testing

- **Haul rules:** unit tests for drops, locks, full slots, banking, death, game over and save-state loading.
- **Profiles:** replay recorded inputs and compare the events with an expected list.
- **Handoff:** force-close the app at each of the six steps, then confirm nothing is lost or duplicated.
- **Devices:** two-hour play session per device, checking frame rate, heat, sleep and resume, and screen swapping.

Tests that need game files read them from a local folder that Git ignores.

## Unknowns to settle in phase 0

- [ ] How many animals and crystals can Sonic carry into the garden at once?
- [ ] Where does SA2B store carried items, and when does it write them to the save?
- [ ] What is the safest way to open Chao World directly with Sonic selected?
- [ ] What happens to unused items when the player leaves the garden?
- [ ] Which Genesis core holds 60 fps on ARM64 with per-frame memory reads?
- [ ] Can Dolphin be embedded in the app, or must it ship as a companion package?
- [ ] Which PokeDaisy repository is the official upstream?

### Findings from the source code

These come from reading the SA2B decompilation and PokeDaisy’s source. None has been confirmed in the running game yet, so the questions above stay open. The Genesis core result is from a homebrew test ROM, not a Sonic game.

- **Capacity:** Sonic carries 10 items in total, animals and crystals together. One act’s haul is at most 10, so it fits in one visit.
- **Storage:** carried items are held in memory only. Once dropped in a garden they take one of 10 save slots, written to the card when the player leaves Chao World.
- **Unused items:** they stay on the garden floor and are saved. The next time Sonic enters Chao World carrying anything, the game deletes all of them. Arriving with nothing deletes nothing.
- **Main save:** leaving Chao World also writes SA2B’s main save, so the app must load that save before jumping to the garden.
- **Dolphin:** it builds into the test app as a library, the way PokeDaisy does it. The garden runs well in the regular Dolphin app. Inside this app, on the AYN Thor, it opens the garden in 10 seconds and holds full speed.
- **PokeDaisy upstream:** its NOTICE file names the [GitLab repository](https://gitlab.com/pokedaisy/pokedaisy) as the source.

**Genesis core:** BlastEm and ClownMDEmu both build for ARM64, and both found every test kill with no false drops while reading memory each frame. BlastEm is the chosen core, and its GPLv3 license matches the app’s. On the AYN Thor it runs at 16 times full speed.

**Decision:** Sonic gets the items after he has entered the garden, so the game never deletes what is on the floor. This is built in phase 1 and still has to be confirmed in the running game.

## Instructions for Claude Code

Save this spec as `docs/SPEC.md` in the repository, then start with this prompt:

```text
Read docs/SPEC.md in full. Work on phase 0 only.
For each of the three risk tests, build the smallest thing that answers the
question, run it, and write the result to docs/phase0/ with measurements.
Use ROM and disc paths from local.properties; never commit game files.
Take memory addresses from the referenced disassemblies and confirm them in the
running game. If you cannot confirm one, mark it unverified and say so.
Stop after phase 0 and summarize what you recommend for phase 1.
```

Standing rules for every phase:

1. Never invent an address, hash or enemy count. Leave `TODO` until it is confirmed.
2. Never commit ROMs, disc images, extracted assets, saves or save states.
3. Never write to the user’s original save files.
4. Keep game-specific values in profiles, and tuning numbers in the config file.
5. Ask before changing a rule in this spec. Update the spec when a rule changes.
