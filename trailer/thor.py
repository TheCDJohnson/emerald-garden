"""Builds the AYN Thor (light grey, colored buttons) and films it opening. Runs with Blender's Python module (bpy).

    python trailer/thor.py <folder with the screens' pictures> <folder for the frames> <first> <last> [width samples]

Measures are millimeters, taken from straightened photos of the real one: x to the right, y to the hinge, z up, 0 in the
middle of the lower screen's glass. The background stays transparent, trailer/edit.py puts it in.
"""
import bpy, math, os, sys
from mathutils import Vector, Matrix
SCREENS, OUT, FIRST, LAST = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
WIDTH = int(sys.argv[5]) if len(sys.argv) > 5 else 1920
SAMPLES = int(sys.argv[6]) if len(sys.argv) > 6 else 24
FPS, LIT = 60, 84           # the first frame with the screens on
HINGE = Vector((0, 46.5, 3.5))
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene


def material(name, color, rough=0.45, coat=0.0, metal=0.0, spec=0.5):
    m = bpy.data.materials.new(name)
    b = m.node_tree.nodes['Principled BSDF']
    lin = [(c / 255 / 12.92 if c <= 10 else ((c / 255 + .055) / 1.055) ** 2.4) for c in color]
    for key, v in (('Base Color', (*lin, 1)), ('Roughness', rough), ('Metallic', metal), ('Coat Weight', coat), ('Coat Roughness', 0.12), ('Specular IOR Level', spec)):
        b.inputs[key].default_value = v
    return m


SHELL = material('shell', (212, 211, 212), 0.42)
FACE = material('face', (221, 220, 223), 0.24, 0.4)
WELL = material('well', (205, 204, 206), 0.3, 0.4)
DARK = material('dark', (12, 12, 13), 0.5)
STICK = material('stick', (74, 75, 80), 0.6)
PAD = material('pad', (84, 84, 84), 0.5)
BADGE = material('badge', (104, 104, 108), 0.35, metal=0.4)
GLASS = material('glass', (5, 6, 8), 0.06, 1.0)
PRINT = material('print', (250, 250, 250), 0.5)
LINE = material('line', (96, 95, 98), 0.6)
KEYS = dict(X=(22, 48, 150), Y=(18, 112, 86), A=(214, 28, 40), B=(250, 190, 14))
KEYS = {k: material('key' + k, c, 0.25, 0.7) for k, c in KEYS.items()}
lid = bpy.data.objects.new('lid', None); scene.collection.objects.link(lid); lid.location = HINGE


def done(o, mat, parent=None, smooth=True):
    if mat: o.data.materials.append(mat)
    if smooth and o.type == 'MESH':
        for p in o.data.polygons: p.use_smooth = True
        o.modifiers.new('normals', 'WEIGHTED_NORMAL').keep_sharp = True
    if parent: o.parent = parent; o.matrix_parent_inverse = Matrix.Translation(-parent.location)
    return o


def outline(w, h, r, n=14):
    r = min(r, w / 2, h / 2)
    pts = []
    for cx, cy, a in ((w / 2 - r, h / 2 - r, 0), (-w / 2 + r, h / 2 - r, 90), (-w / 2 + r, -h / 2 + r, 180), (w / 2 - r, -h / 2 + r, 270)):
        for i in range(n + 1):
            t = math.radians(a + 90 * i / n); pts.append((cx + r * math.cos(t), cy + r * math.sin(t)))
    return pts


