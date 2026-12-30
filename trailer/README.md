# Trailer

Everything for the videos is made here, from the app's own screens and an own model of the handheld.

1. `trailer/frames.sh` draws the app's menu animation, 60 pictures a second, into `app/build/trailer`.
2. `trailer/thor.py` builds the AYN Thor and films it, with Blender's Python module (`pip install bpy`). Once for the Thor, and once with `PASS=shadow` for the shadow, 480 wide.
3. `trailer/edit.py` puts backdrop, shadow, Thor, title and sound together (`pip install pillow numpy`, and ffmpeg).

`TALL=1` makes `edit.py` cut the upright version for YouTube Shorts. When only the menu's pictures change, `PASS=corners` and the settings at the top of `edit.py` put them on the filmed screen without filming again.

## The long trailer

`trailer/trailer.py` cuts recordings of both screens to the beat. Some fill the picture, others play on the Thor. It needs `opencv-python-headless` and one folder with:

- `top.mp4` and `bottom.mp4`, the recordings, in step
- `music.wav` from `trailer/music.py`
- `st/<shot>/` with one picture each of the Thor with dark screens, from `STILL=... trailer/thor.py`, and once more with `PASS=shadow`
- `opening.mp4` from `edit.py`, with `COUNT=372`, and `sign.png`

The moments, the words and the order stand in `SHOTS`. `trailer/short.py` makes the upright Short from the same folder, with both screens above each other. Give it a folder of its own, because it writes the same part files.

## The trailer for an update

`trailer/update.py` uses the same parts for 45 seconds with straight boxes, as in the app now. `trailer/update.py music <folder>/music.wav` makes the shorter tune.

No pictures, videos or game footage go into the repository.
