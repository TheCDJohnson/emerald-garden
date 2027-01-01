# Tiny Chao Garden: how the app runs it

**Status: built in version 0.66. The garden itself, its save and the link were checked on a computer, with the user's own Sonic Advance (USA) and a stand-in for the GameCube's side.
A user has moved a chao with the real SA2B since. It took a tap on the tiny garden, see "No tap needed".**

The Tiny Chao Garden is a program on the Sonic Advance cartridge. The app starts the cartridge in mGBA, skips to that program and never shows the rest. It needs the original USA version,
the same file that the levels use. The numbers are in `tiny` in `profiles/sonicadvance-gba-usa.json`, and `gba/tiny_garden.h` says what each one is.

## Two doors, one save

| Where | How |
| --- | --- |
| Main menu | `TinyActivity`, a process of its own, with sound. Controller or touch |
| In the Chao Garden | Dolphin's own Game Boy Advance, in controller port 2, plugged in once Chao World is reached |

All use `tiny-garden.sav` in the app's own folder, and a backup has it too. Only one can have it at a time: whoever opens it holds a lock (`tiny_hold`), and the next one waits a moment for it.
The game's own save function runs whenever a garden closes, so always before the Chao Garden opens. Until 0.71 a level had a door too.

## The link

`garden/patches/dolphin.patch` gives Dolphin's Game Boy Advance the app's file, save and buttons. The game asks for the cartridge code `ASOE` and the garden answers. While they talk, the byte `linked` is set:
on two screens the panel then turns to the tiny garden, on one screen its picture lies in the corner. What to send or take is chosen in SA2B, at the Chao machine in the lobby.

After a transfer the tiny garden saves by itself. No BIOS of the Game Boy Advance is in the app or needed.

### No tap needed

The cartridge expects somebody with the Game Boy Advance in hand. After about a minute and a half without a button the chao says "Take a break! I'll wait for you!", and from then on the garden
takes no new connection until A is pressed. A user's recording showed just that: "Take a break!" stayed up at the Chao machine until a tap. It takes none either while "Communication error!" waits for A (after an exchange that broke off), while its menu is open, or in one of its two small games.
Until 0.76 a tap on the picture was the only way on. `tiny_answer` now does it: A for the chao, A for the message, when the Chao Garden tries again or after 4 seconds, B for the menu, and a small game that nobody has touched
for a second is left, with the garden saved. It only does so while the big garden is calling. The app also no longer saves in the middle of an exchange, which could break one off.

Checked on a computer in each of these: before, no connection; now a chao goes both ways without a touch.

Different on purpose: with "Entry into the Chao Stadium" on the tiny garden, SA2B itself asks which buttons are held there. The app presses nothing for the player at that sign.

## As large as the screen

The console's picture is 240 x 160: 174 x 160 of garden and a page with the numbers beside it. From the main menu the app draws it again from the console's own memory (`gba/tiny_view.c`),
in dots of whole screen pixels wherever that fits, and never stretched. `tiny_in_garden` tells the garden from its two games.

| Screen | What it shows |
| --- | --- |
| Two screens | The garden alone fills the first one, 16:9 or 4:3. The second one has the page alone, with a title and "Save and quit" |
| One screen | Garden and page side by side, 16:9 or 4:3 |

The garden has nothing beyond its edges. The land around it is our own drawing, made by `tools/tiny/scenery.py` out of circles and waves. It only names places in the garden's palette, so it always has the garden's colors.
It ends in `gba/tiny_scenery.h`. The shop slides in from the edge of the screen, so the garden moves over while it is open, and the menu stands in the middle.
On a screen of its own the garden has the two icons in the middle: `tiny_icons` writes the place of the game's own two objects, so the hand opens the games there, and the garden's tree in that place becomes lawn.

The page on the second screen keeps the game's own letters, bars and spinning ring, each at another place. The title is ours, in the letters that the game has for names.

Around the two games their own background goes on: the plain yellow of one, and the squares of the other. Which one it is shows at the edge of the picture: yellow when at least three quarters of
it have one color. Until 0.91 all of it had to, and each card that flew over the edge made the sides flash for about four pictures. Checked with both games on a computer: none of about 1500 pictures flashes now, where 9 throws did before.
The page on the second screen stays as it was while a game runs. It no longer fades to white with the garden, which left it almost blank until the player came back.

Beside the big garden the tiny one still shows the console's own picture.

## Touch

The garden has a hand and no touch screen. The app finds the hand in the program's list of tasks, by its function, puts it under the finger and presses A.
A drag carries or strokes, and a tap also works on the menu, the shop and the icons of the two small games.

## Rings

The garden's count is at `0x030046B4` (s32). The page, the shop, both small games and the save all use it, and the page has room for 99,999. Found by comparing the memory
with the page and checked by writing to it: the page follows, the shop takes from it and sells nothing without enough, a small game adds to it, and the save keeps it.

The app has one purse for everything, so it never trusts the count in the garden's save. After each start it writes the total there (`tiny_rings`), then counts what the player wins
and spends and notes it in the journal. The first time, the rings that were in the save join the total.

A chao goes over the cable together with the ring count. The garden sells nothing while it is linked, so whatever the exchange does to its count is undone.
What the big garden does with the number it gets is **not confirmed**. If its total grows by exactly the tiny garden's rings within half a minute of a link, the app takes that back,
because these are the same rings, and writes a line in the log.

## Checked on a computer

The larger picture is the same as the console's own wherever both show the garden, compared dot by dot over about 1000 pictures.

Opening, saving from the garden and from inside a small game, loading again, both small games, leaving through the menu, buying fruit by touch, and a whole exchange both ways
with a stand-in for the GameCube: reading, sending a made-up chao and rings, its arrival, the save and the next start with it.

On an Android emulator, too: the garden from the main menu with two screens, saved on leaving, and then plugged into Dolphin beside a stand-in disc, with its picture on the second screen.

## A button held while it opens

Before 0.83 a button held while the garden opened, or a save with Sonic Advance's own settings in it, let the cartridge run into its title. That starts a transfer for each line of the
picture (DMA 0), which moves the background and went on under the garden: the page stood too far left or fell into stripes. Now the app holds all buttons back until the garden is
there, and stops these transfers. Checked with five sets of held buttons and two saves.

## Save & Exit beside the big garden

The garden's own "Save & Exit" saves and then starts the tiny garden again, so that the link to the big one keeps working. The app counts these exits (`Dolphin.tinyLeft`) and closes the window.