def slab(name, pts, z0, z1, mat, bevel=0.0, at=(0, 0), parent=None, low=None, steps=5):
    """An outline pulled up from z0 to z1 with round edges: [bevel] on top, [low] below."""
    low = bevel if low is None else low
    rings = []
    cx, cy = sum(p[0] for p in pts) / len(pts), sum(p[1] for p in pts) / len(pts)
    w, h = max(p[0] for p in pts) - min(p[0] for p in pts), max(p[1] for p in pts) - min(p[1] for p in pts)
    def ring(inset, z):
        sx, sy = (w - 2 * inset) / w, (h - 2 * inset) / h
        rings.append([(at[0] + cx + (x - cx) * sx, at[1] + cy + (y - cy) * sy, z) for x, y in pts])
    for i in range(steps + 1 if low else 1):
        t = math.pi / 2 * i / steps; ring(low * (1 - math.sin(t)), z0 + low * (1 - math.cos(t)))
    for i in range(steps + 1 if bevel else 1):
        t = math.pi / 2 * i / steps; ring(bevel * (1 - math.cos(t)), z1 - bevel * (1 - math.sin(t)))
    n = len(pts); verts = [v for r in rings for v in r]
    faces = [tuple(reversed(range(n))), tuple(range(len(verts) - n, len(verts)))]
    for k in range(len(rings) - 1):
        for i in range(n): j = (i + 1) % n; faces.append((k * n + i, k * n + j, (k + 1) * n + j, (k + 1) * n + i))
    me = bpy.data.meshes.new(name); me.from_pydata(verts, [], faces); me.update()
    o = bpy.data.objects.new(name, me); scene.collection.objects.link(o)
    return done(o, mat, parent)


def lathe(name, profile, mat, at, parent=None, n=72, mats=None):
    """Turns (radius, height) points around z."""
    verts = [(at[0] + r * math.cos(2 * math.pi * i / n), at[1] + r * math.sin(2 * math.pi * i / n), at[2] + z) for r, z in profile for i in range(n)]
    faces = [(k * n + i, k * n + (i + 1) % n, (k + 1) * n + (i + 1) % n, (k + 1) * n + i) for k in range(len(profile) - 1) for i in range(n)]
    me = bpy.data.meshes.new(name); me.from_pydata(verts, [], faces); me.validate(); me.update()
    o = bpy.data.objects.new(name, me); scene.collection.objects.link(o)
    return done(o, mat, parent)


def disc(name, r, z0, z1, mat, at, bevel=0.3, parent=None): return slab(name, outline(2 * r, 2 * r, r, 16), z0, z1, mat, bevel, at, parent)


def cut(o, cutter):
    m = o.modifiers.new('cut', 'BOOLEAN'); m.operation = 'DIFFERENCE'; m.object = cutter; m.solver = 'EXACT'
    # Before the normals.
    o.modifiers.move(len(o.modifiers) - 1, 0)
    cutter.hide_render = True


def barrel(name, x0, x1, r, mat, parent=None, cap=1.6):
    prof = [(0.001, x0)]
    for i in range(7): t = math.pi / 2 * i / 6; prof.append((r - cap * (1 - math.sin(t)), x0 + cap * (1 - math.cos(t))))
    for i in range(7): t = math.pi / 2 * i / 6; prof.append((r - cap * (1 - math.cos(t)), x1 - cap * (1 - math.sin(t))))
    prof.append((0.001, x1))
    n = 64
    verts = [(x, HINGE.y + r_ * math.cos(2 * math.pi * i / n), HINGE.z + r_ * math.sin(2 * math.pi * i / n)) for r_, x in prof for i in range(n)]
    faces = [(k * n + i, k * n + (i + 1) % n, (k + 1) * n + (i + 1) % n, (k + 1) * n + i) for k in range(len(prof) - 1) for i in range(n)]
    me = bpy.data.meshes.new(name); me.from_pydata(verts, [], faces); me.update()
    o = bpy.data.objects.new(name, me); scene.collection.objects.link(o)
    return done(o, mat, parent)


def words(s, size, at, mat, z, font=True, parent=None):
    c = bpy.data.curves.new('t' + s, 'FONT'); c.body = s; c.size = size; c.align_x = 'CENTER'; c.align_y = 'CENTER'; c.extrude = 0.05
    c.font = bpy.data.fonts.load('/usr/share/fonts/opentype/inter/Inter-Bold.otf', check_existing=True)
    o = bpy.data.objects.new('t' + s, c); scene.collection.objects.link(o); o.location = (*at, z); c.materials.append(mat)
    return o


