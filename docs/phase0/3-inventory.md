# Test 3: add one animal and one crystal to Sonic's inventory

**Status: passed on the AYN Thor on 2026-12-26, app 0.3.** Source as in test 2.

A rabbit (3) and a green drive (22) were written before Chao World started. The count was 2 on arrival, and went to 1 and 0 as the game dropped them,
just before Sonic could move. The user saw both. Not checked yet: a chao's stats after using them and restarting, and the rescue below.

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

Write the kinds first and the count last, after the save is loaded and before Chao World starts.

## Knowing it saved

`gSaved` turns 1 when the Chao file closes on the card. The main save is written after that, so also wait for `gBusy` to be 0,
then for Dolphin to flush the card file to disk. Only then mark the haul delivered.

## Rescuing leftover floor items

Decided: before a delivery, the app puts items left on the floor back into the journal. Not designed in detail or run yet.

- The saved slots are `minimal[10]`, at offset `0x6B8` in `CHAO_GARDEN_INFO` (from source, unverified). Base address: TODO.
- Read them after the save loads and before Sonic arrives with a non-empty stock, because that arrival wipes them.
- With an empty stock the slots are not wiped, so do not journal them then: the items would be duplicated.
- To test: leave two items on the floor, save, arrive with a third, and check that all three end up in the garden exactly once.
  Repeat with the app killed between the read and the garden save.

## Left for phase 1

Give both to a chao, leave, and compare its stats after a restart. Run the rescue test above.
