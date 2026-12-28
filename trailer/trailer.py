"""Cuts the trailer: recordings of both screens, on the filmed Thor or filling the picture, with the app's slanted boxes, on the beat.

    python trailer/trailer.py <folder> <out.mp4> [seconds,seconds,... to only make pictures of those moments]

The folder holds top.mp4 and bottom.mp4 (the recordings, in step), music.wav (trailer/music.py), st/<shot>/ (thor.py with STILL),
opening.mp4 (edit.py's teaser) and sign.png.
"""
import json, math, os, subprocess, sys, wave
from multiprocessing import Pool
import cv2, numpy as np
from PIL import Image, ImageDraw, ImageFont
cv2.setNumThreads(1)
DIR, OUT = sys.argv[1], sys.argv[2]
W, H, FPS, SLANT = 1920, 1080, 60, .24
LEAD, BAR, BARS = 1.4, 2.4, 38          # the tune's first beat comes with the Thor's lights
YELLOW, RED, BLUE, GREEN, PURPLE, SUN, PINK, DARK, WHITE = (255, 206, 0), (232, 42, 62), (36, 112, 228), (30, 158, 92), (128, 66, 206), (244, 170, 16), (232, 78, 150), (17, 17, 28), (255, 255, 255)
FONT = '/usr/share/fonts/opentype/inter/InterDisplay-BlackItalic.otf'
TOP, GARDEN, LOW = (0, 0, 1262, 710), (59, 0, 1164, 720), (341, 6, 1238, 1074)     # what is taken out of the recordings


def mix(a, b, t): return tuple(round(x + (y - x) * t) for x, y in zip(a, b))
def over(t, pull=.9): t = min(1, max(0, t)) - 1; return t * t * ((pull + 1) * t + pull) + 1
def ease(t): t = min(1, max(0, t)); return .5 - .5 * math.cos(math.pi * t)
def fill(im, pts, c): cv2.fillPoly(im, [np.round(np.array(pts) * 16).astype(np.int32)], c, cv2.LINE_AA, 4)
def lean(im, x0, y0, x1, y1, c): by = (y1 - y0) * SLANT; fill(im, ((x0 + by, y0), (x1, y0), (x1 - by, y1), (x0, y1)), c)


def backdrop(c, t):
    im = np.empty((H, W, 3), np.uint8); im[:] = c
    x = -H - 260 + t * 60 % 260
    while x < W: lean(im, x, 0, x + 130 + H * SLANT, H, mix(c, WHITE, .1)); x += 260
    for r, wide, n, sweep, turn in ((640, 115, 8, 31, t * 12), (445, 38, 3, 84, -t * 20)):
        for i in range(n):
            a = np.radians(turn + i * 360 / n + np.linspace(0, sweep, 24)); p = np.stack((np.cos(a), np.sin(a)), 1)
            fill(im, np.concatenate(((r) * p, (r - wide) * p[::-1])) + (W / 2, H / 2), mix(c, (0, 0, 0), .13))
    fill(im, ((0, 0), (H * SLANT, 0), (0, H)), mix(c, (0, 0, 0), .22)); return im


def blend(im, sprite, x, y, alpha=1.0):
    """Lays a picture with see-through parts at a place that need not be a whole pixel."""
    h, w = sprite.shape[:2]; ix, iy = math.floor(x), math.floor(y)
    s = cv2.warpAffine(sprite, np.float32([[1, 0, x - ix], [0, 1, y - iy]]), (w + 1, h + 1))
    x0, y0, x1, y1 = max(0, ix), max(0, iy), min(W, ix + w + 1), min(H, iy + h + 1)
    if x0 >= x1 or y0 >= y1: return
    s = s[y0 - iy:y1 - iy, x0 - ix:x1 - ix].astype(np.float32); a = s[..., 3:] / 255 * alpha
    im[y0:y1, x0:x1] = (im[y0:y1, x0:x1] * (1 - a) + s[..., :3] * alpha + .5).astype(np.uint8)