# ---- the lower half
W, FRONT, BACK = 149, -44.8, 47.5
DEPTH, MID = BACK - FRONT, (BACK + FRONT) / 2
body = slab('body', outline(W, DEPTH, 8), -15, 0, SHELL, 1.6, (0, MID), low=3.4)
slab('seam', outline(W + .12, DEPTH + .12, 8), -10.3, -10.0, LINE, 0, (0, MID))
face = slab('face', outline(145.5, 80.5, 6), -0.6, 0.12, FACE, 0.1, (0, -3.6))
# The raised lip at the front with the badge.
slab('lip', [(-27, -45), (27, -45), (25.6, -36.6), (-25.6, -36.6)], -1, 1.7, SHELL, 0.7)
slab('badgehole', outline(11.8, 4.9, 1.2), 1.0, 1.75, LINE, 0, (0, -40.6))
slab('badge', outline(11.2, 4.3, 1), 1.0, 1.95, BADGE, 0.15, (0, -40.6)); words('AYN', 2.7, (0, -40.6), LINE, 1.93)
for x in (-20.2, 20.2): disc('dot', 2.2, 1, 2.3, FACE, (x, -41), 0.35)
for at, sign in (((-46.7, 30.2), 'a'), ((46.7, 30.6), 'b'), ((-46.7, -35.4), 'c'), ((46.7, -35.4), 'd')):
    disc('ring', 2.75, 0, 0.16, LINE, at, 0); disc('small', 2.5, 0, 1.1, FACE, at, 0.4)
for x in (-59.6, 59.6): slab('slot', outline(11.2, 1.0, .5), 0, 0.17, DARK, 0, (x, -35.2))
disc('mic', .5, 0, .16, DARK, (-47.3, 0.6), 0)

for at, r in (((-57.4, 14.3), 12.3), ((56.2, -14), 12.5)):
    c = disc('wellcut', r, -9, 3, None, at, 0); cut(body, c); cut(face, c)
    lathe('well', [(r + .7, 0.1), (r + .45, .42), (r, .3), (r - .5, -.6), (r - 2.2, -4.4), (r - 4.6, -5.6), (0.01, -5.6)], WELL, (*at, 0))
    lathe('skirt', [(7.4, -5.5), (6.9, -3.9), (5.0, -2.6), (0.01, -2.4)], material('skirt', (150, 158, 166), 0.3), (*at, 0))
    lathe('stem', [(4, -4), (3.4, 1.5), (0.01, 1.5)], DARK, (*at, 0))
    lathe('cap', [(0.01, .9), (5.6, .9), (6.7, 1.5), (7.1, 2.4), (7.1, 3.3), (6.7, 4.2), (6.1, 4.5), (5.8, 4.35), (3, 4.0), (0.01, 3.9)], STICK, (*at, 0))
    # The knurls around the edge.
    for k in range(56):
        a = 2 * math.pi * k / 56
        for z, o in ((2.0, 0), (2.75, .5), (3.5, 0)):
            t = a + o * 2 * math.pi / 56
            bpy.ops.mesh.primitive_uv_sphere_add(segments=6, ring_count=4, radius=.27, location=(at[0] + 7.05 * math.cos(t), at[1] + 7.05 * math.sin(t), z))
            done(bpy.context.object, STICK)

dish = (-55.6, -14.4); disc('dish', 11.1, 0, .25, WELL, dish, .1); 
L, B = 10.2, 4.0
cross = [(B, B), (B, L), (-B, L), (-B, B), (-L, B), (-L, -B), (-B, -B), (-B, -L), (B, -L), (B, -B), (L, -B), (L, B)]
slab('crossgap', [(x * 1.06, y * 1.06) for x, y in cross], .1, .32, DARK, 0, dish)
slab('cross', cross, .2, 3.1, PAD, .55, dish)
for a in range(4):
    t = math.pi / 2 * a; c, s = math.cos(t), math.sin(t)
    slab('arrow', [(x * c - y * s, x * s + y * c) for x, y in ((-1.5, 6.4), (0, 7.9), (1.5, 6.4))], 3.0, 3.14, DARK, 0, dish)
for a in (45, 135):
    t = math.radians(a); c, s = math.cos(t), math.sin(t)
    slab('groove', [(x * c - y * s, x * s + y * c) for x, y in ((-5.2, -.22), (5.2, -.22), (5.2, .22), (-5.2, .22))], 3.0, 3.13, DARK, 0, dish)

plate = (57.5, 15.2); disc('plate', 13.6, 0, .14, LINE, plate, 0); disc('plate2', 13.35, 0, .2, FACE, plate, .05)
for k, (x, y) in dict(X=(0, 8.6), Y=(-8.7, 0), A=(8.7, 0), B=(0, -8.6)).items():
    at = (plate[0] + x, plate[1] + y)
    disc('gap', 4.45, 0, .26, DARK, at, 0); disc('key' + k, 4.15, .1, 3.0, KEYS[k], at, .55); words(k, 4.9, at, PRINT, 2.98)

