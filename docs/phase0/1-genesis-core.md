# Test 1: Genesis core on ARM64

**Status: both cores build for ARM64 and pass the event test. The [test app](../../testapp/README.md) is ready. Speed on a real handheld is not measured.**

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

Use **BlastEm** first: GPLv3 matches the app's license and its save states are far smaller.

**The user chose BlastEm on 2026-12-26.** ClownMDEmu is no longer in the repository. Commit `ee9ee8f` still has it.

## Result on the AYN Thor (2026-12-26, BlastEm)

Passed. Snapdragon 8 Gen 2 (QCS8550), Android 13, the user's Sonic 2 revision 00, 7,233 frames of Emerald Hill:

| Measurement | Result | Limit |
| --- | --- | --- |
| Work per frame, mean / 99% / longest | 1.44 / 2.25 / 7.61 ms | 16.69 ms |
| Late frames | 0 | |
| Memory check, mean / longest | 0.016 / 0.798 ms | |
| Sound gaps | 0 | |
| Flat out | 16.4 times full speed | |
| Save state | 138 KB, 0.5 ms to save, 0.1 ms to load | |

It found nine enemies in Act 1 (Masher, Buzzer and Coconuts), none twice and none off the list. The user has not said whether nine is what they defeated.

The user's ROM is **revision 00**, so it has its own profile. In the disassembly Act 1's objects are the same in both revisions. Act 2's are not.

## Android build

BlastEm builds with NDK r28c through `tools/build-blastem.sh`. ClownMDEmu built too. Every symbol its ARM64 library needs exists on Android 10.
The same ARM64 BlastEm objects, linked into a standalone program and run under QEMU, found 22 of 22 kills and paid for none of the 22 decoys.

The test app was checked on an x86-64 Android 13 emulator with a simulated second screen and the homebrew ROM. On both cores it
ran the game on one screen and the numbers on the other, and found every kill in order with none twice. The speed test put the game
back exactly where it was (ClownMDEmu). Controls (BlastEm), swapping screens, picking a file and quitting worked.
That emulator had no hardware acceleration, so its speeds mean nothing.

BlastEm's makefile leaves two functions out of its x86-64 Android build. The script links them in. ARM64 is not affected.

## To finish on the handhelds

Follow [the test app's steps](../../testapp/README.md) on the Thor and the RG DDS. Then:

1. Record mean, 99th percentile and speed test results here.
2. Mark the profile's addresses confirmed once rings, lives, time and kills match the game.
