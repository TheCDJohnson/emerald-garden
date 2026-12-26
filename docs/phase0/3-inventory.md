# Test 3: add one animal and one crystal to Sonic's inventory

**Status: passed on the AYN Thor on 2026-12-26, app 0.3.** Source as in test 2.

A rabbit (3) and a green drive (22) were written before Chao World started. The count was 2 on arrival, and went to 1 and 0 as the game dropped them,
just before Sonic could move. The user saw both. Not checked yet: a chao's stats after using them and restarting, and the floor below.

## What the game does

- **Sonic carries 10 items in total**, animals and drives together (`item_stock_push`). An 11th pushes out the oldest.
- The stock lives in RAM only and is not saved. Returning to the title or loading a save file clears it.
- On entering a garden, the game drops the stock at the player's feet, one item about every 16 frames, last in first out.
- Each dropped item takes one of **10 save slots** shared by all three gardens. With no slot free it still appears, but is not saved.
- **Entering any Chao World area with one or more items in stock wipes all 10 slots first** (`AL_StageMasterExecutor`, `MD_STAGE_INIT`).
  Animals and drives left on the ground from an earlier visit are lost. With an empty stock, nothing is wiped.
- The memory card is written when the player leaves Chao World, not when moving between areas.

## Where to write

Hero-side stock = `extra_state_table[0]` at `0x801E4BB8`.

| Field | Address |
| --- | --- |
| Item count (s32, 0-10) | `0x801E4C58` |
| Item n kind (s32, n = 0-9) | `0x801E4C08 + 8*n` |

| Kind | Item |
| --- | --- |
| 0-14 | Penguin, seal, otter, rabbit, cheetah, warthog, bear, tiger, gorilla, peacock, parrot, condor, skunk, sheep, raccoon |
| 15-20 | Special: half fish, skeleton dog, bat, dragon, unicorn, phoenix (left out in version 1) |
| 21-24 | Drives: yellow, green, red, purple |

Write the kinds first and the count last. Phase 0 wrote them before Chao World started. Phase 1 writes them later, see below.

## Knowing it saved

`gSaved` turns 1 when the Chao file closes on the card. The main save is written after that, so also wait for `gBusy` to be 0,
then for Dolphin to flush the card file to disk. Only then mark the haul delivered.

## Keeping what is on the floor

**Status: built in phase 1 and unit-tested. Not yet confirmed in the running game.**

The plan was to put leftover floor items back into the journal. That is not needed: the game wipes the slots only if Sonic carries
something at the moment the area starts (`MD_STAGE_INIT`). It makes the new area current after that check, and drops the stock about
1.8 seconds later. So the app writes the stock once the current area is the garden, and the wipe never happens.

- The saved slots are at the Chao module's bss `+ 0x3E80 + 0xCA6C * card slot + 0x6B8`: ten records of `0x14` bytes, kind (s16) first, -1 for free.
- The app hands over at most as many items as there are free slots, because the game does not save an item that has none.
- If a slot holds anything but -1 or a known kind, the address is wrong. Then nothing is handed over and the items stay in the journal.

## Left to check on the Thor

- Leave two items on the floor, save, and arrive with a third. All three should be there exactly once.
- Give an animal and a drive to a chao, leave, and compare its stats after a restart.
