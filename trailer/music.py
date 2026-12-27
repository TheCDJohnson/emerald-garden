"""The trailer's music: the menu's tune and instruments (tools/music/menu.py), arranged to the trailer's 38 bars with an ending.

    python trailer/music.py <out.wav>
"""
import os, re, sys
import numpy as np
HERE = os.path.dirname(os.path.abspath(__file__))
menu = open(os.path.join(HERE, '../tools/music/menu.py')).read()
BARS = 38
exec(re.sub(r'(?m)^BARS = \d+', f'BARS = {BARS + 2}', menu[:menu.index('\nfor bar, chords in enumerate(FORM)')]))

REEL, END = 19, 36        # the bars with the turning reel, and the last chord
rest = [[("Bb1", "Eb4 Ab3 C4 G4")], [("Bb1", "Eb4 Ab3 C4 G4")], [("Eb2", "G3 Bb3 D4 F4")]]
FORM = A + B + A[:3] + rest + A + B[:4] + A[:2]
TUNES = [(0, TUNE_A, 0, 8), (8, TUNE_B, 0, 8), (16, TUNE_A, 0, 3), (22, TUNE_A, 0, 8), (30, TUNE_B, 0, 4), (34, TUNE_A, 0, 2)]
FULL = set(range(6, 19)) | set(range(22, 36))
for bar, chords in enumerate(FORM):
    at, reel = bar * 16, REEL <= bar < REEL + 2
    for i, (root, hand) in enumerate(chords):
        start, length = at + i * 8, 16 // len(chords); hand = [pitch(n) for n in hand.split()]
        if reel:
            for s in range(0, 16, 2):
                for k, n in enumerate(hand): add(pluck([n + 12], STEP * .6), start + s, .05 + .004 * s + .05 * (bar - REEL), .3 * (-1) ** k, .4)
            for s in range(0, 16, 4): add(bass(pitch(root), 3 * STEP), start + s, .16, 0, .03)
            continue
        stabs = [(0, 3, .8), (3, 2, .5), (6, 2, .6), (10, 4, .75), (15, 1, .4)] if length == 16 else [(0, 3, .8), (3, 1, .45), (6, 2, .65)]
        for s, l, hard in stabs:
            for k, n in enumerate(hand): add(piano(n, l * STEP * .95, hard), start + s, .085 * (.6 + .5 * hard), -.25 + .12 * k, .35)
        for n in hand[:3]: add(strings(n + 12, length * STEP), start, .011 if not (8 <= bar < 16 or bar >= 30) else .019, .4 if n % 2 else -.4, .8)
        line = [(0, 3, 0, 1), (3, 1, 12, .7), (6, 2, 7, .8), (8, 2, 0, .9), (11, 1, 10, .7), (12, 2, 12, .8), (14, 2, 7, .75)] if length == 16 else [(0, 3, 0, 1), (3, 1, 12, .7), (6, 2, 7, .8)]
        for s, l, up, hard in line: add(bass(pitch(root) + up, l * STEP * .85, up == 12), start + s, .23 * hard, 0, .03)
        if bar in FULL:
            for s in (2, 5, 7) if length == 8 else (2, 5, 7, 10, 13): add(pluck([n + 12 for n in hand[-3:]], STEP * .6), start + s, .10, .55, .2)
    if reel:  # a drum roll that grows
        for s in range(16): add(SNARE, at + s, .03 + .011 * (s + 16 * (bar - REEL)), .05, .2); add(HAT, at + s, .1, .3, .08)
        for s in (0, 4, 8, 12): add(KICK, at + s, .45, 0, .02)
        continue
    for s in (0, 7, 10) if bar % 2 == 0 else (0, 3, 10): add(KICK, at + s, .62 if s == 0 else .48, 0, .02)
    for s in (4, 12): add(SNARE, at + s, .34, .05, .25); add(CLAP, at + s, .16, -.1, .4)
    for s, g in ((7, .06), (9, .07), (15, .06)): add(SNARE, at + s, g, .05, .1)
    if bar in (5, 10, 15, 29, 33, 35):
        for s, g in ((13, .16), (14, .22), (15, .28)): add(SNARE, at + s, g, .1, .25)
    for s in range(16):
        if s % 2 == 0: add(HAT if s != 14 else OPEN, at + s, .19 if s % 4 == 2 else .12, .3, .08)
        add(SHAKE, at + s, .075 if s % 4 == 2 else .04, -.45, .1)
    if bar in (0, 6, 11, 16, 21, 22, 29, 34): add(CRASH, at, .11, -.2, .5)
for first, tune, low_bar, high in TUNES:
    for bar, s, l, n, *slide in tune:
        if not low_bar <= bar < high: continue
        at, note = (first + bar) * 16 + s, pitch(n)
        add(lead(note, l * STEP * .92, slide[0] if slide else 0), at, .085, .08, .45)
        if first in (22, 30, 34): add(bell(note + 12, l * STEP), at, .035, -.35, .6)
# The end: one chord that rings.
at = END * 16
for k, n in enumerate("Eb3 G3 Bb3 D4 F4 Bb4".split()): add(piano(pitch(n), 3.2, .9), at, .1, -.3 + .12 * k, .6); add(strings(pitch(n) + 12, 2.4), at, .02, .4 * (-1) ** k, .8)
add(bass(pitch("Eb2"), 2.6), at, .26, 0, .05); add(KICK, at, .62, 0, .02); add(CRASH, at, .16, -.2, .6)
for k, n in enumerate("Eb5 G5 Bb5 D6 F6 Bb6".split()): add(bell(pitch(n), 0), at + k, .06, -.4 + .16 * k, .8)
room = menu[menu.index('# The room:'):menu.index('\npcm = ')]
exec(room)
import wave
with wave.open(sys.argv[1], 'wb') as w: w.setnchannels(2); w.setsampwidth(2); w.setframerate(RATE); w.writeframes((out.T * 32767).astype('<i2').tobytes())
print('%.1f s' % (out.shape[1] / RATE))
