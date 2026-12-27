"""Puts the teaser together: the app's drifting backdrop, the floor's shadow, the filmed Thor, the title, and the sound.

    python trailer/edit.py <Thor's frames> <shadow's frames> <menu.ogg> <out.mp4> [one frame's number, to only make a picture of it]

TALL=1 makes the upright cut for YouTube Shorts from the same frames. SIGN is the app's sign as a picture. With OLD, NEW and CORNERS
(two sets of the upper screen's pictures, and corners.json from thor.py) the upper screen gets the new pictures without filming again.
"""
import json, math, os, subprocess, sys, tempfile
from multiprocessing import Pool
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter
THOR, SHADOW, MUSIC, OUT = sys.argv[1:5]
TALL = bool(os.environ.get("TALL"))
W, H = (1080, 1920) if TALL else (1920, 1080)
FPS, COUNT, LIT = 60, int(os.environ.get("COUNT", 300)), 84
SIGN = Image.open(os.environ["SIGN"]).convert("RGBA")
OLD, NEW = os.environ.get("OLD"), os.environ.get("NEW")
CORNERS = json.load(open(os.environ["CORNERS"])) if OLD else None
SLANT, SS = .24, 2
YELLOW, RED, BLUE, GREEN, DARK, WHITE = (255, 206, 0), (232, 42, 62), (36, 112, 228), (30, 158, 92), (17, 17, 28), (255, 255, 255)
font = lambda size: ImageFont.truetype('/usr/share/fonts/opentype/inter/InterDisplay-BlackItalic.otf', size * SS)


def mix(a, b, t): return tuple(round(x + (y - x) * t) for x, y in zip(a, b))
def lean(d, x0, y0, x1, y1, color, by=None):
    by = (y1 - y0) * SLANT if by is None else by
    d.polygon([(p * SS, q * SS) for p, q in ((x0 + by, y0), (x1, y0), (x1 - by, y1), (x0, y1))], fill=color)
def over(t, pull=.9): t = min(1, max(0, t)) - 1; return t * t * ((pull + 1) * t + pull) + 1
def ease(t): t = min(1, max(0, t)); return .5 - .5 * math.cos(math.pi * t)


def backdrop(color, t):
    im = Image.new('RGB', (W * SS, H * SS), color); d = ImageDraw.Draw(im)
    x = -H - 260 + t * 60 % 260
    while x < W: lean(d, x, 0, x + 130 + H * SLANT, H, mix(color, WHITE, .1)); x += 260
    def arcs(r, wide, n, sweep, turn):
        cx, cy = (540, 1180) if TALL else (610, 500)
        for i in range(n): a = turn + i * 360 / n; d.arc([(cx - r) * SS, (cy - r) * SS, (cx + r) * SS, (cy + r) * SS], a, a + sweep, mix(color, (0, 0, 0), .13), int(wide * SS))
    arcs(640, 115, 8, 31, t * 12); arcs(445, 38, 3, 84, -t * 20)
    d.polygon([(0, 0), (H * SLANT * SS, 0), (0, H * SS)], fill=mix(color, (0, 0, 0), .22))
    return im


def tile(d, y, h, text, size, box, edge, t, x0):
    """A leaning slab that rushes in from the left and bounces into place."""
    f = font(size); wide = sum(d.textlength(s, f) for s, _ in text) / SS
    x = x0 - (1 - over(t)) * 1300; x1 = x + wide + 2 * 34 + h * SLANT
    if t <= 0: return
    lean(d, x + 7, y + 7, x1 + 7, y + h + 7, (8, 40, 26)); lean(d, x, y, x1, y + h, box)
    lean(d, x, y, x + h * SLANT + 14, y + h, edge)
    p = x + h * SLANT / 2 + 40
    for s, c in text: d.text((p * SS, (y + h / 2) * SS), s, c, f, anchor='lm'); p += d.textlength(s, f) / SS


