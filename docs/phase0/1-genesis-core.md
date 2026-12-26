# Test 1: Genesis core on ARM64

**Status: both cores build for ARM64 and pass the event test. Speed on a real handheld is not measured.**

There was no Sonic ROM and no ARM device, so this used a homebrew ROM written for the test (`tools/genesis-bench/rom.s`).
It fills busy frames with object, sprite and memory work at the addresses the Sonic 2 disassembly gives, and counts its own kills.

## Results

The harness copied all 64 KB of game RAM and compared the object table on every frame.

| | BlastEm (`efdf9c9`) | ClownMDEmu (`a4e557c`) |
| --- | --- | --- |
| License | GPLv3 | AGPLv3 |
| Builds for ARM64 | Yes, after about 8 minutes | Yes, in under a minute |
| ARM64 library size | 26 MB stripped | 1 MB |
| Mean frame, x86-64 cloud machine | 1.2 ms | 0.8 ms |
| 99th percentile frame, same machine | 1.8 ms | 1.4 ms |
| Mean frame, ARM64 build under QEMU | 11.0 ms | 9.2 ms |
| RAM copy and compare, x86-64 | 0.005 ms | 0.004 ms |
| Save state size | 142 KB | 1.1 MB |
| Kills found / real kills, ARM64 build | 22 / 22 | 22 / 22 |
| False drops from decoys, ARM64 build | 0 / 22 | 0 / 22 |

A 60 fps frame is 16.7 ms. QEMU translates ARM code on an x86 machine: it proves the builds work, and says nothing precise about a handheld.
After 700 frames, the ARM64 and x86 builds of each core had drawn identical video.
Reading memory every frame costs almost nothing on either core.
BlastEm's x86 JIT does not exist on ARM. Its portable core, tested on x86, ran at the same speed as the JIT (1.2 ms).

## Detecting a kill without hooks

In Sonic 2, `Touch_KillEnemy` turns the enemy's own object slot into explosion `0x27`. A broken monitor puts its explosion in a *new* slot.
So: a kill is a slot that held a listed enemy last frame and holds `0x27` this frame. Neither core needs changes.
`respawn_index` (offset `0x23`) identifies the enemy, so it pays out once.

Risk for later zones: objects A4, AB and C2 also turn into `0x27` on their own code paths. Check these when their acts are profiled.

## Recommendation

Use **BlastEm** first: GPLv3 matches the app's license and its save states are far smaller. Keep ClownMDEmu as the fallback behind `core-api`.
ClownMDEmu was faster here, so swap if BlastEm misses 60 fps on the Thor.

## To finish on the Thor
1. Build with the NDK, run `bench` with each core, and record the mean and 99th percentile.
2. Play Emerald Hill Act 1 from the user's ROM, and compare detected kills with a video.
