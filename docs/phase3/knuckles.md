# Sonic & Knuckles, alone and with another game on it

Read from the [skdisasm](https://github.com/sonicretro/skdisasm) source. Every act was started in BlastEm on a computer on 2026-12-29 with the user's own files. **UNVERIFIED on a device.**

## Files

| File | What the app takes from it |
|---|---|
| Sonic & Knuckles (2 MB), also the copy in Sonic Classic Collection | Sonic & Knuckles: Mushroom Hill to Doomsday |
| Sonic & Knuckles + Sonic 3 (4 MB) | Sonic 3 & Knuckles |
| Sonic & Knuckles + Sonic 2 + the last 256 KB of the cartridge (3.25 MB) | Knuckles in Sonic 2, Sonic 2, Sonic & Knuckles |
| Sonic & Knuckles + Sonic 1 (2.5 MB) | Sonic 1, Sonic & Knuckles. On the console the two together only give the Blue Sphere game, which is a special stage |
| Virtual Console, all in one (5.25 MB) | Sonic 3 & Knuckles, Knuckles in Sonic 2, Sonic 2 |

- `Rom.games` takes a file apart. A profile says with `lockedOn` which game must be on top.
- Once Sonic 3 and Sonic & Knuckles are both added, `App.add` puts them together. Both share the id `sonic3k`, so progress carries over. The list of games has a line for each, and Sonic & Knuckles keeps its check mark then (`holds` in the profile).
- The copy in Sonic Classic Collection has 14 of Sega's emulator codes. The app turns them back (`emulatorCodes`).

## What differs from Sonic 3

- **Memory:** the same places as in `sonic3.md`.
- **Code:** the second half of the file has the same code once more, so the app looks only in the first (`codeIn`, `search`). Knuckles in Sonic 2 runs from its last 256 KB.
- **Player:** `0xFF0A`, copied each time a level loads. 0 is Sonic and Tails, 1 Sonic, 2 Tails, 3 Knuckles. Without Sonic 3 only 1 and 3 work: with 0 the game ran at 24 of 60 pictures, because Tails is not in it.
- **Ways:** Sonic and Tails go from Lava Reef 2 to the boss act and through Hidden Palace, Sky Sanctuary 1 and Death Egg. Knuckles goes from Lava Reef 2 to Hidden Palace and Sky Sanctuary 2 (`nextFor`, `for`).
- **Checkpoints** are not numbered from one in each act, so the profile lists their numbers.
- **Not random:** acts that are only a fight or the way to one: Lava Reef 3, Hidden Palace, Sky Sanctuary 2, Death Egg 3 and Doomsday.
- `0xEE5E` (Act 3 flag) is cleared before an act. If it is set, the game loads the act without its title card.
- **16:9:** the patches of Sonic 3 fit. The backgrounds of Death Egg are one picture of 320 pixels with nothing beside it, so the sides mirror it. Sky Sanctuary 2 gives columns their own heights, and each side goes on with the column next to it.

## Still to do

- [ ] Play every act on a device to its end, with each player.
- [ ] Doomsday as a level of its own: it starts as Super Sonic with 50 rings.
