# The 16:9 picture

**Status: from source code, unit-tested on made-up data. Not yet seen with a real game.**

## Sonic 2

`genesis/wide.c` is built into BlastEm. When the console finishes a line, it copies those 320 pixels to the middle of a 400 pixel line and
draws the rest:

- **Level:** from the map in RAM (layout `0x8000`, chunks `0x0000`, blocks `0x9000`). Video memory holds only 16 pixels beyond the console's screen.
- **Background:** from video memory. Metropolis, Chemical Plant, Aquatic Ruin, Hill Top, Sky Chase, Wing Fortress and Death Egg draw their background a
  column at a time, so there it comes from the map wherever the line follows one of the background cameras.
- **Sprites:** from the sprite table, without the console's limit per line.

At the start of a level there is nothing to the left, so the extra width moves to the right side. 400 x 224 fills 16:9 with square pixels.

The game itself leaves out what is off its own screen. `WidePicture.kt` changes a copy of the game in the app's cache: how far out it draws
objects and rings, that it keeps all bits of a sprite's place, and where the score goes. The places are found by patterns in
`profiles/sonic2-genesis-rev0*.json`. If one is missing, the app plays the unchanged file at 4:3, and the level results say why.

Known limits: enemies count as on screen up to 40 pixels sooner, so they can wake up a little earlier. The console's limit of sprites per
line still applies in the middle. Objects wider than 128 pixels appear a little late at the sides. The water surface is not drawn at the sides.

`tools/test-wide.sh` compares every pixel at the sides with a second, plain drawing of the same made-up scene.

## Sonic 3

**Status: all 12 acts drawn with the user's own file on a computer, the first 5 to 18 seconds of each. Not yet seen on the device.**

- **Map:** a table of rows at `0x8000` leads to the chunks. The mask at `0xEEAE` says how many rows there are.
- **Background:** the game scrolls it in many bands and keeps no camera for them. `wide.c` finds each line of the picture in the background's map by
  comparing it with video memory. Where the map ends or is empty (IceCap's opening), what is in video memory repeats, as on the console.
- **Objects:** they are drawn up to 40 pixels past the console's screen, or 80 at the start of a level.
- **The app's own code** goes to `0x5D000`, which is unused in the game. After the end of the file comes the save chip.

## Sonic 1

**Status: the first seconds of its acts drawn with the user's own file on a computer. Not yet seen on the device.**

- **Map:** pieces of 256 x 256 pixels, counted from 1, 8 rows of 64 at `0xA400`, each followed by a row for the background (`bigChunks`).
- **Background:** looked up line by line in its map, as in Sonic 3. The game keeps no width for that map, so the app takes the last piece in use.
- **Changed in the copy:** how far out objects are drawn, that all bits of a sprite's place are kept, where the score goes, and the place of Star Light's big pylon. Rings are ordinary objects here.

## Chao Garden

The code "16:9 Widescreen" from Dolphin's own list for this game. Its addresses are in the camera, menu and visibility code of the decompilation.
The app writes it to Dolphin's settings for the game as a Gecko code and sets the picture to 16:9. Since 0.42 it asks for exactly 16:9. Dolphin's own
wide setting keeps the border a television had at the sides, so the picture was 1.64 to 1 on the Thor.
