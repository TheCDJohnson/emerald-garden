"""Draws the land around the Tiny Chao Garden and writes gba/tiny_scenery.h.

The garden's own picture is 176 x 160 and ends there. This is our drawing of how the lawn, the pond, the sand and the woods go
on, made of circles and waves in this file. It has no colors: each number is a place in the garden's palette, so it takes the
colors that the game has at that moment. Nothing here comes from the game's files.

    python3 tools/tiny/scenery.py [preview.png garden.png palette.npy]    the last two are for whoever has the game
"""
import math, os, random, sys

GARDEN_W, GARDEN_H = 176, 160
LEFT, TOP, RIGHT, BOTTOM = 64, 40, 144, 40
W, H = LEFT + GARDEN_W + RIGHT, TOP + GARDEN_H + BOTTOM
LIGHT, DARK = 254, 246                      # the lawn
LEAF, LEAF_SOFT, LEAF_EDGE, SHADE = 229, 226, 225, 224
WATER, SHORE = 245, 230
SAND, SAND_EDGE = 253, 233

land = [[LIGHT if ((x - LEFT) // 8 + (y - TOP) // 8) % 2 == 0 else DARK for x in range(W)] for y in range(H)]

def put(x, y, c):
    """In the garden's own places: 0, 0 is its corner."""
    x, y = int(x) + LEFT, int(y) + TOP
    if 0 <= x < W and 0 <= y < H: land[y][x] = c

def each(x0, y0, x1, y1):
    for y in range(max(-TOP, int(y0)), min(H - TOP, int(y1) + 1)):
        for x in range(max(-LEFT, int(x0)), min(W - LEFT, int(x1) + 1)): yield x, y

def teeth(a, n): return abs((a * n / math.tau) % 1 - 0.5) * 2    # 0 to 1 and back, n times around

def sand(cx, cy, rx, ry, n=22):
    for x, y in each(cx - rx - 6, cy - ry - 6, cx + rx + 6, cy + ry + 6):
        dx, dy = (x + 0.5 - cx) / rx, (y + 0.5 - cy) / ry
        far = math.hypot(dx, dy) * min(rx, ry) - min(rx, ry) - 3 * teeth(math.atan2(dy, dx), n)
        if far < 0: put(x, y, SAND_EDGE if far > -1 and dy < 0 else SAND)

def pond(cx, cy, rx, ry, n=36):
    for x, y in each(cx - rx - 8, cy - ry - 8, cx + rx + 8, cy + ry + 8):
        dx, dy = x + 0.5 - cx, y + 0.5 - cy
        d = math.hypot(dx / rx, dy / ry)
        far = (d - 1) * math.hypot(dx, dy) / max(d, 0.01)
        # The bank is deeper at the far side, as one sees it from above and a little from the front.
        if math.hypot(dx / (rx - 3), (dy - 6) / ry) < 1: put(x, y, WATER)
        elif far < 0: put(x, y, SHORE)
        else:
            beach = far - 1.5 - 4.5 * teeth(math.atan2(dy / ry, dx / rx), n)
            if beach < 0: put(x, y, SAND_EDGE if beach > -1.2 else SAND)

def tree(cx, cy, r=11.4):
    for x, y in each(cx - r - 2, cy - r - 2, cx + r + 2, cy + r + 2):
        dx, dy = x + 0.5 - cx, y + 0.5 - cy
        far = math.hypot(dx, dy) - r - 0.8 * math.cos(16 * math.atan2(dy, dx))
        if far < 0: put(x, y, LEAF_EDGE if far > -2.2 else LEAF_SOFT if far > -3.2 and (x + y) % 2 else LEAF)

def woods(places, floor=()):
    for cx, cy, rx, ry in floor:
        for x, y in each(cx - rx, cy - ry, cx + rx, cy + ry):
            if math.hypot((x - cx) / rx, (y - cy) / ry) < 1: put(x, y, SHADE)
    for cx, cy in places: tree(cx, cy)

pond(42.5, 159, 70.5, 46)
sand(178, -3, 39, 34)
# Far above and below, for screens that are almost square.
woods([(x, y + (x * 7 % 5)) for y in (-40, -26) for x in range(-64, 58, 22)], [(-10, -34, 74, 20)])
woods([(x, y + (x * 7 % 5)) for y in (-38, -24) for x in range(240, 330, 22)], [(290, -34, 54, 20)])
woods([(x, y + (x * 5 % 7)) for y in (188, 202) for x in range(-64, -20, 21)], [(-44, 194, 26, 16)])
woods([(x, y + (x * 5 % 7)) for y in (186, 201) for x in range(196, 330, 21)], [(262, 194, 66, 16)])
woods([(116, 190), (138, 187)])
# The trees that the garden's edge cuts come last in each group, where they stand there.
woods([(-60, -12), (-38, -12), (-15, -13), (12, -12), (-49, 1), (-26, 2), (-62, 16), (-39, 18), (-17, 18), (-52, 32), (-29, 34), (-62, 50), (-40, 51), (-12, 44), (-14, 6), (36, -4), (60, 5), (3.5, 37), (3.5, 13)],
      [(-30, 2, 60, 34), (12, -8, 36, 14), (-58, 36, 24, 26)])
woods([(3.5, 101)])
woods([(-64, 78), (-55, 92), (-64, 108), (-52, 121), (-64, 134), (-50, 142), (-62, 156), (-44, 160), (-58, 174), (-34, 174)], [(-66, 128, 14, 56)])
woods([(108, 150), (124, 155), (112, 171), (133, 172)], [(118, 166, 14, 10)])
woods([(231, 143), (246, 128), (250, 150), (232, 163), (214, 168), (266, 138), (270, 160), (252, 172), (284, 126), (288, 148), (290, 170), (303, 134), (303, 158)], [(262, 158, 50, 30), (296, 140, 20, 40)])
woods([(314, 74), (314, 98), (318, 122), (314, 146), (316, 170), (318, 24), (318, 48), (318, 2)], [(312, 88, 14, 110)])
woods([(238, 5), (256, -6), (262, 13), (279, 2), (282, 23), (300, 12), (300, 36), (288, 48), (304, 60), (299, 84), (292, 106), (304, 112)], [(280, -4, 40, 26), (304, 60, 14, 70)])
woods([(222, 62)])
sand(258, 78, 17, 11, 14)

if __name__ == '__main__':
    runs = []
    for y in range(H):
        for x in range(W):
            c = 0 if 0 <= x - LEFT < GARDEN_W and 0 <= y - TOP < GARDEN_H else land[y][x]
            if runs and runs[-1][0] == c and runs[-1][1] < 255: runs[-1][1] += 1
            else: runs.append([c, 1])
    out = os.path.join(os.path.dirname(__file__), '../../gba/tiny_scenery.h')
    numbers = [str(v) for r in runs for v in r]
    with open(out, 'w') as f:
        f.write('// Our own drawing of the land around the Tiny Chao Garden, made by tools/tiny/scenery.py. Pairs: a place in the palette, and\n// for how many pixels. 0 is where the garden itself lies.\n#pragma once\n')
        f.write(f'enum {{ LAND_W = {W}, LAND_H = {H}, LAND_LEFT = {LEFT}, LAND_TOP = {TOP}, LAND_GARDEN_W = {GARDEN_W} }};\nstatic const unsigned char LAND[] = {{\n')
        for i in range(0, len(numbers), 40): f.write(','.join(numbers[i:i + 40]) + ',\n')
        f.write('};\n')
    if len(sys.argv) > 3:
        import numpy as np
        from PIL import Image
        im = Image.fromarray(np.load(sys.argv[3])[np.array(land)].astype('u1'))
        im.paste(Image.open(sys.argv[2]), (LEFT, TOP))
        im.resize((W * 4, H * 4), 0).save(sys.argv[1])
