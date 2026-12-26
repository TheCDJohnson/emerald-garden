# Test 2: Dolphin opens the garden as Sonic

**Status: built into the [test app](../../testapp/README.md). Not run with the real game yet.** Every address is unverified until seen in the running game.
Source: the byte-matching GSNE8P decompilation (urbanizedsquid/sonic-adventure-2-battle, commit 987f9d73). All values are in
[the profile](../../profiles/sa2b-gamecube-usa.json).

## Can Dolphin be embedded?

Yes. The `garden/` module builds Dolphin 2609b as one 12 MB ARM64 library, based on PokeDaisy's `wii/` module, with GameCube pad input,
the disc read through Android's file picker, and its own process. The user reports the garden runs well in the regular Dolphin app.

## How the app gets there

It changes data only. No game code is patched.

1. **Load the save the normal way.** The app presses Start and A for the player, checking the menu's own state before each press. With several
   saves it stops and lets the player choose. It never makes, overwrites or deletes a save.
2. **End the menu as the Stage Map would.** On the main menu it sets the values below. Then it points the menu module's update function at a piece
   of the game's own code that returns 1, which means "start a stage". The game closes the menu and loads Chao World itself.
3. **Choose the garden.** Chao World always queues the lobby first. While that is queued and nothing is loaded, the app changes the next area from 7 (lobby)
   to 1 (neutral garden) and the previous area to 7, so Sonic should arrive as if from the lobby.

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

## Tested without the real game

`garden/testgame/` builds a small stand-in disc with the same memory layout and the same order of menu and stage steps, written from the decompilation's
description. On an x86-64 Android 13 emulator the test app opened it through the file picker, pressed the buttons, loaded the "save", jumped, changed the
lobby to the neutral garden, and arrived with both items. The picture came through Vulkan, and leaving to the home screen and coming back worked.
With OpenGL the steps ran but the picture stayed black, because that emulator's old software OpenGL rejects some of Dolphin's shaders. OpenGL still has to be seen on a handheld.

This proves Dolphin runs inside the app and that disc reading, the pad, memory access and the steps work together. It does not prove the addresses, the real game's
behavior, or the speed. That emulator had no hardware acceleration.

Ten unit tests also cover several saves, no save, a save that did not load, too many items, and code that is not where it should be.

## To run

Follow the test app's steps on the Thor and the RG DDS, five times each. Record the time to the garden and the speed from the results.
