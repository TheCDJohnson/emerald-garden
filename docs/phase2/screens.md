# Screens, animations and chao stats

**Status: built in 0.14, not yet tested on the AYN Thor.** The chao addresses are UNVERIFIED: they come from reading source code.

## Home screen

- **Random level** starts a random act. Until the first act is cleared it is called **Play** and starts Emerald Hill Act 1.
- **Pick a level** lists the acts in the profile of the added game, by zone. It opens once Emerald Hill Act 1 is cleared, because the
  very first playthrough has its fixed level. A picked act counts as played for the random choice.
- **Chao Garden** needs only the disc.
- **Files and settings** holds the game files, the picture, the garden graphics and the reports.

The app keeps one Sonic game for now. The list has a heading per game, ready for more.

## Level

- `SlotChange` compares the slots before and after. Every item has a serial number within its act, so two rabbits are not the same item.
- A new drop falls from the top edge of the screen into its slot in 0.45 seconds.
- An item that had to make room sinks and fades. After a death, the items that were not safe scatter.
- A checkpoint sends out a ring on the track, and the slots it made safe flash. The marker on the track glides.
- With animations turned off in Android's settings, everything just changes.

## Garden

The second screen shows one chao: its name, five stats with grade, level and points, and in green what this visit added. It turns to the
chao Sonic picks up. The arrows turn to the others. Eggs are left out.

- **Next level** saves and starts a random level. Before Chao World has loaded it is called **Skip garden**.
- **Save and quit** saves and goes to the home screen. The teleporter does what the visit was started for.
- **More** has the speed, the events and the report.

### Where the stats are

Read twice a second, between two frames, and never written. Values are in `profiles/sa2b-gamecube-usa.json` under `chao`.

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

## Tests

`ScreensTest` draws every page at 1240 x 1080, 1280 x 960 and 1920 x 1080 and fails if a word is cut off, something is past the edge, or a
button is smaller than 48 dp. The pictures are in `app/build/screens`. It uses Robolectric, so it does not show the Thor's own fonts or speed.

## To check on the Thor

- [ ] Names, levels and points match the game's own.
- [ ] Picking up a chao turns the page to it, and giving it an animal shows a green number.
- [ ] Next level saves the garden and then starts a level.
- [ ] Drops land smoothly, and the game keeps its speed.
