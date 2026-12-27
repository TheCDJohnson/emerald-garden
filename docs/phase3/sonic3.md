# Sonic 3: how the app can follow it

**Status: UNVERIFIED, read from the skdisasm source (commit abd62f4). Nothing is built or run yet.** It uses the same core as Sonic 2 (BlastEm).

## What is the same as in Sonic 2

Starting an act (zone, act, last checkpoint, "restart level" flag), the level mode `0x0C`, and the places of mode, zone, restart flag, frame
counter, pause, lives, rings and timer.

## What is different

| | Sonic 2 | Sonic 3 |
| --- | --- | --- |
| Object size | `0x40` | `0x4A` |
| Objects after the players | `0xB400` | `0xB128`, 90 of them |
| What an object is | A number (byte) | The address of its code (long), different in every version of the game |
| X, Y, speeds | `0x08`, `0x0C`, `0x10`, `0x12` | `0x10`, `0x14`, `0x18`, `0x1A` |
| Status | `0x22` | `0x2A`, bit 7 still means "defeated by the player" |
| Which enemy it is | Spawn number at `0x23` | Address of its place in the respawn table (`0xEB00`) at `0x48` |
| Last checkpoint | `0xFE30` | `0xFE2A` |
| Zone and act once more | none | `0xEE4E`, must be written too |

- **The explosion:** its code address is not the same in every version. The game writes it when an enemy is beaten, so the app can read it from the
  user's own file: find the code that does that (the way the 16:9 patches are found) and take the address out of it.
- **Enemies:** the same way, by code address, or simply by the enemy bits of `collision_flags` (`0x28`) on the frame before. TODO: check that nothing but enemies has them.
- **End of an act:** act 1 runs into act 2 without loading a level, and some zones switch to act 2 long before act 1 ends. "Zone and act changed" is
  therefore not enough. TODO: follow the results screen.
- **Act 2** ends through the game's "start new level" with the next zone.

## Still to do

- [ ] Which file the user has: Sonic 3 alone, or Sonic 3 & Knuckles in one file. Their code and object layouts differ.
- [ ] Profile: acts, enemy counts, checkpoints, start and end of each act, from the object layouts.
- [ ] Rings into special stages and bonus stages: keep both out, as in Sonic 2.
- [ ] Invincible Sonic with the new offsets, and the timers, which are bytes here.
- [ ] 16:9: other places for camera, layout and blocks. Until then Sonic 3 is 4:3.
- [ ] The app itself: more than one game file, level select by game, random level and knockout list over all games, "Sonic 2" in messages.