def linear(im): a = np.asarray(im, np.float32) / 255; return np.where(a <= .04045, a / 12.92, ((a + .055) / 1.055) ** 2.4)
def patch(thor, n):
    """The screens only add their light to the picture, so the difference between two pictures can be added too."""
    on = n - LIT
    if not OLD or on <= 0: return thor
    size = (720, 405); new, old = (linear(Image.open(f'{d}/{on:04d}.jpg').convert('RGB')) for d in (NEW, OLD))
    delta = (new - old) * 1.05 * min(1, on / 10); delta[np.abs(new - old).max(2) < .012] = 0
    rows = []
    for (x, y), (u, v) in zip(CORNERS[str(n)], ((0, 0), (size[0], 0), size, (0, size[1]))): rows += [[x, y, 1, 0, 0, 0, -u * x, -u * y, -u], [0, 0, 0, x, y, 1, -v * x, -v * y, -v]]
    m = np.linalg.svd(np.array(rows, float))[2][-1]; m = (m / m[-1])[:8]
    a = np.asarray(thor).copy(); light = linear(a[..., :3])
    for i in range(3):
        c = Image.fromarray(delta[..., i]).resize(size, Image.BOX).transform(thor.size, Image.PERSPECTIVE, m, Image.BICUBIC, fillcolor=0)
        light[..., i] += np.asarray(c)
    light = np.clip(light, 0, 1); shown = np.where(light <= .0031308, light * 12.92, 1.055 * light ** (1 / 2.4) - .055)
    changed = np.abs(shown * 255 - a[..., :3]).max(2) > 1.5
    a[..., :3][changed] = np.round(shown * 255)[changed]; return Image.fromarray(a)


def put(im, picture, n):
    """The films are wide. In the tall cut the camera's move to the side is taken back, which keeps the Thor in the middle."""
    if not TALL: return picture
    k = min(1, max(0, (n / FPS - 1.9) / 1.2)); side = .2 * 1920 * k * k * k * (k * (6 * k - 15) + 10)
    s, x, y = 1.1, 960 + side, 575
    return picture.transform((W, H), Image.AFFINE, (1 / s, 0, x - W / 2 / s, 0, 1 / s, y - 1200 / s), Image.BICUBIC)


def sign(layer, t, x, y, size):
    if t <= 0: return
    k = max(0, 1.9 + (1 - 1.9) * over(t, 1.6)); s = int(size * k * SS); im = SIGN.resize((s, s), Image.LANCZOS)
    if t < 1: im.putalpha(im.getchannel('A').point(lambda v: int(v * min(1, t * 1.5))))
    layer.alpha_composite(im, (max(0, int(x * SS - s / 2)), max(0, int(y * SS - s / 2))))


def frame(n):
    t = n / FPS
    sweep = ease((n - LIT) / 26)
    im = backdrop(BLUE, t)
    if sweep > 0:
        mask = Image.new('L', im.size, 0); by = H * SLANT
        lean(ImageDraw.Draw(mask), -by, 0, (W + by) * sweep, H, 255); im.paste(backdrop(GREEN, t), (0, 0), mask)
        d = ImageDraw.Draw(im)
        if sweep < 1:  # the two bands that lead it
            for off, c in ((0, YELLOW), (70, RED)):
                x = (W + by) * sweep + off; lean(d, x - by - 1, 0, x + 70, H, c, by)
    im = im.resize((W, H), Image.LANCZOS)
    a = Image.open(f'{SHADOW}/{n:04d}.png').getchannel('A').resize((1920, 1080), Image.BICUBIC).filter(ImageFilter.GaussianBlur(5))
    if TALL:  # the film ends here, the picture does not
        fade = np.clip((1080 - np.arange(1080)) / 90, 0, 1)[:, None]; a = Image.fromarray((np.asarray(a) * fade).astype(np.uint8))
    a = put(im, a, n)
    im.paste((0, 8, 20), (0, 0), a.point(lambda v: int(v * .8)))
    thor = Image.open(f'{THOR}/{n:04d}.png').convert('RGBA'); thor = put(im, patch(thor, n), n); im.paste(thor, (0, 0), thor)
    if n >= 140 or n < 32:
        layer = Image.new('RGBA', (W * SS, H * SS), (0, 0, 0, 0)); d = ImageDraw.Draw(layer)
        if TALL:
            tile(d, 400, 124, [('EMERALD', WHITE)], 106, DARK, RED, (t - 2.4) / .42, 222)
            tile(d, 538, 124, [('GARDEN', YELLOW)], 106, DARK, RED, (t - 2.5) / .42, 189)
            tile(d, 676, 60, [('TWO SCREENS. ONE ADVENTURE.', DARK)], 34, YELLOW, WHITE, (t - 2.8) / .42, 170)
            sign(layer, (t - 2.95) / .3, 540, 245, 290)
        else:
            tile(d, 420, 138, [('EMERALD', WHITE)], 118, DARK, RED, (t - 2.4) / .42, 118)
            tile(d, 574, 138, [('GARDEN', YELLOW)], 118, DARK, RED, (t - 2.5) / .42, 80)
            tile(d, 730, 62, [('TWO SCREENS. ONE ADVENTURE.', DARK)], 35, YELLOW, WHITE, (t - 2.8) / .42, 62)
            sign(layer, (t - 2.95) / .3, 440, 255, 300)
        if n < 32:  # opens like the app's change of page
            by = H * SLANT
            for i, c in enumerate((YELLOW, RED, DARK)):
                back = ease((t / .5 - (2 - i) * .16) / .68)
                if back < 1: lean(d, -by + (W + by) * back, 0, W + 2 * by, H, c, by)
        layer = layer.resize((W, H), Image.LANCZOS); im.paste(layer, (0, 0), layer)
    return im


