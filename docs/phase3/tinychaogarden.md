# Tiny Chao Garden: how the app runs it

**Status: built in version 0.66. The garden itself, its save and the link were checked on a computer, with the user's own Sonic Advance (USA) and a stand-in for the GameCube's side.
The link with the real SA2B has not been seen yet.**

The Tiny Chao Garden is a program on the Sonic Advance cartridge. The app starts the cartridge in mGBA, skips to that program and never shows the rest. It needs the original USA version,
the same file that the levels use. The numbers are in `tiny` in `profiles/sonicadvance-gba-usa.json`, and `gba/tiny_garden.h` says what each one is.

## Three doors, one save

| Where | How |
| --- | --- |
| Main menu | `TinyActivity`, a process of its own, with sound. Controller or touch |
| In a level | **Tiny garden** on the panel. `libtiny.so` runs beside the level, without sound. The controls stay with the level |
| In the Chao Garden | Dolphin's own Game Boy Advance, in controller port 2, plugged in once Chao World is reached |

All use `tiny-garden.sav` in the app's own folder, and a backup has it too. Only one can have it at a time: whoever opens it holds a lock (`tiny_hold`), and the next one waits a moment for it.
The game's own save function runs whenever a garden closes. In a level that is at the end of the act, on "Back to the level", on leaving and when the app goes to the background,
so always before the Chao Garden opens.

## The link

`garden/patches/dolphin.patch` gives Dolphin's Game Boy Advance the app's file, save and buttons. The game asks for the cartridge code `ASOE` and the garden answers. While they talk, the byte `linked` is set:
on two screens the panel then turns to the tiny garden, on one screen its picture lies in the corner. What to send or take is chosen in SA2B, at the Chao machine in the lobby.

After a transfer the tiny garden saves by itself. No BIOS of the Game Boy Advance is in the app or needed.

## Touch

The garden has a hand and no touch screen. The app finds the hand in the program's list of tasks, by its function, puts it under the finger and presses A.
A drag carries or strokes, and a tap also works on the menu, the shop and the icons of the two small games.

## Checked on a computer

Opening, saving from the garden and from inside a small game, loading again, both small games, leaving through the menu, buying fruit by touch, and a whole exchange both ways
with a stand-in for the GameCube: reading, sending a made-up chao and rings, its arrival, the save and the next start with it.

On an Android emulator, too: the garden from the main menu with two screens, saved on leaving, and then plugged into Dolphin beside a stand-in disc, with its picture on the second screen.

## Save & Exit beside the big garden

The garden's own "Save & Exit" saves and then starts the tiny garden again, so that the link to the big one keeps working. The app counts these exits (`Dolphin.tinyLeft`) and closes the window.
