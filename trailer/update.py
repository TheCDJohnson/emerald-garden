"""The 45 second trailer for an update: fast levels that fill the picture, a few shots of the Thor, straight boxes as in the app.

    python trailer/update.py music <folder>/music.wav
    python trailer/update.py <folder> <out.mp4> [seconds,seconds,... to only make pictures of those moments]

The folder holds the same things as for trailer.py. Here top.mp4 and bottom.mp4 are the same recording, with both screens above each other,
sign.png is the emblem with its white edge, and page.png the page of the Tiny Chao Garden.
"""
import os, re, sys
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, HERE)
if sys.argv[1] == 'music':
    s = open(os.path.join(HERE, 'music.py')).read()
    for a, b in (('BARS = 38', 'BARS = 18'), ('REEL, END = 19, 36', 'REEL, END = 99, 17'), ('FORM = A + B + A[:3] + rest + A + B[:4] + A[:2]', 'FORM = A + B + A[:1]'),
                 ('set(range(6, 19)) | set(range(22, 36))', 'set(range(1, 17))'), ('if bar in (5, 10, 15, 29, 33, 35)', 'if bar in (0, 3, 6, 8, 10, 12, 15, 16)'),
                 ('if bar in (0, 6, 11, 16, 21, 22, 29, 34)', 'if bar in (0, 1, 4, 7, 9, 11, 13, 16)'), ('first in (22, 30, 34)', 'first in (8, 16)')):
        assert s.count(a) == 1, a; s = s.replace(a, b)
    s = re.sub(r'(?m)^TUNES = .*', 'TUNES = [(0, TUNE_A, 0, 8), (8, TUNE_B, 0, 8), (16, TUNE_A, 0, 1)]', s)
    __file__ = os.path.join(HERE, 'music.py'); sys.argv = sys.argv[1:]; exec(s); sys.exit()
import trailer as T
from trailer import *
T.SLANT = 0; T.FONT = FONT.replace('BlackItalic', 'Black'); T.BARS = 18.1
VIEW, UNDER = (0, 0, 1920, 1080), (362, 1080, 1196, 1040)
class Film(T.Film):
    """Without the thin bar that Android draws at the lower edge: what is above and below it closes the gap."""
    def next(self):
        im = super().next(); k = self.size[0] / 1920
        if self.size[0] * 9 == self.size[1] * 16:
            x0, x1, y0, y1 = (round(v * k) for v in (832, 1088, 1045, 1060)); a, b = im[y0 - 1, x0:x1].astype(np.float32), im[y1, x0:x1].astype(np.float32)
            for y in range(y0, y1): u = (y - y0 + 1) / (y1 - y0 + 1); im[y, x0:x1] = a * (1 - u) + b * u
        return im
T.Film = Film
T.full = lambda im, t, length, k0=1, k1=1: im        # no zoom, or the numbers in the corners leave the picture
def cut(*c): return [(at, long, VIEW, 1) for at, long in c]


def hands(shot, cuts, color, lines, x, y, about=(.5, .5), zoom=1.0, page=False):
    """The Thor with several moments of the recording, one after the other."""
    def make(n):
        begin, at, films = [], 0, []
        for start, long in cuts: begin.append(at); at += long; k = round(long * FPS); films.append((Film('top', start, k, VIEW, (1280, 720)), Film('bottom', start, k, UNDER, (720, 624))))
        body = Thor(shot); still = np.array(Image.open(f'{DIR}/page.png').convert('RGB').resize((720, 624), Image.LANCZOS)) if page else None
        def frame(i, t, length):
            c = max(j for j, b in enumerate(begin) if t + 1e-6 >= b); a, b = films[c]; im = backdrop(color, t + 5); low = b.next()
            body.draw(im, t / length, a.next(), still if page else low, about=about, zoom=zoom); words(im, t, length, lines, x, y); return im
        return frame, [f for p in films for f in p]
    return make
def wider(n):
    """The Game Boy Advance's own shape, and then the app's."""
    film = Film('top', 32.6, n, VIEW, BIG); side = (W - H * 1.5) / 2; turn = 1.2
    def frame(i, t, length):
        im = film.next(); e = round(side * (1 - ease((t - turn) / .3)))
        if e > 0: im[:, :e] = DARK; im[:, W - e:] = DARK; im[:, e - 6 if e > 6 else 0:e] = YELLOW; im[:, W - e:W - e + 6] = YELLOW
        if t < turn: words(im, t, turn + .1, [('GAME BOY ADVANCE', 74)], 210, 850)
        else: words(im, t - turn, length - turn, [('NATIVE *16:9*', 124), ('MORE LEVEL, NO STRETCHING', 42, *SUB)], 90, 770)
        return im
    return frame, (film,)
def smooth(n):
    """In slow motion: on the left every picture stays twice as long as on the right."""
    film = Film('top', 26.2, n, VIEW, BIG, .5); held = [None]; m = W // 2
    def frame(i, t, length):
        im = film.next()
        if i % 4 == 0: held[0] = im.copy()
        im[:, :m] = held[0][:, :m]; im[:, m - 6:m + 6] = YELLOW
        words(im, t, length, [('60', 124)], 120, 770); words(im, t - .1, length - .1, [('UP TO *120 FPS*', 96), ('SLOW-MOTION ILLUSTRATION', 26, *SUB)], 990, 780); return im
    return frame, (film,)