# ---- sound
RATE = 48000
def sound():
    pcm = subprocess.run(['ffmpeg', '-v', 'error', '-i', MUSIC, '-f', 'f32le', '-ac', '2', '-ar', str(RATE), '-'], capture_output=True, check=True).stdout
    music = np.frombuffer(pcm, np.float32).reshape(-1, 2)
    n = RATE * COUNT // FPS; out = np.zeros((n, 2)); rng = np.random.default_rng(5)
    def put(x, at, gain=1.0):
        i = int(at * RATE); x = x[:n - i]; out[i:i + len(x)] += (x if x.ndim == 2 else x[:, None]) * gain
    def noise(length, low, high):
        k = int(length * RATE); s = np.fft.rfft(rng.standard_normal(k)); f = np.fft.rfftfreq(k, 1 / RATE)
        x = np.fft.irfft(s / (1 + (low / np.maximum(f, 1)) ** 4) / (1 + (f / high) ** 4), k); return x / np.abs(x).max()
    def whoosh(at, length, gain, high=3500): x = noise(length, 300, high); t = np.linspace(0, 1, len(x)); put(x * np.sin(np.pi * t ** 1.6) ** 2, at, gain)
    def click(at, tone, gain):
        t = np.arange(int(.09 * RATE)) / RATE; put(np.sin(2 * np.pi * tone * t) * np.exp(-t * 70) + noise(.09, 900, 7000) * np.exp(-t * 160), at, gain)
    def chime(at, notes, gain):
        for i, f in enumerate(notes):
            t = np.arange(int(1.1 * RATE)) / RATE; put(np.sin(2 * np.pi * f * t + 1.2 * np.exp(-t * 9) * np.sin(4 * np.pi * f * t)) * np.exp(-t * 5) * np.minimum(1, t * 400), at + i * .065, gain)
    whoosh(0, .55, .32); whoosh(.5, 1.0, .3, 2200)
    click(.52, 420, .3); click(1.5, 260, .42)
    chime(LIT / FPS, (587.3, 740, 880, 1174.7), .085); whoosh(LIT / FPS - .05, .5, .25, 6000)
    click(3.2, 330, .3)
    for i in range(3): whoosh((2.3, 2.42, 2.72)[i], .32, .16, 5000)
    # The menu's own tune comes in on a bar's first beat, with the lights.
    bar = 60 / 100 * 4; start = int(8 * bar * RATE); lead = int(.012 * RATE); at = int(LIT / FPS * RATE)
    m = music[start - lead:start - lead + n - at + lead].copy(); m[:lead] *= np.linspace(0, 1, lead)[:, None]; out[at - lead:at - lead + len(m)] += m * .8
    k = int(.55 * RATE); out[-k:] *= (np.linspace(1, 0, k) ** 1.5)[:, None]
    out = np.tanh(out * 1.1); out *= .89 / np.abs(out).max(); return out.astype('<f4')


def raw(n): return frame(n).tobytes()


if __name__ == '__main__':
    if len(sys.argv) > 5: frame(int(sys.argv[5])).save(OUT); sys.exit()
    with tempfile.NamedTemporaryFile(suffix='.f32') as f, Pool(4) as pool:
        f.write(sound().tobytes()); f.flush()
        p = subprocess.Popen(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', f'{W}x{H}', '-r', str(FPS), '-i', '-', '-f', 'f32le', '-ar', str(RATE), '-ac', '2', '-i', f.name,
            '-vf', 'scale=out_color_matrix=bt709:out_range=tv', '-c:v', 'libx264', '-preset', 'slow', '-crf', '15', '-pix_fmt', 'yuv420p', '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709',
            '-c:a', 'aac', '-b:a', '256k', '-movflags', '+faststart', OUT], stdin=subprocess.PIPE)
        for b in pool.imap(raw, range(COUNT), 4): p.stdin.write(b)
        p.stdin.close(); sys.exit(p.wait())
