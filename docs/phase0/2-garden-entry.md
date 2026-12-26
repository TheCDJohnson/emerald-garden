# Test 2: Dolphin opens the garden as Sonic

**Status: designed from source, not run.** No SA2B disc was available. Every address is unverified until seen in the running game.
Source: the byte-matching GSNE8P decompilation (urbanizedsquid/sonic-adventure-2-battle, commit 987f9d73).

## Can Dolphin be embedded?

Very likely. PokeDaisy already does it: its `wii/` module builds Dolphin's core as an arm64 library behind a 429-line JNI file,
with a 96-line Dolphin patch. It runs in PokeDaisy's own process there and drives a Wii Remote. We would need our own process and
GameCube pad input. Its notes list a real device's speed and sound as "not yet", so Thor performance is unknown.
`native-capture/wii_dump` is the matching headless tool, with memory peek/poke and scripted input. It is written for a Mac.

## State to set (RAM, GSNE8P)

| What | Address | Value |
| --- | --- | --- |
| `currentStageNumber` (s16) | `0x803AD820` | `0x5A`, Chao World |
| `stagePlayerOneCharacter` (s32) | `0x803AD828` | `0`, Sonic |
| `sa2GameState.startupMode` (u32) | `0x801CC1E8` | `4`, prepare the stage session |
| `sa2GameState.TWO_PLAYER` (s8) | `0x801CC186` | `0` |

The game's own Stage Map does the same in `StageMapLaunchMission`, `MAP_CHAO` case.

## Safest order

1. **First, scripted menu input.** It uses only code paths the game ships with.
2. **Then a direct jump**, once the main save is loaded.

**Hazard:** leaving Chao World also writes the *main* save. A jump that skips loading it could write a blank one.
Load the main save first, and only ever run on the app's own copy of the card.

Chao World opens in the lobby. Going straight to a garden needs one more step (`ChaoNextStage`, in the relocatable ChaoMain module).

## To run
Boot to a controllable Sonic in the garden on the Thor, five times. Record the time and frame rate of each.
