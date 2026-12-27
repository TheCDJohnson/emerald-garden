# 120 pictures a second

**Status: built in version 0.25. The drawing is tested with a real Sonic 3 file on a computer. The timing on a 120 Hz screen has not been seen yet.**

`genesis/smooth.c` is built into BlastEm. It notes where both layers and all sprites are in every picture. At the last line it draws the scene once
more with everything moved half of the way back. The game does not know about it, so its speed, sound and controls stay the same.

- **Check:** it also draws the console's own picture and compares. More than 700 different pixels of 71,680, a cut, a window or shadows: no picture in between.
- **Layers:** a line is compared with the line that showed the same part of the layer before, so backgrounds with many speeds work.
- **Sprites:** found again by looks and place. Parts of a figure that changed its looks move together.
- **Showing them:** `frontend.c` keeps a short line of pictures, and a thread that wakes with the screen takes one each time. The picture comes about one
  or two turns of the screen later than at 60, 8 to 17 ms.

Measured with every second picture left out and drawn from its neighbors instead (Sonic 3, four acts): 7,800 to 13,600 wrong pixels, against 17,800 to 36,400 when
the picture before is repeated. Most of the rest is one pixel of rounding and new poses. In all 12 acts no picture failed the check in 9 seconds of play.

`tools/test-wide.sh` compares pictures in between with the true ones on made-up 16:9 levels. The level report counts them on the device.
