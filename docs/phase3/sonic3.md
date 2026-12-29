# Sonic 3: how the app follows it

**Status: built in version 0.21, UNVERIFIED. Everything here is read from the skdisasm source (`s3.asm`, commit abd62f4) and its object layouts,
and tested only against a stand-in.** The profile is `profiles/sonic3-genesis.json`. It uses the same core as Sonic 2 (BlastEm).

This is the original Sonic 3. Sonic 3 & Knuckles has other code and other object layouts and will be a profile of its own. A file of Sonic 3 &
Knuckles does hold the whole original Sonic 3 in its second half, which is how the console sees the two cartridges, so the app takes that part out
of it and plays it.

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
| Which enemy it is | Spawn number at `0x23` | Address of its place in the respawn table (`0xEB00`) at `0x48`. A part has none, and its enemy's address at `0x46` |
| Last checkpoint | `0xFE30` | `0xFE2A`. In Angel Island, Carnival Night and IceCap, act 2 counts on from act 1 |
| "Cannot be hurt" clock | Two bytes | One byte |

## How it works

- **Code addresses** (`code` in the profile): the app looks for a few instructions in the player's own file and takes the address out of them, the way the 16:9
  patches are found. When one is missing or there twice, the app refuses the file and says so. Three are needed: what the game puts in an enemy's place, what
  that turns into on its first frame, and the checkpoint.
- **Enemies:** an object that becomes the explosion with bit 7 of its status set. In this game only enemies do that, so there is no list of enemies. TODO: confirm in play.
- **End of an act:** act 1 loads the map of act 2 before its score is counted, in Angel Island and IceCap even before its boss. The game therefore keeps
  a second zone and act (`0xEE4E`) for what it shows the player. That one changes when the score of act 1 has been counted, and when act 2 leads to the next zone.
  The app goes by it (`shownAct`), and writes both when it starts an act.
- **In the next map** everything is further left (`joins`), and the places in the respawn table start anew, so an enemy's number has the map in it.
- **Launch Base Act 2** ends with the credits (mode `0x20`).
- **Special stages:** the game remembers the big rings already taken (`0xFF92`, four bytes). The app keeps all of them set, so none appears.
- **Bonus stages:** the stars of a checkpoint are removed, as in Sonic 2.
- **Menus:** title, then the save screen, both with Start. The save goes nowhere, because the app does not keep it.
- **Enemy counts** are the enemies in each act's own object layout. Angel Island Act 1 has some more in the map of act 2.

## Checks so far

- **AYN Thor, 0.22:** no act loads. The process ends soon after the act begins, and Angel Island Act 1 shows the game's save screen first. **Found from the 0.23 report, below.**
- **The user's own file on a computer (2026-12-27):** the ARM64 core and the app's `LevelGuide` started all 12 acts and ran about 13 seconds of each without a crash.
  A checkpoint and enemies counted. The Android parts of the app (picture, sound, screens) were not in that run, so the cause may be there.
  `RealGameTest` does this. It is skipped unless it is given a game file.
- **0.23:** the save screen stays hidden (`fadesFirst`). The core no longer ends the process when a game uses an address with nothing behind it. That was
  a wrong name in BlastEm (`ISLIB`), and was not seen to be the cause. The level report now says how the process ended.
- **0.24:** the 0.23 report named the cause: the class that reads the game's memory on the device had no `u32`, which only Sonic 3 uses (its object ids are
  4 bytes). `u32` was a method with a body in `GameRam`, and the built app lacked it in that class. It is now an ordinary function.
  `tools/check-apk.sh` looks for such gaps in a finished APK: it finds that one in 0.23 and none in 0.24. Run it on every build before sending it.

## Still to do

- [x] The user played Hydrocity Act 1 on the Thor with 0.24.
- [ ] Hydrocity Act 1 stopped after the boss (0.24, reported by the user). Not reproduced yet. From 0.26 the app keeps the report of a level that stopped by itself.

- [ ] Play every act on the Thor: it starts, enemies drop once, it ends, and the next one follows.
- [ ] Confirm 16:9 on the Thor (0.26, see `../phase1/wide.md`).
- [ ] Confirm "No slowdown" on the Thor. On a computer, about 28 seconds of Angel Island Act 2 fell behind in 29 of 1708 frames with the console's own
  processor speed and in none with the faster one. Hydrocity 2, IceCap 1 and Launch Base 1 did not fall behind either way.
- [x] Profiles for Sonic 3 & Knuckles: see `knuckles.md`.
- [ ] Sonic 3 from Japan or Europe, if its header is another one. The app then says that it is not supported.
