# Starting, following and ending an act in Sonic 2

**Status: from the s2disasm source (commit 3195c1b), unit-tested against a stand-in. Not yet confirmed in the running game**, except the
enemy detection in Emerald Hill Act 1, seen on the AYN Thor on 2026-12-26. Addresses are in `profiles/sonic2-genesis-rev0*.json`.

## Start any act

Press Start until the game begins a level. Then write zone and act, clear the last checkpoint and set the "level inactive" flag. The
game loads that act by itself. This is what its own score screen does to go from act to act. The app runs this part unpaced behind a cover.

**Reroll** does the same in the middle of an act. A paused game does not look at the flag, so the app presses Start until it goes on. While a
title card is up the game clears the flag as it loads, so the app waits for the level to begin and asks then.

## Follow it

- **Cleared:** the zone and act change to the ones that come next in the game's level order. The game does that only after the score is counted. The app stops the game on that frame.
- **Checkpoint:** the last checkpoint number goes up.
- **Death:** the player object's routine becomes 6 or more. The app then restores the slots from the last checkpoint.
- **Game over:** the game leaves level mode.
- **Broken:** the zone or act changes to anything else, or the frame counter stands still for 180 frames without a pause. The report then lists
  which parts of memory changed.
- **Defeated enemy:** a slot turns from an enemy into the explosion, with status bit 7 set. Asteron explodes by itself without that bit.
- **Rexon** is killed at its front head, which has no spawn ID, so the app uses its body's.

The special stage stars are removed as they appear, so an act never leads to a special stage.

## The Aquatic Ruin freeze

Seen on the Thor on 2026-12-26 with versions 0.4 and 0.12, both times in Aquatic Ruin Act 1. Fixed in 0.13, not yet confirmed on the device.

- BlastEm counts time in a 32-bit number that runs out after about 80 seconds of play, so it winds all its counters back shortly before that.
- `m68k_execute` compares the counter with its own copy of the time to stop at. When the winding back happened while that function was running,
  its copy stayed high, so it ran the game until the counter had gone all the way round: about 80 seconds of the game in one frame, without
  buttons, and without the app's invincibility, which works once per frame. Sonic lost a life and was back at the start.
- This only happens when the picture ends while the processor is busy, as in a slow frame. In most rounds nothing went wrong.
- The 0.12 report fits: one frame of 10,625 ms, about 4,784 frames of 2.2 ms each. The 0.4 report has the same lost life and jump in position but
  no long frame, so there it is only likely.
- `genesis/blastem.patch` now winds back only between two runs of the processor. A frame of a second or more is listed in the level report.

## Invincible Sonic

Each frame the app keeps the "just been hurt" timer at `0x3C` (the sprite stays visible and rings can be picked up), fills his air, and
holds the clock under ten minutes. Pits and crushing kill without asking the timer. Then the app puts Sonic back at the last place
he stood, and further back if he dies there again.

## Acts

Counts, checkpoints, start and signpost come from the object layouts. All 20 acts are in, since 0.15. The new
ones are UNVERIFIED: read from source code, not yet seen running.

| Act | Enemies |
| --- | --- |
| Emerald Hill 1 | 32 |
| Chemical Plant 1 | 13 |
| Aquatic Ruin 1 | 38 |
| Casino Night 1 | 2 |
| Hill Top 1 | 9 |
| Mystic Cave 1 | 18 |
| Oil Ocean 1 | 22 |
| Metropolis 1 | 34 |
| Metropolis 2 | 31 |
| Emerald Hill 2 | 29 |
| Chemical Plant 2 | 5 |
| Aquatic Ruin 2 | 53 |
| Casino Night 2 | 6 |
| Hill Top 2 | 23 |
| Mystic Cave 2 | 20 |
| Oil Ocean 2 | 28 |
| Metropolis 3 | 58 |
| Sky Chase | 52 |
| Wing Fortress | 10 |
| Death Egg | 0 |

Every enemy drops one item, so Casino Night Act 1 gives at most 2. Bosses drop nothing.

### Acts that work differently

- **Sky Chase:** its enemies have no spawn ID, so each defeat counts once (`enemiesHaveIds`). Sonic always stands on the plane, so Invincible
  Sonic puts him back above it (`carrier`). The turtles themselves cannot be destroyed, only their riders.
- **Sky Chase and Wing Fortress** go on to the next act without counting the score.
- **Death Egg** ends in the game's ending (mode `0x20`), which counts as cleared. The game does not come back from there, so the app loads the state
  from the start of the act before it starts another level. It has no enemies, so it is not in the random choice (`random`).
