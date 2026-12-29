# Sonic CD: how the app follows it

**Status: built in version 0.62. Read from the sonic-cd-disassembly source and checked against the user's own disc on a computer. Not yet seen on the
device.** The profile is `profiles/soniccd-segacd-usa.json`. It uses the same core as the other games (BlastEm, which also plays the Sega CD).

This is the USA disc, as a `.chd` file. The app knows it by its list of tracks: 35, with 59261 sectors of data in the first. It copies the disc, because the core needs a real file.

## No BIOS

The Sega CD's own program is not in the app and the player does not need it. `genesis/drive.c` answers the few calls the game makes: reading files, music and memory.
It is a stand-in for this game only.

## Changes to the game

The disc is never changed. When the game reads a file, the core hands it over with a short list of changes. They are in `disc` in the profile, and `genesis/drive.h` says how they get to the core.

- **Acts:** the first program of the game (title screen, menu, saves) makes way for a small one that waits for the app. It starts the act that is asked for, in the present, and says how it ended.
- **16:9:** objects appear and vanish further out, sprites are not cut at the edge, and score and time go to the corner.
- **Giant ring:** it never opens the special stage.

| RAM | |
| --- | --- |
| `0x0F04` | The act the app asks for: `0x8000`, zone and act |
| `0x0F06` | `0x04` waits (also after a game over), `0x8C` loads, `0x0C` the act runs |
| `0x1506` | Zone and act. `0x7F00` once the act is cleared |

To leave an act that runs, the app writes its request, takes the lives away and sets the restart flag.

## What is different from the other games

- **Time travel** loads another map of the same act. A robot has the same number in the past, the present and the future, so it pays once in each act.
- **Every zone has its own list of objects**, so the profile has no list of enemies. Only a robot that the player breaks turns into an explosion (`0x18`) with status bit 7.
- **Act 3** of each zone is the boss, in the bad future. It has no robots, so it never comes up at random.
- Some parts of robots in Stardust Speedway and Quartz Quadrant have no number and drop nothing.
- **Only Sonic** is in this game.

## Checked on a computer

All 21 acts start, run in 16:9, can be left for another act, and can be tried again after a game over. All 14 acts with a signpost end. Every picture got its in-between picture and its layers.
The seven boss acts were started, but not beaten: **the end of a boss fight is not confirmed.**

## Acts

| Act | Robots in the present | Checkpoints |
| --- | --- | --- |
| Palmtree Panic Act 1 | 23 | 3 |
| Palmtree Panic Act 2 | 39 | 5 |
| Palmtree Panic Act 3 | 0 | 0 |
| Collision Chaos Act 1 | 28 | 4 |
| Collision Chaos Act 2 | 39 | 4 |
| Collision Chaos Act 3 | 0 | 0 |
| Tidal Tempest Act 1 | 20 | 3 |
| Tidal Tempest Act 2 | 19 | 2 |
| Tidal Tempest Act 3 | 0 | 0 |
| Quartz Quadrant Act 1 | 18 | 6 |
| Quartz Quadrant Act 2 | 24 | 5 |
| Quartz Quadrant Act 3 | 0 | 0 |
| Wacky Workbench Act 1 | 27 | 3 |
| Wacky Workbench Act 2 | 32 | 4 |
| Wacky Workbench Act 3 | 0 | 0 |
| Stardust Speedway Act 1 | 30 | 5 |
| Stardust Speedway Act 2 | 16 | 6 |
| Stardust Speedway Act 3 | 0 | 0 |
| Metallic Madness Act 1 | 6 | 8 |
| Metallic Madness Act 2 | 7 | 7 |
| Metallic Madness Act 3 | 0 | 0 |

## The end of an act

After the score the game counts on to its own next act and fades out for about 20 pictures (`0x8C`). Only then it says `0x7F00`. Version 0.62 took that for a crash,
so no act could be cleared. Since 0.63 the app waits for the word. All 14 acts with a signpost were run with the app's own guide, past the sign and on into another act.
