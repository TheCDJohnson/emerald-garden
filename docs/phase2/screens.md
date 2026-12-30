# Screens, animations and chao stats

**Status: chao stats, animations and Next level from 0.14 confirmed on the AYN Thor on 2026-12-26. The new look, level select, naming and
music are from 0.15 and 0.16 and not yet tested there.**

## Home screen

- **Random level** starts a random act that is still on the knockout list (`knockedOut` in the journal). An empty list begins anew at the next pick. Until the first act is cleared it is called **Play** and starts Emerald Hill Act 1.
- **Level select** shows the acts in the profile of the added game, by zone. Cleared acts can be played, the others are greyed out with a lock.
  A chosen act counts as played for the random choice. The journal keeps the cleared acts. One from before 0.15 has no such list, so there the
  last cleared act counts, and those of the last 30 played that were not left with an attempt unfinished.
- **Chao Garden** needs only the disc.
- **Settings** opens on six groups with large icons (Games, General, Graphics, Input, Help, About). They hold the game files, the backup (`Backup.kt`), the picture, the garden graphics and the reports.

The second screen shows `ChaoScreen` as long as `HomeActivity` is visible.

The app keeps one Sonic game for now. The list has a heading per game, ready for more.

## Look and music

Everything leans by the same angle, `Slab.SLANT`, whatever its height: panels, buttons, item slots, the prize window, the stripes and the outline
of what a gamepad selects. `SlantLayout` follows `Slab.SLANT`, which is 0 since 0.56, so it lays out a plain column.

Straight slabs (they leaned until 0.55), drifting stripes, bands that sweep over the screen, and pieces that fly in and bounce, in the spirit of Sonic Mania. Everything is
drawn by the app (`Ui.kt`, `Motion.kt`), and nothing comes from a game. The backdrop stands still during a garden visit, to leave the device to
Dolphin. The menu tune is original too. `tools/music/menu.py` computes it from notes in the script.

## Item icons

The 21 animals, the crystals, the stamina heart and everything from the prize machine are pixel pictures in one file,
`app/src/main/resources/sprites.txt`. `Sprite.kt` draws them and `ItemArt.kt` finds the one for an item. The animals have full bodies, on two legs or four, heads of one
size and pixels of one size. All of them are original: `tools/sprites` builds each from simple solid shapes, lights it and turns it into pixels. The
ring and the emblem are signs in `pictures.txt`: bold flat shapes with a white edge, drawn by `Picture.kt`. A character has the first letter of the
name on a colored tile, not a face. The emblem is a sprout on an emerald, also as `sprout.xml`. Nothing is traced or taken from a game. Pictures of
all of them are `animals.png` and `items.png` in `app/build/screens` after the tests. The game shows both mushrooms alike. Here the better one sparkles.
Plain eggs are plain, shiny ones have sparkles on them, and silver, gold and gem eggs also have some around them.

## Level

- `SlotChange` compares the slots before and after. Every item has a serial number within its act, so two rabbits are not the same item.
- A new drop falls from the top edge of the screen into its slot in 0.45 seconds.
- An item that had to make room sinks and fades. After a death, the items that were not safe scatter.
- A checkpoint sends out a ring on the track, and the slots it made safe flash. The marker on the track glides.
- With animations turned off in Android's settings, everything just changes.

## Garden

The second screen shows one chao: its name, five stats with grade, level and points, ten squares for the way to the next level, and in yellow what this visit added. While a chao takes something, both screens follow it ten times a second: what it wins is green and what it loses dark red, for two seconds, before it takes the character's color (`StatChange`). It turns to the
chao Sonic picks up. The arrows turn to the others. Eggs are left out.

Under the name is its life as a bar (0.35), and **Life** turns the five stats into its happiness, needs, side and form. The row below shows what the
gardens still hold of the things the app brings: animals, crystals, fruit and seeds. What came in, the special items and the rings are in the visit details.

- **Next level** saves and starts a random level. Before Chao World has loaded it is called **Skip**.
- **Save and quit** saves and goes to the home screen. The teleporter does what the visit was started for.
- While the garden loads, the panel is locked. `VK_ERROR_DEVICE_LOST` came up once there on the Thor (0.36), after a change of character. The cause is not known. Before Chao World the garden now opens again, once. In Chao World the panel asks the player to save and quit.
- **Settings** has the graphics, the character, the jukebox, the chao settings, the screen swap, and the visit details with the speed, the events and the report. See
  [garden settings](garden-settings.md).

### Where the stats are

Read twice a second, between two frames. Values are in `profiles/sa2b-gamecube-usa.json` under `chao`.

