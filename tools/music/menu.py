#!/usr/bin/env python3
"""Makes the menu music: an original, relaxed funk tune, all of it computed here. Needs numpy and ffmpeg.

    tools/music/menu.py app/src/main/res/raw/menu.ogg

Everything is added in a circle: a note or an echo that rings past the end goes on at the beginning, so the loop has no seam.
"""
import subprocess, sys
import numpy as np

RATE = 44100
BPM = 100
BARS = 32
STEP = 60 / BPM / 4           # a sixteenth
SWING = 0.16                  # how late every second sixteenth is, in sixteenths
N = int(round(BARS * 16 * STEP * RATE))
rng = np.random.default_rng(7)
dry, wet = np.zeros((2, N)), np.zeros((2, N))
NOTES = {n: i for i, n in enumerate("C Db D Eb E F Gb G Ab A Bb B".split())}


def pitch(name): return NOTES[name[:-1]] + 12 * (int(name[-1]) + 1)
def hz(note): return 440 * 2 ** ((note - 69) / 12)
def when(step): return (step + (SWING if int(step) % 2 else 0)) * STEP


def add(sound, step, gain, pan=0.0, echo=0.2):
    at = int(when(step) * RATE) + np.arange(len(sound))
    left, right = np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)
    for bus, much in ((dry, 1.0), (wet, echo)):
        np.add.at(bus[0], at % N, sound * gain * left * much)
        np.add.at(bus[1], at % N, sound * gain * right * much)


def time(seconds): return np.arange(int(seconds * RATE)) / RATE
def shape(t, length, attack=0.004, release=0.06):
    return np.minimum(1, t / attack) * np.clip((length + release - t) / release, 0, 1)


