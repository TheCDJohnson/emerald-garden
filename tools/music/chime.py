#!/usr/bin/env python3
"""Makes the sound for a game that was added: an original, short run of three bright bells. Needs numpy and ffmpeg.

    tools/music/chime.py app/src/main/res/raw/chime.ogg
"""
import subprocess, sys
import numpy as np

RATE = 44100
t = np.arange(int(0.9 * RATE)) / RATE
out = np.zeros((2, len(t)))


def bell(hz, start, gain, fall, pan):
    s = np.clip(t - start, 0, None)
    x = np.sin(2 * np.pi * hz * s + 1.1 * np.exp(-s * 16) * np.sin(2 * np.pi * hz * 3 * s))
    x += 0.28 * np.exp(-s * 5) * np.sin(2 * np.pi * hz * 2.003 * s) + 0.12 * np.exp(-s * 9) * np.sin(2 * np.pi * hz * 4.01 * s)
    x *= gain * np.exp(-s * fall) * np.minimum(1, s / 0.002) * (t >= start)
    out[0] += x * np.cos((pan + 1) * np.pi / 4)
    out[1] += x * np.sin((pan + 1) * np.pi / 4)


# F sharp, A, D: the last one rings.
bell(1479.98, 0.00, 0.55, 20, -0.35)
bell(1760.00, 0.06, 0.60, 18, 0.35)
bell(2349.32, 0.12, 0.75, 6.5, 0.0)
bell(2356.00, 0.12, 0.25, 7.5, 0.6)
out *= np.clip((0.9 - t) / 0.12, 0, 1)
out *= 0.7 / np.abs(out).max()
subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "2", "-i", "-", "-c:a", "libvorbis", "-q:a", "5", "-map_metadata", "-1", sys.argv[1]],
    input=out.T.astype("<f4").tobytes(), check=True)
