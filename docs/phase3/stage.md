# The 2.5D look

An experiment, off until the player turns it on: "2.5D graphics" in the settings, and under Options during a level. It works the
same way in Sonic 1, 2 and 3, in 16:9 and 4:3, at 60 and 120 fps. **Built for version 0.34, and not yet seen on a device.**

| Option | What it does |
| --- | --- |
| Background blur | The far background goes out of focus, softly or strongly. The level and Sonic stay sharp |
| Depth | The edges of the level run back into the picture, so ground shows its top and platforms show their sides |
| Shadows | Sprites and the level throw soft shadows on what is behind them |
| Lighting | Light from the upper left on the edges, and a glow around rings. Until 0.62 everything yellow glowed, also springs and text |

## How it works

1. The core gives each picture as three layers: background, level and sprites (`genesis/smooth.c`, `layers_frame`). A test checks that
   they add up to exactly the console's picture. The core also marks what in the level nobody can stand on, such as trees, so
   those get little depth.
2. The graphics chip puts the layers behind each other (`app/src/main/cpp/stage.c`, OpenGL ES 3).
3. Everything the player can touch keeps its exact place, and the game does not know about any of it. The score and rings in the corner stay as they are.

Title cards and anything the app does not understand show as the normal picture. If the device cannot do it, the normal picture
stays and the level report says why, in the line "2.5D look".

## Checked so far

On the computer, with a software OpenGL and the user's own Sonic 1 and Sonic 3 files: Green Hill 1, Labyrinth 2, Marble 1 and Star Light 1,
and five Sonic 3 zones had layers in every frame of play. Sonic 2 uses the same code, and has not been looked at. Speed and
heat need the device.