# The front edge.
def front(name, w, h, x, z, mat, r=None, out=.5):
    o = slab(name, outline(w, h, r or h / 2), -.5, out, mat, .25 if out > .1 else 0)
    o.rotation_euler = (math.pi / 2, 0, 0); o.location = (x, FRONT, z); return o
for name, w, x in (('volume', 20, -38), ('power', 9, -18), ('card', 21, 34)):
    front(name + 'gap', w + .7, 5.1, x, -6.4, LINE, out=.05); front(name, w, 4.4, x, -6.4, SHELL, out=.45)
front('usbrim', 9.6, 3.4, 7.5, -6.6, LINE, out=.06); front('usb', 8.8, 2.6, 7.5, -6.6, DARK, out=.09)
front('jackrim', 6.0, 6.0, 20.3, -6.4, LINE, out=.06); front('jack', 5.0, 5.0, 20.3, -6.4, DARK, out=.1)
for x in (-69, 69): front('strap', 2.6, 3.2, x, -5.5, DARK, .6, out=.09)

# The hinge and the triggers behind it.
for s in (-1, 1): barrel('barrel', min(s * 54.3, s * 76.2), max(s * 54.3, s * 76.2), 6.6, SHELL)
for s in (-1, 1):
    o = slab('shoulder', outline(20, 12, 3.4), -9.4, -2.6, SHELL, 1.4, (s * 66.5, 49.4))
    o = slab('trigger', outline(18, 13, 4), -18, -9.9, SHELL, 2.4, (s * 66.5, 50))

# ---- the upper half. It is built closed, looking down on the lower one.
barrel('middle', -53.9, 53.9, 6.3, SHELL, lid, .4)
T0, T1 = 4.6, 10.8
lid_mid = (FRONT + 40.6) / 2 - .4; lid_deep = 40.6 - FRONT + .8
slab('lid', outline(151, lid_deep, 7), T0, T1, SHELL, 2.6, (0, lid_mid), lid, low=.9)
slab('lidseam', outline(151.12, lid_deep + .12, 7), 6.7, 6.95, LINE, 0, (0, lid_mid), lid)
slab('lidglass', outline(146.6, 80.6, 4.6), T0 - .14, T0 + .5, GLASS, 0, (0, lid_mid - .4), lid, low=.1)


def screen(name, w, h, folder, at, z, parent=None, down=False):
    """A picture that lights by itself. [down] for the one in the lid, which faces the lower one when it is closed."""
    x, y = w / 2, h / 2
    pts = [(-x, -y), (x, -y), (x, y), (-x, y)]
    # Lying open, the lid's upper edge is the one that was at the front.
    uv = [(0, 1), (1, 1), (1, 0), (0, 0)] if down else [(0, 0), (1, 0), (1, 1), (0, 1)]
    me = bpy.data.meshes.new(name); me.from_pydata([(at[0] + a, at[1] + b, z) for a, b in pts], [], [(3, 2, 1, 0) if down else (0, 1, 2, 3)]); me.update()
    layer = me.uv_layers.new()
    for l in me.loops: layer.data[l.index].uv = uv[l.vertex_index]
    o = bpy.data.objects.new(name, me); scene.collection.objects.link(o)
    m = bpy.data.materials.new(name); t = m.node_tree; t.nodes.clear()
    out = t.nodes.new('ShaderNodeOutputMaterial'); mix = t.nodes.new('ShaderNodeAddShader'); glow = t.nodes.new('ShaderNodeEmission'); gloss = t.nodes.new('ShaderNodeBsdfPrincipled')
    gloss.inputs['Base Color'].default_value = (.004, .005, .006, 1); gloss.inputs['Roughness'].default_value = .1; gloss.inputs['Specular IOR Level'].default_value = .16
    img = t.nodes.new('ShaderNodeTexImage'); img.interpolation = 'Cubic'; img.extension = 'EXTEND'
    t.links.new(img.outputs[0], glow.inputs[0]); t.links.new(glow.outputs[0], mix.inputs[0]); t.links.new(gloss.outputs[0], mix.inputs[1]); t.links.new(mix.outputs[0], out.inputs[0])
    o.data.materials.append(m)
    if parent: o.parent = parent; o.matrix_parent_inverse = Matrix.Translation(-parent.location)
    return img, glow, folder