| What | Where |
| --- | --- |
| Record of chao *n* | Chao module's data + `0x3E80` + `0xCA6C` for a card in slot B + `0xA64` + *n* x `0x800`, 24 places |
| Name | `0x12`, 7 letters in the game's own order |
| Way to the next level, grade, level | `0x20`, `0x28`, `0x30`, one byte per stat |
| Points | `0x38`, two bytes per stat |
| Kind | `0x80`: 0 is an empty place, 1 an egg |
| Garden | `0x81`: 1 neutral, 2 hero, 3 dark |

The stats are in the order swim, fly, run, power, stamina. To find the chao in Sonic's hands, the app follows `0x801E7728`, `+0x94`,
`+0x34` and `+0x5C`, and compares the end with the 24 records. If a record holds something impossible, such as level 200, the app shows no
stats and notes it in the report.

### Age and evolving

**Built in 0.35, not yet seen in the real game.** From the decompilation (`AL_ParameterControl`, `AL_CalcParameter`, `AL_CalcIntentionScore_Mayu`,
`AL_DecideEvolutionType`), under `life` in the profile, `UNVERIFIED`.

- The game counts time only in the three gardens, and only for the chao in the garden the player is in. Nothing counts in the lobby, the kindergarten,
  a race, or while the app is closed. The count is part of the save.
- Each time a chao gets one older, a child grows a little. At `evolveAt` it makes its cocoon, once it stands still on the ground. Fruit and animals add growth too.
- An adult loses more of its longest life each time, and makes its last cocoon when none is left. Chaos chao never do.
- 60 of these are one year. Players measured about three hours for a year. The app measures it anew in each visit and notes it in the report as "Chao time".
- The numbers the game goes by are read from its own `ChaoGlobal`. If they make no sense, the app shows no life bar.

### Names

**Name** shows while Sonic holds a chao and opens a page of letters. The app writes the seven letters between two frames, after checking that the
same chao is still in that place, as the game's own fortune teller does. The game saves them with the garden, in the app's copy of the save.
Nothing else of a chao is ever written.

## Garden camera

SA2B only turns its garden camera with L and R, and ignores the right stick. The app reads the stick itself (`GardenCamera.kt`). The camera
follows a goal beside Sonic, and each frame the game keeps the goal's direction and sets its distance and height again. The app turns the
direction, and to tilt it changes distance and height together. The game still does the moving, the walls and the water. The first turn writes
the game's own distance and height to the garden results, and numbers that cannot be right switch it off.

It works in the lobby and the three gardens, and each area begins with the game's own view. Speeds and limits are under `gardenCamera` in
`config/haul.json`. The addresses are UNVERIFIED, from source, under `camera` in the profile.

## Tests

`ScreensTest` draws every page at 1240 x 1080, 1280 x 960 and 1920 x 1080 and fails if a word is cut off, something is past the edge, or a
button is smaller than 48 dp. The pictures are in `app/build/screens`. It uses Robolectric, so it does not show the Thor's own fonts or speed.

## To check on the Thor

- [ ] The right stick turns the garden camera all the way round, right looks right and up looks up.
- [ ] The life bar moves, and "Chao time" in the report is near 3 minutes for one older.
- [ ] A chao at the end of its child part evolves into the form its Life page named.
- [ ] The row of unused items loses one when a chao takes it.
- [ ] A new name shows in the garden, the kindergarten and after the next start.
- [ ] The menus move smoothly, and the music loops without a gap.
- [ ] A boss act clears after the boss, Sky Chase drops items, and Death Egg ends in a cleared level.
- [x] Names, levels and points match the game's own.
- [x] Picking up a chao turns the page to it, and giving it an animal shows a yellow number.
- [x] Next level saves the garden and then starts a level.
- [ ] Drops land smoothly, and the game keeps its speed.

## Our own windows over the garden

`GardenGlass` lies over the garden's picture, a little see-through and in the color of the character. The game's own windows are not drawn over, they never show:

- **Stats of a chao**, in hand or while it takes what Sonic gives it: `HeldBox` keeps the game's box beside the picture, on one screen and on two.
- **What B does**, at the top right: `ActionPrompt` empties the game's list of actions, so that the game finds no word and draws nothing, and shows the game's own word on our strip.
  It puts the list back outside the garden.
- **Pause**: when the game would open its menu (`GardenGuide.mayPause`), the app stops Dolphin instead and shows its own. In a race, "Leave the race" goes through the game's own menu under the last picture of the garden.
- **Saving**: the last picture of the garden stays, with our window on it, until the game has written its files. If the game does not finish, the picture goes away so the player can see what it asks.
