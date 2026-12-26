# Phase 0 summary

All three risk tests pass on the AYN Thor, the only test device. Measured 2026-12-26.

| Test | Result |
| --- | --- |
| [Genesis core](1-genesis-core.md) | BlastEm, 1.44 ms of 16.69 ms per frame, no late frames, 16.4 times full speed |
| [Garden as Sonic](2-garden-entry.md) | Dolphin inside the app, 10.0 s from power-on, 100% speed, saves and closes before the menu |
| [Add items](3-inventory.md) | One animal and one crystal arrive with Sonic |

## Recommendations for phase 1

1. **Keep both choices:** BlastEm and embedded Dolphin. Nothing measured calls for a native garden.
2. **Build the haul rules first**, in plain Kotlin with unit tests, then connect them to the kill detector and the garden.
3. **Deliver at most 10 items per visit.** Needs the user's yes, because it changes the spec's "deliver the rest in batches as the player uses them".
   Sonic carries 10 in total, and the game only drops items when he enters a garden. Entering with items also deletes whatever is on the floor. A second batch
   in one visit would need another area change and a floor rescue. Items over 10 wait in the journal.
4. **Do the floor rescue early in phase 1.** It is the one untested step that can lose a player's items.
5. **Back up the app's memory card before every visit** and keep the last five, before any real haul depends on it.
6. **Start Dolphin only after the 2D game has stopped.** 10.0 s leaves nothing spare in the 10 second target, so measure the whole handoff.

## Not proven yet

- Whether the kill count matches what the player defeated (nine logged in Act 1).
- A chao's new stats after a restart, the floor rescue, and long sessions with heat.
- The first milestone's return to Act 2.