def low(x, cut):
    """A smooth low-pass, done on the spectrum."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    return np.fft.irfft(np.fft.rfft(x) / np.sqrt(1 + (f / cut) ** 6), len(x))


def piano(note, length, hard=0.7):
    """An electric piano: a sine bent by a second one, and a short bell at the start."""
    t, f = time(length + 0.25), hz(note)
    body = np.sin(2 * np.pi * f * t + (0.5 + 1.3 * hard) * np.exp(-t * 3.2) * np.sin(2 * np.pi * f * t))
    bell = 0.22 * hard * np.exp(-t * 14) * np.sin(2 * np.pi * f * 7 * t)
    wobble = 1 + 0.12 * np.sin(2 * np.pi * 4.6 * t)
    return (body + bell) * np.exp(-t * 1.5) * wobble * shape(t, length, 0.003, 0.2)


def bass(note, length, slap=False):
    t, f = time(length + 0.05), hz(note)
    x = sum(np.sin(2 * np.pi * f * k * t) / k * np.exp(-t * (1.2 + k * (1.1 if slap else 2.4))) for k in range(1, 12 if slap else 7))
    return np.tanh(1.5 * x) * shape(t, length, 0.003, 0.04)


def lead(note, length, slide=0):
    """A soft, reedy voice that starts to waver when a note is held."""
    t = time(length + 0.1)
    waver = 0.011 * np.clip((t - 0.22) * 4, 0, 1) * np.sin(2 * np.pi * 5.4 * t)
    f = hz(note) * 2 ** (slide / 12 * np.exp(-t * 32)) * (1 + waver)
    p = 2 * np.pi * np.cumsum(f) / RATE
    x = sum(a * np.sin(k * p) for k, a in ((1, 1.0), (2, 0.42), (3, 0.34), (4, 0.12), (5, 0.10)))
    return x * shape(t, length, 0.022, 0.09) * (0.8 + 0.2 * np.exp(-t * 4))


def bell(note, length):
    t, f = time(1.4), hz(note)
    return np.exp(-t * 4.2) * (np.sin(2 * np.pi * f * t) + 0.3 * np.exp(-t * 9) * np.sin(2 * np.pi * f * 4 * t))


def strings(note, length):
    t = time(length + 0.7)
    x = sum(np.sin(2 * np.pi * hz(note + d) * k * t + k) / k ** 1.5 for d in (-0.07, 0.0, 0.08) for k in range(1, 7))
    return x * np.minimum(1, t / 0.5) * np.clip((length + 0.7 - t) / 0.7, 0, 1)


def pluck(notes, length):
    """A muted guitar chop with a quick wah."""
    t = time(length + 0.03)
    x = sum(np.sign(np.sin(2 * np.pi * hz(n) * t)) * 0.3 + np.sin(2 * np.pi * hz(n) * t) for n in notes)
    return (low(x, 1500) - low(x, 420)) * np.exp(-t * 26) * shape(t, length, 0.002, 0.02)


def noise(seconds, below, above):
    x = rng.standard_normal(int(seconds * RATE))
    return low(x, below) - low(x, above)


t = time(0.34)
KICK = np.sin(2 * np.pi * (48 * t + 5.5 * (1 - np.exp(-t * 34)))) * np.exp(-t * 11) + 0.25 * np.exp(-t * 300)
t = time(0.24)
SNARE = 0.6 * noise(0.24, 9000, 1100) * np.exp(-t * 20) + 0.7 * np.sin(2 * np.pi * 192 * t) * np.exp(-t * 28)
t = time(0.05)
HAT = noise(0.05, 16000, 7000) * np.exp(-t * 95)
t = time(0.26)
OPEN = noise(0.26, 16000, 6500) * np.exp(-t * 15)
t = time(0.07)
SHAKE = noise(0.07, 12000, 5000) * np.minimum(1, t / 0.02) * np.exp(-t * 45)
t = time(0.16)
CLAP = noise(0.16, 5200, 900) * (np.exp(-t * 32) + 0.6 * np.exp(-((t - 0.012) / 0.003) ** 2) + 0.6 * np.exp(-((t - 0.024) / 0.003) ** 2))
t = time(1.6)
CRASH = noise(1.6, 15000, 3500) * np.exp(-t * 3)

# Root of the bass, and the piano's hand above it. A bar can hold two chords.
A = [[("Eb2", "G3 Bb3 D4 F4")], [("Ab1", "Gb3 C4 F4"), ("G2", "F3 B3 Eb4")], [("C2", "Eb3 G3 Bb3 D4")], [("Bb1", "Db4 F4 Ab4 C4"), ("Eb2", "Db4 G3 C4")],
     [("Ab1", "G3 C4 Eb4 Bb3")], [("Db2", "F3 B3 Eb4 Bb3")], [("F2", "Eb3 Ab3 C4 G4")], [("Bb1", "Eb4 Ab3 C4 G4"), ("Bb1", "D4 Ab3 C4 G4")]]
B = [[("Cb2", "Eb4 Bb3 Db4 Gb3")], [("Bb1", "Db4 F4 Ab3")], [("Ab1", "B3 Eb4 Gb4 Bb3")], [("Db2", "F4 B3 Eb4 Bb3")],
     [("Gb1", "Bb3 F4 Db4 Ab3")], [("F2", "Eb4 Ab3 B3"), ("Bb1", "D4 Ab3 Gb4")], [("Eb2", "G3 Bb3 D4 F4")], [("Bb1", "Eb4 Ab3 C4 G4"), ("Bb1", "D4 Ab3 C4 F4")]]
FORM = A + A + B + A
NOTES["Cb"] = NOTES["B"] - 12

# The tune: bar within its part, sixteenth, length in sixteenths, note, and where it slides in from.
TUNE_A = [(0, 2, 2, "Bb4"), (0, 4, 1, "D5"), (0, 5, 5, "F5", -1), (0, 11, 1, "Eb5"), (0, 12, 3, "D5"), (1, 0, 3, "C5"), (1, 3, 5, "Eb5", -1), (1, 10, 2, "B4"), (1, 12, 4, "D5"),
          (2, 2, 2, "G4"), (2, 4, 2, "Bb4"), (2, 6, 1, "C5"), (2, 7, 6, "D5", -1), (3, 0, 2, "C5"), (3, 2, 2, "Ab4"), (3, 5, 3, "F4"), (3, 10, 2, "G4"), (3, 12, 4, "Bb4"),
          (4, 0, 6, "C5", -1), (4, 7, 1, "Bb4"), (4, 8, 2, "C5"), (4, 10, 6, "Eb5"), (5, 2, 2, "F5"), (5, 4, 2, "Eb5"), (5, 6, 2, "B4"), (5, 9, 5, "Bb4", 1),
          (6, 2, 2, "Ab4"), (6, 4, 2, "C5"), (6, 6, 2, "Eb5"), (6, 8, 1, "G5", -1), (6, 9, 5, "F5"), (7, 0, 2, "Eb5"), (7, 3, 1, "D5"), (7, 4, 2, "C5"), (7, 7, 7, "Bb4")]
TUNE_B = [(0, 0, 6, "Db5", -1), (0, 6, 2, "Eb5"), (0, 9, 6, "Bb4"), (1, 2, 2, "Ab4"), (1, 4, 3, "Db5"), (1, 7, 7, "F5", -1), (2, 0, 6, "Gb5"), (2, 6, 2, "F5"), (2, 9, 5, "Eb5"),
          (3, 2, 2, "Db5"), (3, 4, 3, "Ab4"), (3, 7, 7, "Bb4", 1), (4, 0, 3, "Ab4"), (4, 3, 3, "Bb4"), (4, 6, 2, "Db5"), (4, 9, 6, "F5", -1), (5, 0, 3, "Eb5"), (5, 3, 3, "Ab5", -1), (5, 8, 6, "Gb5"),
          (6, 0, 8, "F5"), (6, 10, 2, "D5"), (6, 12, 2, "Bb4"), (6, 14, 2, "G4"), (7, 0, 5, "G4"), (7, 6, 2, "C5"), (7, 8, 6, "D5", -1)]

for bar, chords in enumerate(FORM):
    part, at, fill = bar // 8, bar * 16, bar % 8 == 7
    for i, (root, hand) in enumerate(chords):
        start, length = at + i * 8, 16 // len(chords)
        hand = [pitch(n) for n in hand.split()]
        stabs = [(0, 3, .8), (3, 2, .5), (6, 2, .6), (10, 4, .75), (15, 1, .4)] if length == 16 else [(0, 3, .8), (3, 1, .45), (6, 2, .65)]
        for s, l, hard in stabs:
            for k, n in enumerate(hand): add(piano(n, l * STEP * .95, hard), start + s, .085 * (.6 + .5 * hard), -.25 + .12 * k, .35)
        for n in hand[:3]: add(strings(n + 12, length * STEP), start, .011 if part != 2 else .019, .4 if n % 2 else -.4, .8)
        low_root = pitch(root)
        line = [(0, 3, 0, 1), (3, 1, 12, .7), (6, 2, 7, .8), (8, 2, 0, .9), (11, 1, 10, .7), (12, 2, 12, .8), (14, 2, 7, .75)] if length == 16 else [(0, 3, 0, 1), (3, 1, 12, .7), (6, 2, 7, .8)]
        for s, l, up, hard in line: add(bass(low_root + up, l * STEP * .85, up == 12), start + s, .23 * hard, 0, .03)
        if part in (1, 3):
            for s in (2, 5, 7) if length == 8 else (2, 5, 7, 10, 13): add(pluck([n + 12 for n in hand[-3:]], STEP * .6), start + s, .10, .55, .2)
    for s in (0, 7, 10) if bar % 2 == 0 else (0, 3, 10): add(KICK, at + s, .62 if s == 0 else .48, 0, .02)
    for s in (4, 12): add(SNARE, at + s, .34, .05, .25); add(CLAP, at + s, .16, -.1, .4)
    for s, g in ((7, .06), (9, .07), (15, .06)): add(SNARE, at + s, g, .05, .1)
    if fill:
        for s, g in ((13, .16), (14, .22), (15, .28)): add(SNARE, at + s, g, .1, .25)
    for s in range(16):
        if s % 2 == 0: add(HAT if s != 14 else OPEN, at + s, .19 if s % 4 == 2 else .12, .3, .08)
        add(SHAKE, at + s, .075 if s % 4 == 2 else .04, -.45, .1)
    if bar % 8 == 0: add(CRASH, at, .09, -.2, .5)

for part, tune in enumerate((TUNE_A, TUNE_A, TUNE_B, TUNE_A)):
    for bar, s, l, n, *slide in tune:
        at, note = (part * 8 + bar) * 16 + s, pitch(n)
        add(lead(note, l * STEP * .92, slide[0] if slide else 0), at, .085, .08, .45)
        if part == 3: add(bell(note + 12, l * STEP), at, .035, -.35, .6)
# In the second round bells answer in the gaps.
for bar, run in ((9, "Eb5 G5 Bb5"), (11, "G5 F5 Db5"), (13, "Bb5 F5 Eb5"), (15, "D5 F5 Ab5 C6")):
    for k, n in enumerate(run.split()): add(bell(pitch(n), 0), bar * 16 + 13 - (len(run.split()) - 3) + k, .06, -.4, .7)

# The room: two seconds of fading noise, applied in a circle like everything else.
t = time(1.7)
out = np.zeros((2, N))
for side in range(2):
    room = np.zeros(N)
    room[:len(t)] = low(rng.standard_normal(len(t)), 5200) * np.exp(-t * 4.2) * np.minimum(1, t / 0.012)
    room /= np.sqrt(np.sum(room ** 2))
    echo = np.fft.irfft(np.fft.rfft(wet[side]) * np.fft.rfft(room), N)
    late = np.roll(wet[1 - side], int(3 * STEP * RATE)) * 0.28 + np.roll(wet[side], int(6 * STEP * RATE)) * 0.12
    out[side] = dry[side] + 0.55 * echo + late
f = np.fft.rfftfreq(N, 1 / RATE)
out = np.fft.irfft(np.fft.rfft(out) * (f / 28) ** 2 / (1 + (f / 28) ** 2), N)
out = np.tanh(out / np.percentile(np.abs(out), 99.7) * 0.85) * 0.8

pcm = (out.T * 32767).astype("<i2").tobytes()
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(RATE), "-ac", "2", "-i", "-", "-map_metadata", "-1",
                "-fflags", "+bitexact", "-c:a", "libvorbis", "-q:a", "4", sys.argv[1]], input=pcm, check=True)
print("%.1f s, loudest %.2f, average %.3f, jump at the seam %.4f" % (N / RATE, np.abs(out).max(), np.sqrt((out ** 2).mean()), np.abs(out[:, 0] - out[:, -1]).max()))