def ready(im): a = np.asarray(im).astype(np.float32); a[..., :3] *= a[..., 3:] / 255; return a.astype(np.uint8)
KEPT = {}
def tile(text, size, box=DARK, ink=WHITE, edge=RED):
    """A leaning box with words. Words in *stars* are yellow."""
    key = (text, size, box, ink, edge)
    if key in KEPT: return KEPT[key]
    f = ImageFont.truetype(FONT, size * 2); h = round(size * 1.24) * 2; by = h * SLANT; parts = [(p, YELLOW if i % 2 else ink) for i, p in enumerate(text.split('*')) if p]
    wide = sum(f.getlength(p) for p, _ in parts); w = wide + by + size * 1.5
    im = Image.new('RGBA', (int(w + 24) // 2 * 2, h + 24), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    def box_(x0, x1, c, off=0): d.polygon([(x0 + by + off, off), (x1 + off, off), (x1 - by + off, h + off), (x0 + off, h + off)], fill=c)
    box_(0, w, (0, 0, 0, 110), 14); box_(0, w, box); box_(0, by + size * .22, edge)
    x = by / 2 + size * .8 + by * .25
    for p, c in parts: d.text((x, h / 2), p, c, f, anchor='lm'); x += f.getlength(p)
    KEPT[key] = ready(im.resize((im.width // 2, im.height // 2), Image.LANCZOS)); return KEPT[key]


def words(im, t, length, lines, x, y):
    """Boxes rush in from the left one after the other, and leave to the left at the end."""
    for i, (text, size, *look) in enumerate(lines):
        s = tile(text, size, *look); a = (t - .12 - i * .1) / .36
        if a > 0:
            back = ease((t - length + .3 - i * .04) / .26)
            blend(im, s, x - i * 0 - y_lean(lines, i) - (1 - over(a)) * 1500 - back * back * 1700, y)
        y += s.shape[0] - 12 + 10
def y_lean(lines, i): return sum((round(l[1] * 1.24) + 10) * SLANT for l in lines[:i])


class Film:
    """Reads a recording from a moment on, a picture at a time."""
    def __init__(self, name, start, frames, crop, size, speed=1):
        # The recorder caught some of the garden's pictures twice, which looks choppy. Those are passed over.
        x, y, w, h = crop; self.size = size; self.even = crop is GARDEN and size == BIG; self.small = None; frames = frames * (13 if self.even else 10) // 10
        self.p = subprocess.Popen(['ffmpeg', '-v', 'error', '-threads', '1', '-ss', f'{start:.4f}', '-i', f'{DIR}/{name}.mp4', '-frames:v', str(frames + 2), '-an',
            '-vf', f'setpts=PTS/{speed},fps=60,crop={w}:{h}:{x}:{y},scale={size[0]}:{size[1]}:flags=lanczos', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-'], stdout=subprocess.PIPE)
        self.last = np.zeros((size[1], size[0], 3), np.uint8)
    def next(self):
        for _ in range(4 if self.even else 1):
            b = self.p.stdout.read(self.size[0] * self.size[1] * 3)
            if len(b) < self.size[0] * self.size[1] * 3: break
            self.last = np.frombuffer(b, np.uint8).reshape(self.size[1], self.size[0], 3)
            if self.even:
                small = cv2.resize(self.last, (320, 180), interpolation=cv2.INTER_AREA).astype(np.int16); same = self.small is not None and np.abs(small - self.small).mean() < .15; self.small = small
                if not same: break
        return self.last.copy()
    def close(self): self.p.kill(); self.p.stdout.close(); self.p.wait()


LINEAR = ((np.arange(256) / 255.0) ** 2.2 * 65535).astype(np.uint16)
class Thor:
    """A picture of the Thor with dark screens. The recordings shine on it, and the camera moves in a little."""
    def __init__(self, shot):
        a = cv2.cvtColor(cv2.imread(f'{DIR}/st/{shot}/thor.png', cv2.IMREAD_UNCHANGED), cv2.COLOR_BGRA2RGBA); a = cv2.resize(a, (2880, 1620), interpolation=cv2.INTER_AREA)
        self.still = ready(Image.fromarray(a)); s = cv2.imread(f'{DIR}/st/{shot}/shadow.png', cv2.IMREAD_UNCHANGED)[..., 3]
        self.shadow = cv2.GaussianBlur(cv2.resize(s, (960, 540), interpolation=cv2.INTER_CUBIC), (0, 0), 4); self.at = json.load(open(f'{DIR}/st/{shot}/corners.json'))
    def draw(self, im, k, top, low, light=1.0, about=(.5, .5), zoom=1.0):
        """[k] goes from 0 to 1 over the shot."""
        z = zoom * (1 + .055 * k); cx, cy = about[0] * W, about[1] * H; move = np.array([[z, 0, cx - z * cx], [0, z, cy - z * cy + 8 * math.sin(k * 3)], [0, 0, 1]])
        half = move @ np.diag([2, 2, 1.]); sh = cv2.warpPerspective(self.shadow, half, (W, H))
        im[:] = (im * (1 - sh[..., None].astype(np.float32) * (.75 / 255)) + .5).astype(np.uint8)
        body = cv2.warpPerspective(self.still, move @ np.diag([W / 2880, H / 1620, 1.]), (W, H), flags=cv2.INTER_LINEAR)
        rgb = body[..., :3].astype(np.float32)
        for name, picture in (('top', top), ('low', low)):
            h, w = picture.shape[:2]; to = [(x * W, y * H) for x, y in self.at[name]]
            if name == 'low': to = to[::-1]
            m = move @ cv2.getPerspectiveTransform(np.float32([(0, 0), (w, 0), (w, h), (0, h)]), np.float32(to))
            p = cv2.warpPerspective(picture, m, (W, H), flags=cv2.INTER_AREA if name == 'low' else cv2.INTER_LINEAR).astype(np.float32) * light
            on = p.max(2) > 0; rgb[on] = np.minimum(255, np.sqrt(rgb[on] ** 2 * .8 + p[on] ** 2))
        a = body[..., 3:].astype(np.float32) / 255; im[:] = (im * (1 - a) + rgb * np.minimum(1, a * 1.001) + .5).clip(0, 255).astype(np.uint8)


def wipe(im, t, length, first, last):
    """The app's change of page: colored bands run across and cover the cut. Half of it lies in each shot."""
    by = H * SLANT; d = .2
    def bands(k, uncover):
        for i, c in enumerate((YELLOW, RED, DARK)):
            if uncover: a = ease(k * 1.5 - (2 - i) * .22); x0, x1 = -by + (W + 2 * by) * a, W + 2 * by
            else: a = ease(k * 1.5 - i * .22); x0, x1 = -2 * by, -by + (W + 3 * by) * a
            if x1 - x0 > by: lean(im, x0, 0, x1, H, c)
    if not first and t < d: bands((t + 1 / FPS) / d, True)
    if not last and t > length - d: bands((t - length + d + 1 / FPS) / d, False)


def full(im, t, length, k0=1.0, k1=1.05):
    z = k0 + (k1 - k0) * t / length
    return im if z == 1 else cv2.warpAffine(im, np.float32([[z, 0, W / 2 * (1 - z)], [0, z, H / 2 * (1 - z)]]), (W, H), flags=cv2.INTER_LINEAR)
def flash(im, t):
    """A cut on the beat: a short light."""
    if t < .13: im[:] = cv2.addWeighted(im, 1, np.full_like(im, 255), .5 * (1 - t / .13) ** 2, 0)


BIG = (W, H)
def thor(shot, start, color, lines, x, y, about=(.5, .5), crop=TOP, zoom=1.0):
    def make(n):
        a, b, body = Film('top', start, n, crop, (1280, 720)), Film('bottom', start, n, LOW, (720, 624)), Thor(shot)
        def frame(i, t, length):
            im = backdrop(color, t + start); body.draw(im, t / length, a.next(), b.next(), about=about, zoom=zoom); words(im, t, length, lines, x, y); return im
        return frame, (a, b)
    return make
def clips(cuts, lines, x=70, y=800, inset=False):
    """Recordings that fill the picture, each (start, seconds, crop, speed), cut on the beat."""
    def make(n):
        films, begin, at = [], [], 0
        for start, long, crop, speed in cuts: films.append(Film('top', start, round(long * FPS), crop, BIG, speed)); begin.append(at); at += long
        low = Film('bottom', cuts[0][0], n, LOW, (620, 538)) if inset else None
        by = round(538 * SLANT); wide = 620 + 2 * by; mask = np.zeros((538, wide, 3), np.uint8); lean(mask, 0, 0, wide, 538, WHITE); mask = mask / 255.
        def frame(i, t, length):
            c = max(j for j, b in enumerate(begin) if t + 1e-6 >= b); im = full(films[c].next(), t - begin[c], cuts[c][1])
            if c: flash(im, t - begin[c])
            if inset:  # the lower screen in a leaning frame
                p = cv2.copyMakeBorder(low.next(), 0, 0, by, by, cv2.BORDER_REPLICATE); X, Y = round(W + 20 - (wide + 50) * over((t - .25) / .45)), 250
                lean(im, X + 4, Y + 8, X + wide + 24, Y + 558, (0, 0, 0)); lean(im, X - 10, Y - 8, X + wide + 10, Y + 546, YELLOW); w = min(wide, W - X)
                if w > 0: area = im[Y:Y + 538, X:X + w]; area[:] = (area * (1 - mask[:, :w]) + p[:, :w] * mask[:, :w]).astype(np.uint8)
            words(im, t, length, lines, x, y); return im
        return frame, films + ([low] if inset else [])
    return make


def opening(n):
    film = Film('opening', 0, 372, (0, 0, W, H), BIG)
    return (lambda i, t, length: film.next()), (film,)
def shape(n):
    film = Film('top', 130.2, n, TOP, BIG); side = 240
    def frame(i, t, length):
        im = full(film.next(), t, length); k = over((t - 1.2) / .4, .5) if t > 1.2 else 0; e = side * (1 - k)
        if e > 0: by = 0; im[:, :round(e)] = DARK; im[:, W - round(e):] = DARK; im[:, max(0, round(e) - 6):round(e)] = YELLOW; im[:, W - round(e):W - round(e) + 6] = YELLOW
        if t < 1.2: words(im, t, 1.35, [('4:3', 120)], 330, 780)
        else: flash(im, t - 1.2); words(im, t - 1.2, length - 1.2, [('NATIVE *16:9*', 120), ('MORE LEVEL, NO STRETCHING', 42, YELLOW, DARK, WHITE)], 90, 760)
        return im
    return frame, (film,)
def rate(n):
    """In slow motion: on the left every picture stays twice as long as on the right."""
    film = Film('top', 190.9, n, TOP, BIG, .5); held = [None]; smooth = Film('top', 190.9, n, TOP, BIG, .5)
    def frame(i, t, length):
        im = film.next(); smooth.next()
        if i % 4 == 0: held[0] = im.copy()
        mask = np.zeros((H, W), np.uint8); mid = W / 2; by = H * SLANT / 2; fill(mask, ((0, 0), (mid + by, 0), (mid - by, H), (0, H)), 255)
        cv2.copyTo(held[0], mask, im); fill(im, ((mid + by - 7, 0), (mid + by + 7, 0), (mid - by + 7, H), (mid - by - 7, H)), YELLOW)
        words(im, t, length, [('60', 120)], 120, 760); words(im, t - .15, length - .15, [('UP TO *120 FPS*', 96), ('SLOW-MOTION ILLUSTRATION', 26, YELLOW, DARK, WHITE)], 960, 780); return im
    return frame, (film, smooth)
def depth(n):
    a, b = Film('top', 53.6, 100, TOP, BIG), Film('top', 101.6, n, TOP, BIG)
    def frame(i, t, length):
        im = full(b.next(), t, length, 1, 1.12) if t >= .9 else None
        k = ease((t - 1.2) / .5); by = H * SLANT
        if t < 1.7:
            old = a.next()
            if im is None: im = old
            else:
                mask = np.full((H, W), 255, np.uint8); x = (W + by) * k; lean(mask, -2 * by, 0, x, H, 0); cv2.copyTo(old, mask, im)
                if k > 0: lean(im, x - by - 8, 0, x + 8, H, YELLOW)
        if t < 1.2: words(im, t, 1.35, [('CLASSIC LOOK', 90)], 90, 820)
        else: words(im, t - 1.35, length - 1.35, [('OPTIONAL *2.5D*', 120), ('DEPTH, SHADOWS AND SOFT BACKGROUNDS', 42, YELLOW, DARK, WHITE)], 90, 760)
        return im
    return frame, (a, b)
WHO = [(357.7, BLUE), (359.4, PINK), (362.4, SUN), (366.4, (150, 20, 52)), (369.9, (190, 34, 40)), (372.1, RED)]
def heroes(n):
    films = [(Film('top', s, 74, GARDEN, (1280, 720)), Film('bottom', s, 74, LOW, (720, 624))) for s, _ in WHO]; body = Thor('stats')
    def frame(i, t, length):
        c = min(len(WHO) - 1, int(t / 1.2 + 1e-6)); u = t - c * 1.2; im = backdrop(WHO[c][1], t)
        if c and u < .22:  # the color runs across, as in the app
            old = backdrop(WHO[c - 1][1], t); mask = np.full((H, W), 255, np.uint8); lean(mask, -600, 0, (W + 300) * ease(u / .22), H, 0); cv2.copyTo(old, mask, im)
        body.draw(im, t / length, *(f.next() for f in films[c]), light=.6 + .4 * min(1, u / .1) if c else 1)
        words(im, t, length, [('*10* CHARACTERS', 84), ('EACH WITH THEIR OWN COLORS', 38, YELLOW, DARK, WHITE)], 1000, 420); return im
    return frame, [f for p in films for f in p]
BEAT = .6
FAST = [(66.6, TOP, 'RUN.'), (131.4, TOP, 'RUN.'), (229.7, TOP, 'RUN.'), (184.0, TOP, 'COLLECT.'), (223.0, TOP, 'COLLECT.'), (299.0, GARDEN, 'RAISE.'), (325.4, GARDEN, 'RAISE.'), (332.0, GARDEN, 'RAISE.')]
def montage(n):
    films = [Film('top', s, 38, c, BIG) for s, c, _ in FAST]
    def frame(i, t, length):
        c = min(7, int(t / BEAT + 1e-6)); u = t - c * BEAT; im = full(films[c].next(), u, BEAT, 1.09, 1.0); flash(im, u)
        s = tile(FAST[c][2], 230); first = next(j for j, f in enumerate(FAST) if f[2] == FAST[c][2]); a = over((t - first * BEAT) / .3)
        blend(im, s, W / 2 - s.shape[1] / 2 - (1 - a) * 1500, H / 2 - s.shape[0] / 2); return im
    return frame, films
def card(n):
    a, b, body = Film('top', 2.6, 400, TOP, (1280, 720)), Film('bottom', 2.6, 400, LOW, (720, 624)), Thor('menu')
    sign = Image.open(f'{DIR}/sign.png').convert('RGBA')
    def frame(i, t, length):
        im = backdrop(GREEN, t); body.draw(im, t / length, a.next(), b.next())
        k = 1.9 - .9 * over((t - .55) / .3, 1.6)
        if t > .55: s = ready(sign.resize((int(220 * k),) * 2, Image.LANCZOS)); blend(im, s, 500 - s.shape[1] / 2, 135 - s.shape[0] / 2, min(1, (t - .55) / .15))
        words(im, t, 99, [('EMERALD', 104), ('*GARDEN*', 104), ('RUN. COLLECT. RAISE.', 42, YELLOW, DARK, WHITE)], 205, 258)
        words(im, t - .9, 99, [('OUT *12/28/2026*', 78)], 112, 630)
        words(im, t - 1.3, 99, [('JOIN THE DISCORD FOR MORE INFO', 36, (88, 101, 242), WHITE, WHITE), ('discord.gg/64fM2rACRE', 42)], 78, 775)
        if t > 1.6:
            f = ImageFont.truetype(FONT.replace('BlackItalic', 'Medium'), 21); p = Image.fromarray(im); ImageDraw.Draw(p).text((60, 1030), 'Unofficial fan project. Not affiliated with or endorsed by SEGA.', (214, 240, 224), f); im = np.array(p)
        k = max(0, (t - length + .7) / .6); return (im * (1 - ease(k))).astype(np.uint8) if k > 0 else im
    return frame, (a, b)


SUB = (YELLOW, DARK, WHITE)
# bars, the shot, and whether a band runs across before it
SHOTS = [(0, opening), (1.5, clips([(118.9, 1.8, TOP, 1), (190.4, 1.2, TOP, 1)], [('RUN CLASSIC', 120), ('*SONIC LEVELS*', 120)], y=740)),
    (2.75, clips([(331.2, 3, GARDEN, 1)], [('BRING ITEMS BACK', 104), ('*TO YOUR CHAO GARDEN*', 104)], y=770)),
    (4, thor('menu', 7.3, SUN, [('PICK ANY OF', 84), ('*51 LEVELS*', 84), ('OR ROLL A RANDOM ONE', 42, *SUB)], 100, 400)),
    (6, thor('drops', 112.9, GREEN, [('EVERY ENEMY', 84), ('*DROPS SOMETHING*', 84)], 76, 420)),
    (9, clips([(218.6, 4.8, TOP, 1)], [('FILL *10* SLOTS', 104), ('TAP YOUR FAVORITES TO KEEP THEM', 40, *SUB)], y=790, inset=True)),
    (11, clips([(63.6, 2.4, TOP, 1)], [('SONIC *1*', 130)])), (12, clips([(192.55, 2.4, TOP, 1)], [('SONIC *2*', 130)])), (13, clips([(231.35, 2.4, TOP, 1)], [('SONIC *3*', 130)])),
    (14, shape), (16, rate), (17, depth), (19, thor('reel', 159.75, SUN, [('ONE LAST', 92), ('*SURPRISE*', 92), ('AFTER EVERY LEVEL', 40, *SUB)], 80, 380)),
    (22, clips([(261.4, 2.4, GARDEN, 1), (298.6, 2.4, GARDEN, 1)], [('*RAISE* YOUR CHAO', 112)])),
    (24, clips([(328.6, 2.4, GARDEN, 1), (343.5, 2.4, GARDEN, 1)], [('IMPROVE THEIR *STATS*', 104)])), (26, clips([(303.9, 2.4, GARDEN, 1)], [('MAKE THEM *HAPPY*', 104)])),
    (27, thor('reel', 304.3, BLUE, [('EVERY STAT', 84), ('*AS IT HAPPENS*', 84)], 60, 420, about=(.5, .75), crop=GARDEN, zoom=1.38)), (29, heroes), (32, montage), (34, card), (BARS, None)]
def moment(bar): return 0 if bar == 0 else LEAD + bar * BAR
PLAN = [(round(moment(a) * FPS), round(moment(b) * FPS), make) for (a, make), (b, _) in zip(SHOTS, SHOTS[1:])]
CUT = {5: (False, True), 6: (True, True), 7: (True, True), 8: (True, False)}     # shots that follow with a hard cut on the beat


def run(args):
    j, only = args; a, b, make = PLAN[j]; frame, films = make(b - a); length = (b - a) / FPS; path = f'{DIR}/part{j:02d}.mp4'
    out = None if only else subprocess.Popen(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', f'{W}x{H}', '-r', '60', '-i', '-', '-vf', 'scale=out_color_matrix=bt709:out_range=tv',
        '-c:v', 'libx264', '-threads', '2', '-preset', 'fast', '-crf', '16', '-maxrate', '30M', '-bufsize', '60M', '-pix_fmt', 'yuv420p', '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', path], stdin=subprocess.PIPE)
    for i in range(b - a):
        if only and a + i > max(only): break
        t = i / FPS; im = frame(i, t, length); hard_in, hard_out = CUT.get(j, (False, False))
        wipe(im, t, length, j == 0 or hard_in, j == len(PLAN) - 1 or hard_out)
        if hard_in: flash(im, t)
        if out: out.stdin.write(im.tobytes())
        elif a + i in only: cv2.imwrite(f'{DIR}/look{a + i:05d}.jpg', cv2.cvtColor(cv2.resize(im, (960, 540), interpolation=cv2.INTER_AREA), cv2.COLOR_RGB2BGR))
    if out: out.stdin.close(); out.wait()
    for f in films: f.close()
    return path


RATE = 48000
def sound():
    n = round(moment(BARS) * RATE); out = np.zeros((n, 2)); rng = np.random.default_rng(5)
    def load(path): return np.frombuffer(subprocess.run(['ffmpeg', '-v', 'error', '-i', path, '-f', 'f32le', '-ac', '2', '-ar', str(RATE), '-'], capture_output=True, check=True).stdout, np.float32).reshape(-1, 2)
    def put(x, at, gain=1.0): i = int(at * RATE); x = x[:n - i]; out[i:i + len(x)] += (x if x.ndim == 2 else x[:, None]) * gain
    def noise(length, low, high):
        k = int(length * RATE); s = np.fft.rfft(rng.standard_normal(k)); f = np.fft.rfftfreq(k, 1 / RATE)
        x = np.fft.irfft(s / (1 + (low / np.maximum(f, 1)) ** 4) / (1 + (f / high) ** 4), k); return x / np.abs(x).max()
    def whoosh(at, length, gain, high=4500): x = noise(length, 300, high); t = np.linspace(0, 1, len(x)); put(x * np.sin(np.pi * t ** 1.6) ** 2, at, gain)
    def click(at, tone, gain): t = np.arange(int(.09 * RATE)) / RATE; put(np.sin(2 * np.pi * tone * t) * np.exp(-t * 70) + noise(.09, 900, 7000) * np.exp(-t * 160), at, gain)
    def chime(at, notes, gain):
        for i, f in enumerate(notes): t = np.arange(int(1.1 * RATE)) / RATE; put(np.sin(2 * np.pi * f * t + 1.2 * np.exp(-t * 9) * np.sin(4 * np.pi * f * t)) * np.exp(-t * 5) * np.minimum(1, t * 400), at + i * .065, gain)
    music = load(f'{DIR}/music.wav'); put(music, LEAD, .8)
    whoosh(0, .55, .32); whoosh(.5, 1.0, .3, 2200); click(.52, 420, .3); click(1.5, 260, .42); chime(LEAD, (622.3, 784, 932.3, 1174.7), .06)
    for j, (a, _, _) in enumerate(PLAN[1:], 1):
        if not CUT.get(j, (False,))[0]: whoosh(a / FPS - .24, .5, .2)
        whoosh(a / FPS + .12, .3, .09, 6000)
    for bar in (14.5, 17.5): whoosh(moment(bar) - .1, .5, .2)
    chime(moment(21), (932.3, 1174.7, 1396.9, 1864.7), .08); chime(moment(34) + .6, (622.3, 784, 932.3), .05)
    k = int(.8 * RATE); out[-k:] *= (np.linspace(1, 0, k) ** 1.5)[:, None]
    out = np.tanh(out * 1.1); out *= .89 / np.abs(out).max()
    with wave.open(f'{DIR}/sound.wav', 'wb') as w: w.setnchannels(2); w.setsampwidth(2); w.setframerate(RATE); w.writeframes((out * 32767).astype('<i2').tobytes())


if __name__ == '__main__':
    looks = [round(float(s) * FPS) for s in sys.argv[3].split(',')] if len(sys.argv) > 3 else []
    jobs = [(j, [f for f in looks if a <= f < b]) for j, (a, b, _) in enumerate(PLAN)]
    if looks: jobs = [x for x in jobs if x[1]]
    jobs.sort(key=lambda x: PLAN[x[0]][0] - PLAN[x[0]][1])
    with Pool(4) as pool:
        for p in pool.imap_unordered(run, jobs, 1): print(p, flush=True)
    if looks: sys.exit()
    sound()
    with open(f'{DIR}/parts.txt', 'w') as f: f.writelines(f"file 'part{j:02d}.mp4'\n" for j in range(len(PLAN)))
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'concat', '-i', f'{DIR}/parts.txt', '-i', f'{DIR}/sound.wav', '-map', '0:v', '-map', '1:a', '-c:v', 'copy', '-c:a', 'aac', '-b:a', '256k', '-movflags', '+faststart', OUT], check=True)
