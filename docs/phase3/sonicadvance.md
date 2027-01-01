# Sonic Advance 1, 2 and 3: how the app follows them

**Status: built in version 0.65. Read from the public decompilations of the three games as a reference and checked against the user's own files on a computer. Not yet seen on
the device.** The profiles are `profiles/sonicadvance-gba-usa.json`, `sonicadvance2-gba-usa.json` and `sonicadvance3-gba-usa.json`.

Only the original USA versions work, and the app checks the whole file (SHA-1), because the core steps in at exact places of the program.

## The core

`gba/advance.c` is a small libretro core around [mGBA](https://github.com/mgba-emu/mgba), which is unchanged in `third_party/mgba`. `tools/build-advance.sh` builds it.
`gba/picture.c` draws the picture again from the same video memory, for 16:9, the layers of the 2.5D look and the pictures in between for 120 fps.

These games keep their objects in memory that moves, so the app cannot read them at fixed places as on the Genesis. The core gathers what the app needs in a block of its own,
and that is all the app sees. The addresses inside each game are in `gba` in the profile and go to the core and nowhere else.

| Block | |
| --- | --- |
| `0x0100` | The act the app asks for: `0x8000` and the number of the level |
| `0x0102` | `0x00` starts up, `0x04` waits (also after a game over), `0x8C` loads, `0x0C` the act runs |
| `0x0104` | Zone (always 0) and act, which is the game's own number of the level. `0x7F00` once the act is cleared |
| `0x010C` to `0x0118` | Lives, checkpoint, rings, time, who plays, camera |
| `0x0200` | The player |
| `0x0400` | 16 enemies that were just defeated, each with its number in the act |

## What is different from the other games

- **Acts** start directly, without title screen, menus or save. The game's own save is never used.
- **Drops:** the core sees the moment in which an enemy is destroyed, and by whom. Each pays once in each act, as in the other games. Parts of bosses have no number and drop nothing.
- **16:9:** 284 by 160 pixels in place of 240 by 160. Without 16:9 the picture is 3:2, the shape of the Game Boy Advance.
- **Buttons:** the lower button jumps, as in the other games. The right one is B (attack), and the shoulder buttons are L and R (tricks, and the partner in Sonic Advance 3).
- **Characters:** Sonic, Tails and Knuckles. Amy and Cream cannot be chosen in the app. Three final levels are only for Sonic: Moon Zone, True Area 53 and Nonaggression.
- **Boss acts** (Act 3 in Sonic Advance 2, Act 4 in Sonic Advance 3, and the final ones) never come up at random. The hub worlds, special stages and Chao gardens of the games are left out of the levels. The Tiny Chao Garden of the first game has [its own way in](tinychaogarden.md).

## Rings at the end of an act

The first two games set the ring count to 0 and go to their next level 2 to 16 frames before the app hears that the act is over. Until 0.9.2 the app copied that 0, so every cleared act of these two games paid no rings. Now the count stays as it was from the moment the level number changes. Checked with 57 rings at the goal: 57 arrive.

## Checked on a computer

All 67 acts start through the app's own level logic, with the 16:9 picture, the layers and the pictures in between. Enemies pay with the right number in all three games, and a game over, a pause, quitting and a return to a checkpoint work. The end was reached in the acts of Sonic Advance 2 that were tried, in all 21 acts of
Sonic Advance 3 with a goal, and in Neo Green Hill Act 1, Secret Base Act 1 and Casino Paradise Act 1 of the first game.
**Not confirmed:** the end of boss fights and of the final levels, and the end of the other acts of the first game, which goes the same way.
The Fireball in the first game cannot be destroyed, so it does not count as an enemy.

## Acts

### Sonic Advance

| Act | Enemies | Checkpoints |
| --- | --- | --- |
| Neo Green Hill Act 1 | 27 | 4 |
| Neo Green Hill Act 2 | 23 | 7 |
| Secret Base Act 1 | 10 | 4 |
| Secret Base Act 2 | 9 | 5 |
| Casino Paradise Act 1 | 19 | 6 |
| Casino Paradise Act 2 | 26 | 5 |
| Ice Mountain Act 1 | 17 | 6 |
| Ice Mountain Act 2 | 22 | 4 |
| Angel Island Act 1 | 18 | 4 |
| Angel Island Act 2 | 15 | 3 |
| Egg Rocket | 38 | 3 |
| Cosmic Angel | 62 | 4 |
| X-Zone | 0 | 0 |
| Moon Zone | 0 | 0 |

### Sonic Advance 2

| Act | Enemies | Checkpoints |
| --- | --- | --- |
| Leaf Forest Act 1 | 15 | 1 |
| Leaf Forest Act 2 | 14 | 1 |
| Leaf Forest Act 3 | 0 | 0 |
| Hot Crater Act 1 | 31 | 1 |
| Hot Crater Act 2 | 37 | 1 |
| Hot Crater Act 3 | 0 | 0 |
| Music Plant Act 1 | 26 | 1 |
| Music Plant Act 2 | 20 | 1 |
| Music Plant Act 3 | 0 | 0 |
| Ice Paradise Act 1 | 28 | 1 |
| Ice Paradise Act 2 | 26 | 1 |
| Ice Paradise Act 3 | 0 | 0 |
| Sky Canyon Act 1 | 17 | 1 |
| Sky Canyon Act 2 | 18 | 1 |
| Sky Canyon Act 3 | 0 | 0 |
| Techno Base Act 1 | 26 | 1 |
| Techno Base Act 2 | 24 | 1 |
| Techno Base Act 3 | 0 | 0 |
| Egg Utopia Act 1 | 59 | 1 |
| Egg Utopia Act 2 | 51 | 1 |
| Egg Utopia Act 3 | 0 | 0 |
| XX | 0 | 0 |
| True Area 53 | 0 | 0 |

### Sonic Advance 3

| Act | Enemies | Checkpoints |
| --- | --- | --- |
| Route 99 Act 1 | 23 | 5 |
| Route 99 Act 2 | 32 | 6 |
| Route 99 Act 3 | 29 | 4 |
| Route 99 Act 4 | 0 | 0 |
| Sunset Hill Act 1 | 18 | 3 |
| Sunset Hill Act 2 | 16 | 4 |
| Sunset Hill Act 3 | 18 | 3 |
| Sunset Hill Act 4 | 0 | 0 |
| Ocean Base Act 1 | 30 | 4 |
| Ocean Base Act 2 | 39 | 4 |
| Ocean Base Act 3 | 30 | 3 |
| Ocean Base Act 4 | 0 | 0 |
| Toy Kingdom Act 1 | 13 | 4 |
| Toy Kingdom Act 2 | 13 | 3 |
| Toy Kingdom Act 3 | 14 | 3 |
| Toy Kingdom Act 4 | 0 | 0 |
| Twinkle Snow Act 1 | 26 | 5 |
| Twinkle Snow Act 2 | 41 | 4 |
| Twinkle Snow Act 3 | 33 | 6 |
| Twinkle Snow Act 4 | 0 | 0 |
| Cyber Track Act 1 | 27 | 5 |
| Cyber Track Act 2 | 15 | 5 |
| Cyber Track Act 3 | 12 | 4 |
| Cyber Track Act 4 | 0 | 0 |
| Chaos Angel Act 1 | 21 | 4 |
| Chaos Angel Act 2 | 80 | 3 |
| Chaos Angel Act 3 | 11 | 2 |
| Chaos Angel Act 4 | 0 | 0 |
| Altar Emerald | 0 | 0 |
| Nonaggression | 0 | 0 |

## Speed, sound and ring light

- The games switch the console's sound to a higher rate while they run. The core therefore always hands the app 32,768 samples a second, averaged from whatever the console makes, because the app paces the game by its sound. Before 0.69 that made the games run at half speed.
- `gba/picture.c` draws whole tiles at once and splits the picture between three threads. On a computer one frame in 16:9 with the 2.5D look and 120 FPS went from 8.3 ms to about 3 ms, with the same pixels. Not measured on a handheld.
- Rings give a steady, faint gold light in these games. The light of the Genesis games is too strong for the smaller picture.
- The pictures between two frames (120 FPS) moved Sonic by the difference of two poses while he stood still, so he flickered. Since 0.83 a new pose does not count as movement.
