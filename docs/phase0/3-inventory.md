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
1.8 seconds later. So the app writes the stock once the current area is a garden, and the wipe never happens. The order is the same for all three
gardens and when Sonic comes from the lobby. Only the first garden of a visit gets the items.

- The saved slots are at the Chao module's bss `+ 0x3E80 + 0xCA6C * card slot + 0x6B8`: ten records of `0x14` bytes, kind (s16) first, -1 for free.
- The app hands over at most as many items as there are slots, because the game does not save an item that has none.
- When too few are free, the app empties slots first and puts those items back into its journal for the next visit. It does that as the area
  becomes current, before the garden's objects are made. An item that is in the garden already keeps its slot. Slots without a garden, which the game would clear, go first.
- The stock is per side. Characters with an odd number (Shadow, Eggman, Rouge, and Metal Sonic and Chaos in their place) use `extra_state_table[1]`, `0xB4` further on.
- If a slot holds anything but -1 or a known kind, the address is wrong. Then nothing is handed over and the items stay in the journal.

## What is left on the floor when the player goes

**Status: from source and unit-tested. Not yet confirmed in the running game.**

A place in the save needs three things: a kind, a garden and a position. The kind is written as the item appears. The garden and the
position are written by `AL_PackageGardenItems`, on every change of area and in the pause step (17). An item without a garden is
thrown away by `AL_RestoreGardenItemCategory` on the next visit. Two things went wrong:

- Up to 0.66, **Save and quit** went from play (16) straight to the save step (29), so the game never noted what came onto the floor in that visit.
  Now it goes to the pause step first and on when `SaveUpdated` is 1. It also lets the game drop the animals first.
- The game itself looks only at as many places of its list (`WorldEntryList`) as there are things in it, and the list has gaps after a fruit
  is eaten or a chao puts on a hat. Things at the end are missed. `GardenFloor.kt` notes those, during play and in the pause step.

The limits stay the game's own: 40 fruits, 12 seeds and 24 hats in all gardens together, and a fruit goes bad after nine notes.

## Rings

**Status: from source and unit-tested. Not yet confirmed in the running game.**

The black market takes from the game's total of rings from all stages: `sa2GameState + 0x9C` = `0x801CC204` (s32, at most 9,999,999).
Stages add to the same number. It is loaded with the main save and written back with it. The app adds the waiting rings once, in the
lobby, because the player can go to the black market before any garden. If the number there is not between 0 and the maximum, the app adds nothing and keeps the rings.

Rings are in the main save and floor items in the Chao save, and the game writes the Chao save first. So the journal checks the two files
separately. The kindergarten can save the Chao file in the middle of a visit, so the garden file is noted again when the items are handed over. With a `.raw` card there is only one file: a crash in the moment between the two writes could then lose that visit's rings.

The Tiny Chao Garden spends from the same total. Outside a visit the journal notes that as fewer waiting rings, even fewer than none, and the next visit takes
them out in the lobby. During a visit `RingPurse` compares both gardens once per field and passes each change on.

## Left to check on the Thor

- Note the ring total before a visit, bring rings, and buy something. The total should be right after a restart too.

- Leave two items on the floor, save, and arrive with a third. All three should be there exactly once.
- Give an animal and a drive to a chao, leave, and compare its stats after a restart.

## Special items (fruit, seeds, hats and eggs)

**Status: from source, unit-tested against a stand-in, not yet confirmed in the running game.** Numbers are in `profiles/sa2b-gamecube-usa.json` under `bought`.

- The black market puts what the player buys on a list of up to 5 things, each a category and a number. The game loads the list with the
  Chao save before it opens an area and saves it with the Chao save.
- As a garden starts, the game notes how long the list is. Once Sonic's animals are out, it drops that many bought things at his feet, last first.
- The app adds its items to the end of the list at the moment it hands over the animals. If that were too late for this visit, the
  game keeps them on its own list and drops them the next time, so nothing is lost.
- **Room:** the garden saves 40 fruits, 12 seeds and 24 hats on the floor. What finds no place is not saved, so the app gives only what fits.
- **Eggs** need a free place among 24 chao, minus 7 for each of the Hero and Dark gardens that is not open yet. These are the black market's own rules.
  With 8 chao in the garden, the game keeps the egg on its list until there is room.
- Prices, and which things the market sells, come from
  [Chao Island](https://chao-island.com/info-center/kindergarten/black-market.html). The game's numbers come from the names in the decompilation.
- Gold, silver and jewel eggs were sold only by the Dreamcast version's online market.
