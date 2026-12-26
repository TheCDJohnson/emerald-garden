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
- **Broken:** the zone or act changes to anything else, or the frame counter stands still for 180 frames without a pause. Seen once, in
  Aquatic Ruin Act 1 on the Thor on 2026-12-26 with version 0.4: zone, lives and position changed at once and the game froze. The game's own code
  does not do that there, so something overwrote its memory. **The cause is not known yet.** The report now lists which parts of memory changed.
- **Defeated enemy:** a slot turns from an enemy into the explosion, with status bit 7 set. Asteron explodes by itself without that bit.
- **Rexon** is killed at its front head, which has no spawn ID, so the app uses its body's.

The special stage stars are removed as they appear, so an act never leads to a special stage.

## Invincible Sonic

Each frame the app keeps the "just been hurt" timer at `0x3C` (the sprite stays visible and rings can be picked up), fills his air, and
holds the clock under ten minutes. Pits and crushing kill without asking the timer. Then the app puts Sonic back at the last place
he stood, and further back if he dies there again.

## Acts

Counts, checkpoints, start and signpost come from the object layouts. Acts with a boss and Sky Chase are left out.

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

Every enemy drops one item, so Casino Night gives at most 2.
