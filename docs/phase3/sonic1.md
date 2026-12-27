# Sonic 1: how the app follows it

**Status: built in version 0.30. Read from the s1disasm source (commit 8fb2443) and checked against the user's own file on a computer. Not yet
seen on the device.** The profile is `profiles/sonic1-genesis-rev00.json`. It uses the same core as Sonic 2 (BlastEm).

This is the first release (`GM 00001009-00`, "USA, Europe"). The later one, REV01, has other code and some other object layouts. The app says that it is not supported.

## What is the same as in Sonic 2

Starting an act (zone, act, last checkpoint, "restart level" flag), the places of mode, zone, frame counter, pause, lives, rings and timer, what the
player and the other objects look like in memory, the explosion `0x27` with status bit 7, and the spawn number at `0x23`.

## What is different

| | Sonic 2 | Sonic 1 |
| --- | --- | --- |
| The player | `0xB000` | `0xD000` |
| Objects of the level | `0xB400` | `0xD800`, 96 of them |
| Air, and "something holds the player" | In the player's object | On their own, at `0xFE15` and `0xF7C8` |
| Side of a loop | `0x3E` | Bit 6 of `0x01`. Invincible Sonic puts it back with the place |
| Way into the special stage | Stars of a checkpoint | The giant ring behind the signpost (`0x4B`), removed as it appears |
| Ending | Mode `0x20` | Mode `0x18` |

- **Scrap Brain Act 3** is the fourth act of Labyrinth inside the game (`0x0103`), and the **Final Zone** the third of Scrap Brain (`0x0502`).
- **Scrap Brain Act 2 and 3** go on to the next act without counting the score.
- **Marble Act 2** calls its only checkpoint number 5.
- **Final Zone** has no enemies, so it never comes up at random.
- **Bombs** in Star Light and Scrap Brain cannot be destroyed, so they drop nothing.

## Spikes

The game's spikes hurt Sonic while he still flashes from the last hit. Everything else checks that time first (`0x30` of the player), and so do the spikes of the
later games. Invincible Sonic keeps that time running, so spikes got past it too. The app changes its own copy of the game, in 16:9 and in 4:3, so that spikes check the time as well.

## Acts

| Act | Enemies | Checkpoints |
| --- | --- | --- |
| Green Hill Act 1 | 32 | 2 |
| Green Hill Act 2 | 42 | 1 |
| Green Hill Act 3 | 44 | 4 |
| Marble Act 1 | 12 | 1 |
| Marble Act 2 | 26 | 1 |
| Marble Act 3 | 32 | 2 |
| Spring Yard Act 1 | 24 | 2 |
| Spring Yard Act 2 | 20 | 1 |
| Spring Yard Act 3 | 22 | 2 |
| Labyrinth Act 1 | 30 | 1 |
| Labyrinth Act 2 | 15 | 1 |
| Labyrinth Act 3 | 35 | 2 |
| Star Light Act 1 | 9 | 0 |
| Star Light Act 2 | 7 | 0 |
| Star Light Act 3 | 12 | 1 |
| Scrap Brain Act 1 | 13 | 2 |
| Scrap Brain Act 2 | 13 | 0 |
| Scrap Brain Act 3 | 48 | 2 |
| Final Zone | 0 | 0 |

## Checks so far

- **The user's own file on a computer (2026-12-27):** the ARM64 core started all 19 acts with the changed copy for 16:9 and ran about 4 to 8 seconds of each. The pictures
  look right at both sides, and the drawing for 120 fps agreed with the console's.
- **The app's `LevelGuide`** started four acts with the same file (Green Hill 1, Marble 2, Labyrinth 1, Final Zone), ran 20 seconds of each and counted enemies once.
- **Star Light's pylon** in the foreground was missing in the first try. It goes round the console's 512 pixels, and its height uses a bit that the console
  ignores. The second part is fixed in the core and so also counts for Sonic 2 and 3.
- **Not seen:** the end of an act, a boss, a checkpoint, and everything on the device.

## Still to do

- [ ] Play every act on the Thor: it starts, enemies drop once, it ends, and the next one follows.
- [ ] Confirm 16:9 and 120 on the Thor.
- [ ] The surface of the water in Labyrinth is drawn only in the console's own 320 pixels, as in Sonic 2.
