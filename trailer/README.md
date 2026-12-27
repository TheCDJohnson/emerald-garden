# Trailer

Everything for the videos is made here, from the app's own screens and an own model of the handheld.

1. `trailer/frames.sh` draws the app's menu animation, 60 pictures a second, into `app/build/trailer`.
2. `trailer/thor.py` builds the AYN Thor and films it, with Blender's Python module (`pip install bpy`). Once for the Thor, and once with `PASS=shadow` for the shadow, 480 wide.
3. `trailer/edit.py` puts backdrop, shadow, Thor, title and sound together (`pip install pillow numpy`, and ffmpeg).

`TALL=1` makes `edit.py` cut the upright version for YouTube Shorts. When only the menu's pictures change, `PASS=corners` and the settings at the top of `edit.py` put them on the filmed screen without filming again.

No pictures, videos or game footage go into the repository.