slab('glass', outline(75.6, 65.9, .8), 0, .2, GLASS, .06)
lights = [screen('low', 74.4, 64.8, 'bottom', (0, 0), .215), screen('top', 132.8, 74.7, 'top', (0, lid_mid - .4), T0 - .15, lid, True)]


floor = slab('floor', [(-2000, -2000), (2000, -2000), (2000, 2000), (-2000, 2000)], -19, -18.2, SHELL)
floor.is_shadow_catcher = True
SHADOW = os.environ.get('PASS') == 'shadow'


# ---- light, camera and the move
def area(at, look, size, power, color=(1, 1, 1), shine=True):
    l = bpy.data.lights.new('l', 'AREA'); l.shape = 'RECTANGLE'; l.size, l.size_y = size; l.energy = power; l.color = color
    o = bpy.data.objects.new('l', l); scene.collection.objects.link(o); o.location = at
    o.rotation_euler = (Vector(look) - Vector(at)).to_track_quat('-Z', 'Y').to_euler(); o.visible_camera = False; o.visible_glossy = shine
area((-260, -120, 330), (0, 0, 0), (220, 220), 0.95e6)
area((300, -60, 160), (0, 0, 0), (90, 260), 0.38e6, (1, .95, .86))
area((60, 330, 260), (0, 20, 10), (320, 60), 1.15e6, (.9, 1, .95), False)
world = bpy.data.worlds.new('w'); scene.world = world
world.node_tree.nodes['Background'].inputs[0].default_value = (.62, .7, .68, 1); world.node_tree.nodes['Background'].inputs[1].default_value = .4


def smooth(t): t = max(0, min(1, t)); return t * t * t * (t * (6 * t - 15) + 10)
def key(t, *points):
    """Goes smoothly from one (time, value) to the next."""
    for (a, x), (b, y) in zip(points, points[1:]):
        if t <= b: k = smooth((t - a) / (b - a)); return [p + (q - p) * k for p, q in zip(x, y)]
    return points[-1][1]


cam = bpy.data.cameras.new('cam'); cam.clip_end = 5000; cam.sensor_width = 36
eye = bpy.data.objects.new('cam', cam); scene.collection.objects.link(eye); scene.camera = eye
OPEN = 137


def pose(f):
    t = f / FPS
    # Opens past the end and settles back a little.
    angle = OPEN * smooth((t - .5) / 1.05) + 5 * math.exp(-max(0, t - 1.5) * 6) * math.sin(max(0, t - 1.42) * 11) * (t > 1.42)
    lid.rotation_euler = (-math.radians(angle), 0, 0)
    # turn, height, distance, and the point it looks at
    turn, up, far, lx, ly, lz, focal = key(t, (0, (-38, 30, 640, 0, 6, 0, 62)), (1.75, (-16, 27, 610, 0, 22, 26, 60)), (3.0, (12, 25, 600, 0, 26, 32, 60)), (5.0, (5, 26, 560, 0, 27, 31, 60)))
    cam.shift_x = -.2 * smooth((t - 1.9) / 1.2)
    a, u = math.radians(turn - 90), math.radians(up)
    look = Vector((lx, ly, lz)); eye.location = look + far * Vector((math.cos(a) * math.cos(u), math.sin(a) * math.cos(u), math.sin(u)))
    eye.rotation_euler = (look - eye.location).to_track_quat('-Z', 'Y').to_euler(); cam.lens = focal
    n = f - LIT
    for i, (img, glow, folder) in enumerate(lights):
        on = n - (0 if i else 8)
        if img.image: bpy.data.images.remove(img.image)
        img.image = bpy.data.images.load(os.path.abspath(f'{SCREENS}/{folder}/{max(0, on):04d}.jpg'))
        glow.inputs[1].default_value = 1.05 * max(0, min(1, on / 10))


