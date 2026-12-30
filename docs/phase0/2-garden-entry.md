# Test 2: Dolphin opens the garden as Sonic

**Status: built into the [test app](../../app/README.md). Passed with the real game on the AYN Thor on 2026-12-26.**
Source: the byte-matching GSNE8P decompilation (urbanizedsquid/sonic-adventure-2-battle, commit 987f9d73). All values are in
[the profile](../../profiles/sa2b-gamecube-usa.json).

## Can Dolphin be embedded?

Yes. The `garden/` module builds Dolphin 2609b as one 12 MB ARM64 library, based on PokeDaisy's `wii/` module, with GameCube pad input,
the disc read through Android's file picker, and its own process. The user reports the garden runs well in the regular Dolphin app.

## How the app gets there

It changes data only. No game code is patched.

1. **Load the save the normal way.** The app presses Start and A for the player, checking the menu's own state before each press. With several
   saves it stops and lets the player choose. It never overwrites or deletes a save. Since 0.39 it makes one when the card has none.
2. **End the menu as the Stage Map would.** On the main menu it sets the values below. Then it points the menu module's update function at a piece
   of the game's own code that returns 1, which means "start a stage". The game closes the menu and loads Chao World itself.
3. **Start in the lobby** (area 7), as the game itself does, so the player picks a garden: 1 neutral, 2 hero, 3 dark. Since 0.11. Before, the app
   changed the first area to the neutral garden, and the results below are from then.

It stops before step 2 if no save is loaded, because leaving Chao World also writes the main save.

## State to set (RAM, GSNE8P)

| What | Address | Value |
| --- | --- | --- |
| `currentStageNumber` (s16) | `0x803AD820` | `0x5A`, Chao World |
| `stagePlayerOneCharacter` (s32) | `0x803AD828` | `0`, Sonic |
| `sa2GameState.TWO_PLAYER` (s8) | `0x801CC186` | `0` |

The game's own Stage Map does the same in `StageMapLaunchMission`, `MAP_CHAO` case.

| Next mode (u32) | `0x801CC1EC` | `4`, used when the menu ends |
| Demo, play mode, stage entry, transition (s8) | see profile | `0` |

`startupMode` itself is not written. The game moves it from the next mode.

## Result on the AYN Thor (2026-12-26, app 0.2, Vulkan)

The app opened the user's disc and put Sonic in the neutral garden **18.0 seconds** after power-on, 7 of them in the opening movie that 0.3 skips.
The user walked back to the lobby and left Chao World, and the save reached the memory card. Seen in the log:

- Every address used to get there was right: modes, menu, saved card, module, areas, stage step and save state.
- **The garden is playable at stage step 16**, not 8 as first read from the source. The app waited for 8, so it never saw the arrival and never ended its fast-forward.
  That is why the garden ran far too fast. Fixed in 0.3: only the way to Chao World may run fast.
- On leaving, the game writes the Chao file, then the main save, then clears its busy flag and moves to step 8 and 19. It then goes to its own menu.
  Version 0.3 stops Dolphin at that step, so the menu never shows. Dolphin writes the memory card out as it stops.

Garden speed was not measured, because of the wrong step. It ran faster than real time without the limit, so there is room to spare.

## Result of version 0.3 on the AYN Thor (2026-12-26, Vulkan)

| Measurement | Result |
| --- | --- |
| Power-on to Sonic moving in the garden | **10.0 s** |
| Garden speed | mean 100.0%, lowest 99.9% (17 samples, about 8 seconds) |
| Quit to both files saved | 2.9 s, then 0.1 s until the app saw them on the disk |

The movie skip, loading screen and closing before the menu worked. The logged run ended through the pause menu's own quit (steps 17, 29, 21).
The user reports that saving and leaving work as expected. No log yet shows the second screen's button.

## Save and quit

Rule from the user: the garden ends with a save, and the app never leaves the player in the rest of SA2B.

- **Leaving Chao World** through the lobby: the app closes once both files are written.
- **Save and quit** on the second screen sets stage step 17, in which the game notes what lies in the garden, and then 29. The game's own pause menu does the same for "quit" in Chao World, and so does its rule that a race
  (area 4) cannot end this way. The game saves, moves to step 21, and the app closes.
- The player's buttons are off on the main menu and while saving. They come back if the save takes over 20 seconds, in case the game is asking something.
- A loading screen covers the game until Sonic can move. It lifts early if nothing changes for 30 seconds of game time, so the player can see a question.

## Tested without the real game

`garden/testgame/` builds a small stand-in disc with the same memory layout and the same order of menu and stage steps, written from the decompilation's
description. On an x86-64 Android 13 emulator the test app opened it through the file picker, pressed the buttons, loaded the "save", jumped, changed the
lobby to the neutral garden, and arrived with both items. The picture came through Vulkan, and leaving to the home screen and coming back worked.
With OpenGL the steps ran but the picture stayed black, because that emulator's old software OpenGL rejects some of Dolphin's shaders. OpenGL still has to be seen on a handheld.

This proves Dolphin runs inside the app and that disc reading, the pad, memory access and the steps work together. It does not prove the addresses, the real game's
behavior, or the speed. That emulator had no hardware acceleration.

Ten unit tests also cover several saves, no save, a save that did not load, too many items, and code that is not where it should be.

## Left for phase 1

Longer garden sessions, heat, and five starts in a row.
