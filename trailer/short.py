"""The upright cut for YouTube Shorts: both screens above each other. Same folder as trailer.py, whose parts it uses.

    python trailer/short.py <folder> <out.mp4> [seconds,seconds,... to only make pictures of those moments]
"""
import trailer as m
from trailer import *
W, H = m.W, m.H = 1080, 1920
UP, DOWN = (1080, 608), (740, 638); m.BIG = UP
TOTAL = 18.5
SUB = (YELLOW, DARK, WHITE)


def screens(im, top, low, t):
    """The two screens in dark frames, which come in from both sides."""
    k = 1 - over(t / .4) if t < .4 else 0; y = 400
    dx = round(k * 1200); fill(im, ((-dx, y - 12), (W - dx, y - 12), (W - dx, y + 620), (-dx, y + 620)), DARK)
    if dx < W: w = min(W, W - dx) if dx >= 0 else W; im[y:y + 608, :max(0, w)] = top[:, W - max(0, w):] if dx > 0 else top
    x = (W - 740) // 2 + dx; y2 = 1042
    fill(im, ((x - 14, y2 - 14), (x + 754, y2 - 14), (x + 754, y2 + 652), (x - 14, y2 + 652)), DARK)
    if 0 <= x < W: w = min(740, W - x); im[y2:y2 + 638, x:x + w] = low[:, :w]


def play(cuts, color, lines, x=60, come=True):
    """(start, seconds, crop, color) one after the other, both screens in step."""
    def make(n):
        films = [(Film('top', s, round(d * 60) + 2, c, UP), Film('bottom', s, round(d * 60) + 2, LOW, DOWN)) for s, d, c, _ in cuts]
        at = np.cumsum([0] + [d for _, d, _, _ in cuts])
        def frame(i, t, length):
            c = min(len(cuts) - 1, int(np.searchsorted(at, t + 1e-6, 'right') - 1)); u = t - at[c]
            im = backdrop(cuts[c][3] or color, t); screens(im, films[c][0].next(), films[c][1].next(), t if come and c == 0 else 9)
            if c: flash(im, u)
            words(im, t, length, lines, x, 120); return im
        return frame, [f for p in films for f in p]
    return make


def card(n):
    a, b, body = Film('top', 2.6, 500, TOP, (1280, 720)), Film('bottom', 2.6, 500, LOW, (720, 624)), Thor('drops'); sign = Image.open(f'{DIR}/sign.png').convert('RGBA')
    def frame(i, t, length):
        im = backdrop(GREEN, t); y0, x0 = 820, 785; wide = np.zeros((1080, 1920, 3), np.uint8); wide[:, x0:x0 + 1080] = im[y0:y0 + 1080]
        m.W, m.H = 1920, 1080
        try: body.draw(wide, t / length, a.next(), b.next(), about=(.69, .45), zoom=1.06)
        finally: m.W, m.H = 1080, 1920
        im[y0:y0 + 1080] = wide[:, x0:x0 + 1080]
        k = 1.9 - .9 * over((t - .35) / .3, 1.6)
        if t > .35: s = ready(sign.resize((int(230 * k),) * 2, Image.LANCZOS)); blend(im, s, 540 - s.shape[1] / 2, 170 - s.shape[0] / 2, min(1, (t - .35) / .15))
        words(im, t, 99, [('EMERALD', 116), ('*GARDEN*', 116)], 232, 300)
        words(im, t - .7, 99, [('OUT *12/28/2026*', 84)], 150, 632); words(im, t - 1.1, 99, [('JOIN THE DISCORD FOR MORE INFO', 42, (88, 101, 242), WHITE, WHITE), ('discord.gg/64fM2rACRE', 46)], 120, 762)
        if t > 1.4: f = ImageFont.truetype(FONT.replace('BlackItalic', 'Medium'), 24); p = Image.fromarray(im); ImageDraw.Draw(p).text((540, 34), 'Unofficial fan project. Not affiliated with or endorsed by SEGA.', (214, 240, 224), f, anchor='mm'); im = np.array(p)
        k = max(0, (t - length + .5) / .45); return (im * (1 - ease(k))).astype(np.uint8) if k > 0 else im
    return frame, (a, b)