def end(n):
    a, b, body = Film('top', 138.0, n, VIEW, (1280, 720)), Film('bottom', 138.0, n, UNDER, (720, 624)), Thor('menu'); sign = Image.open(f'{DIR}/sign.png').convert('RGBA')
    note = ImageFont.truetype(FONT.replace('BlackItalic', 'Medium'), 21)
    # The recording goes on to the next page after a while.
    keep = [None, None]
    def frame(i, t, length):
        if i < 150: keep[:] = a.next(), b.next()
        im = backdrop(GREEN, t); body.draw(im, t / length, *keep)
        if t > .3: k = 1.7 - .7 * over((t - .3) / .3, 1.6); s = ready(sign.resize((int(230 * k),) * 2, Image.LANCZOS)); blend(im, s, 215 - s.shape[1] / 2, 185 - s.shape[0] / 2, min(1, (t - .3) / .15))
        words(im, t, 99, [('EMERALD', 112), ('*GARDEN*', 112), ('RUN. COLLECT. RAISE.', 42, *SUB)], 90, 320)
        words(im, t - .7, 99, [('NEW UPDATE *OUT NOW*', 60)], 90, 700)
        words(im, t - 1.1, 99, [('FREE ON GITHUB. LINK BELOW', 36, *SUB), ('discord.gg/64fM2rACRE', 42, (88, 101, 242), WHITE, WHITE)], 90, 815)
        if t > 1.3: p = Image.fromarray(im); ImageDraw.Draw(p).text((102, 1024), 'Unofficial fan project. Not affiliated with or endorsed by SEGA. No games included.', (214, 240, 224), note); im = np.array(p)
        k = max(0, (t - length + .7) / .6); return (im * (1 - ease(k))).astype(np.uint8) if k > 0 else im
    return frame, (a, b)


SKY = (36, 112, 228)
T.SHOTS = [(0, clips(cut((26.0, 1.4), (65.9, 1.2), (125.0, 1.2)), [('EMERALD *GARDEN*', 120), ('THE BIGGEST UPDATE YET', 46, *SUB)], y=760)),
    (1, hands('menu', [(49.3, 3.2)], SKY, [('A FRESH', 92), ('*NEW LOOK*', 92), ('MENUS, ARTWORK AND EMBLEM', 36, *SUB)], 90, 380)),
    (2.25, clips(cut((22.9, 1.8), (27.0, 1.8)), [('SONIC *ADVANCE*', 130)], y=830)),
    (3.75, clips(cut((63.6, 1.8), (75.2, 1.8)), [('SONIC *ADVANCE 2*', 130)], y=830)),
    (5.25, clips(cut((124.0, 1.8), (126.9, 1.8)), [('SONIC *ADVANCE 3*', 130)], y=830)),
    (6.75, wider), (8, smooth),
    (9, hands('drops', [(154.6, 2.4), (164.6, 2.4)], SUN, [('TINY', 104), ('*CHAO GARDEN*', 104), ('NOW BUILT IN', 42, *SUB)], 76, 380, page=True)),
    (11, hands('stats', [(290.4, 1.8), (331.4, 1.8), (372.2, 2.4)], (18, 128, 134), [('LINK *BOTH*', 92), ('*CHAO GARDENS*', 92), ('ONE DEVICE. NO CABLE', 42, *SUB)], 1000, 380)),
    (13.5, clips(cut((258.6, 2.4), (269.4, 2.4)), [('NEW *GARDEN UI*', 112), ('THEMED TO YOUR CHARACTER', 42, *SUB)], x=760, y=800)),
    (15.5, end), (T.BARS, None)]
T.PLAN = [(round(moment(a) * FPS), round(moment(b) * FPS), make) for (a, make), (b, _) in zip(T.SHOTS, T.SHOTS[1:])]
T.CUT = {2: (False, True), 3: (True, True), 4: (True, False)}


def sound():
    """trailer.py's sound knows its own bars. This one takes its instruments and the bars of here."""
    s = open(os.path.join(HERE, 'trailer.py')).read(); s = s[s.index('def sound():'):s.index("if __name__ ==")]
    s = re.sub(r'(?m)^    for bar in \(14\.5.*\n', '', s); s = re.sub(r'(?m)^    whoosh\(0, \.55.*', '    whoosh(0, .55, .3); whoosh(LEAD - .4, .5, .2)', s)
    s = re.sub(r'(?m)^    chime\(moment\(21\).*?; chime\(moment\(34\) \+ \.6', '    chime(moment(12.9), (932.3, 1174.7, 1396.9), .07); chime(moment(15.5) + .3', s); exec(s, T.__dict__); T.sound()


if __name__ == '__main__':
    looks = [round(float(s) * FPS) for s in sys.argv[3].split(',')] if len(sys.argv) > 3 else []
    jobs = [(j, [f for f in looks if a <= f < b]) for j, (a, b, _) in enumerate(T.PLAN)]
    if looks: jobs = [x for x in jobs if x[1]]
    jobs.sort(key=lambda x: T.PLAN[x[0]][0] - T.PLAN[x[0]][1])
    with Pool(4) as pool:
        for p in pool.imap_unordered(T.run, jobs, 1): print(p, flush=True)
    if looks: sys.exit()
    sound()
    with open(f'{DIR}/parts.txt', 'w') as f: f.writelines(f"file 'part{j:02d}.mp4'\n" for j in range(len(T.PLAN)))
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'concat', '-i', f'{DIR}/parts.txt', '-i', f'{DIR}/sound.wav', '-map', '0:v', '-map', '1:a', '-c:v', 'copy', '-c:a', 'aac', '-b:a', '256k', '-movflags', '+faststart', OUT], check=True)