r = scene.render; r.engine = 'CYCLES'; c = scene.cycles; c.device = 'CPU'; c.samples = SAMPLES; c.use_adaptive_sampling = True; c.adaptive_threshold = .03
c.use_denoising = True; c.denoising_quality = 'FAST'; c.denoising_prefilter = 'FAST'; c.denoiser = 'OPENIMAGEDENOISE'; c.max_bounces = 3; c.diffuse_bounces = 2; c.glossy_bounces = 2; c.transparent_max_bounces = 2; c.caustics_reflective = c.caustics_refractive = False
c.seed = 3
r.film_transparent = True; r.resolution_x = WIDTH; r.resolution_y = WIDTH * 9 // 16; r.use_persistent_data = True
r.image_settings.file_format = 'PNG'; r.image_settings.color_mode = 'RGBA'; r.image_settings.compression = 15
scene.view_settings.view_transform = 'Standard'
if os.environ.get('THREADS'): r.threads_mode = 'FIXED'; r.threads = int(os.environ['THREADS'])
# Two passes, which together are much faster than one: the floor's shadow, small and soft, and the Thor cut out closely.
solid = [o for o in scene.objects if o.type in ('MESH', 'FONT') and o != floor and not o.hide_render]
if SHADOW:
    for o in solid: o.visible_camera = False
else: floor.hide_render = True


def closely():
    """Renders only the part of the picture the Thor is in. The rest stays empty."""
    from bpy_extras.object_utils import world_to_camera_view as see
    bpy.context.view_layer.update()
    at = [see(scene, eye, o.matrix_world @ Vector(p)) for o in solid for p in o.bound_box]
    r.use_border = True; r.use_crop_to_border = False
    r.border_min_x, r.border_max_x = max(0, min(p.x for p in at) - .006), min(1, max(p.x for p in at) + .006)
    r.border_min_y, r.border_max_y = max(0, min(p.y for p in at) - .01), min(1, max(p.y for p in at) + .01)


os.makedirs(OUT, exist_ok=True)
if os.environ.get('PASS') == 'corners':
    # Where the picture on the upper screen lies in each frame, to change it later without filming again.
    import json
    from bpy_extras.object_utils import world_to_camera_view as see
    top, all_ = scene.objects['top'], {}
    for f in range(FIRST, LAST):
        pose(f); bpy.context.view_layer.update()
        at = [see(scene, eye, top.matrix_world @ v.co) for v in top.data.vertices]
        all_[f] = [(p.x * r.resolution_x, (1 - p.y) * r.resolution_y) for p in at]
    json.dump(all_, open(f'{OUT}/corners.json', 'w')); sys.exit()
if os.environ.get('STILL'):
    # One picture with dark screens, and where both screens lie in it. trailer/trailer.py lights them with the recordings.
    # STILL is: turn, height, distance, the point it looks at, focal length, shift to the side, shift up, and the lid's angle.
    import json
    from bpy_extras.object_utils import world_to_camera_view as see
    turn, up, far, lx, ly, lz, cam.lens, cam.shift_x, cam.shift_y, angle = map(float, os.environ['STILL'].split(','))
    lid.rotation_euler = (-math.radians(angle), 0, 0)
    for _, glow, _ in lights: glow.inputs[1].default_value = 0
    a, u = math.radians(turn - 90), math.radians(up)
    look = Vector((lx, ly, lz)); eye.location = look + far * Vector((math.cos(a) * math.cos(u), math.sin(a) * math.cos(u), math.sin(u)))
    eye.rotation_euler = (look - eye.location).to_track_quat('-Z', 'Y').to_euler()
    bpy.context.view_layer.update(); where = {}
    for name in ('low', 'top'):
        o = scene.objects[name]; at = [see(scene, eye, o.matrix_world @ v.co) for v in o.data.vertices]
        where[name] = [(p.x, 1 - p.y) for p in at]
    json.dump(where, open(f'{OUT}/corners.json', 'w'))
    r.filepath = os.path.abspath(f"{OUT}/{'shadow' if SHADOW else 'thor'}.png"); bpy.ops.render.render(write_still=True); sys.exit()
step = int(os.environ.get('STEP', 1))
import time
for f in range(FIRST, LAST, step):
    path = os.path.abspath(f'{OUT}/{f:04d}.png')
    if os.path.exists(path): continue
    began = time.time(); pose(f); SHADOW or closely(); r.filepath = path; bpy.ops.render.render(write_still=True); print('frame', f, '%.1f s' % (time.time() - began), flush=True)