SHOTS = [(0, play([(113.6, 4.8, TOP, None)], GREEN, [('RUN CLASSIC', 104), ('*SONIC LEVELS*', 104)], 90, False)),
    (2, play([(218.6, 4.8, TOP, None)], (22, 132, 122), [('EVERY ENEMY', 96), ('*DROPS SOMETHING*', 96)], 60)),
    (4, play([(63.6, 2.4, TOP, GREEN), (192.55, 2.4, TOP, PURPLE), (231.35, 2.4, TOP, PINK)], GREEN, [('*51* LEVELS', 104), ('FROM SONIC 1, 2 AND 3', 52, *SUB)], 100)),
    (7, play([(159.75, 7.2, TOP, None)], SUN, [('ONE LAST', 100), ('*SURPRISE*', 100)], 130)),
    (10, play([(298.6, 2.4, GARDEN, None), (304.3, 4.8, GARDEN, None)], BLUE, [('BRING IT HOME.', 96), ('*RAISE YOUR CHAO.*', 96)], 60)),
    (13, play([(359.4, 1.2, GARDEN, PINK), (362.4, 1.2, GARDEN, SUN), (366.4, 1.2, GARDEN, (150, 20, 52)), (369.9, 1.2, GARDEN, (190, 34, 40))], BLUE, [('*10* CHARACTERS', 100)], 60)),
    (15, card), (TOTAL, None)]
m.PLAN[:] = [(round(a * BAR * 60), round(b * BAR * 60), make) for (a, make), (b, _) in zip(SHOTS, SHOTS[1:])]
m.CUT.clear()


def sound(path):
    """The trailer's tune with bars left out, and its small sounds."""
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', f'{DIR}/music.wav', '-f', 'f32le', '-ac', '2', '-ar', str(RATE), '-'], capture_output=True, check=True).stdout
    music = np.frombuffer(raw, np.float32).reshape(-1, 2); n = round(TOTAL * BAR * RATE); out = np.zeros((n, 2)); at, fade = 0, RATE // 60
    for a, b in ((0, 7), (19, 27), (34, 37.5)):
        x = music[round(a * BAR * RATE):round(b * BAR * RATE) + fade].astype(float).copy()
        if at: x[:fade] *= np.linspace(0, 1, fade)[:, None]
        x[-fade:] *= np.linspace(1, 0, fade)[:, None]; i = round(at * BAR * RATE); x = x[:n - i]; out[i:i + len(x)] += x * .85; at += b - a
    rng = np.random.default_rng(5)
    for a, _, _ in m.PLAN[1:]:
        k = RATE // 2; s = np.fft.rfft(rng.standard_normal(k)); f = np.fft.rfftfreq(k, 1 / RATE); x = np.fft.irfft(s / (1 + (300 / np.maximum(f, 1)) ** 4) / (1 + (f / 4500) ** 4), k)
        i = a * RATE // 60 - k // 2; out[i:i + k] += (x / np.abs(x).max() * np.sin(np.pi * np.linspace(0, 1, k) ** 1.6) ** 2 * .2)[:, None]
    k = RATE // 2; out[-k:] *= (np.linspace(1, 0, k) ** 1.5)[:, None]; out = np.tanh(out * 1.1); out *= .8 / np.abs(out).max()
    with wave.open(path, 'wb') as w: w.setnchannels(2); w.setsampwidth(2); w.setframerate(RATE); w.writeframes((out * 32767).astype('<i2').tobytes())


if __name__ == '__main__':
    looks = [round(float(s) * 60) for s in sys.argv[3].split(',')] if len(sys.argv) > 3 else []
    jobs = [(j, [f for f in looks if a <= f < b]) for j, (a, b, _) in enumerate(m.PLAN)]
    if looks: jobs = [x for x in jobs if x[1]]
    if os.environ.get('ONLY') and not looks: jobs = [x for x in jobs if str(x[0]) in os.environ['ONLY'].split(',')]     # the other shots are there already
    with Pool(4) as pool: pool.map(m.run, jobs, 1)
    parts = [f'{DIR}/part{j:02d}.mp4' for j in range(len(m.PLAN))]
    if looks: sys.exit()
    sound(f'{DIR}/sound.wav')
    with open(f'{DIR}/parts.txt', 'w') as f: f.writelines(f"file '{p}'\n" for p in parts)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'concat', '-safe', '0', '-i', f'{DIR}/parts.txt', '-i', f'{DIR}/sound.wav', '-map', '0:v', '-map', '1:a', '-c:v', 'copy', '-c:a', 'aac', '-b:a', '256k', '-movflags', '+faststart', OUT], check=True)
