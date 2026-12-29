// Draws the picture halfway between two of the console's, so that a 120 Hz screen has something new to show every time.
// Included in BlastEm's vdp.c after wide.c (genesis/blastem.patch). The game runs exactly as before and knows nothing of this.
//
// The console draws two scrolling layers and a list of sprites. All three are noted for every picture. At the last line, before
// the game changes video memory for its next picture, the scene is drawn once more with everything moved half of the way back to
// where it was. Nothing is blended, so the picture stays sharp.
//
// To be sure that this drawing understands the scene, it also draws the picture the console just made and compares the two.
// When they differ, or at a cut, there is no picture in between and the screen shows the real one twice.
#include "smooth.h"

#define SMOOTH_H 224
#define SMOOTH_UNLIKE 700      // of 71680 pixels. More than this and the drawing does not know what the game does
#define SMOOTH_FAR 40          // the most a layer or a sprite moves in one picture. More is a cut
#define SMOOTH_NONE INT32_MIN
#define LAYERS_UNLIKE 6000     // for the layers a small fault is better than a picture that goes flat for a moment

struct smooth_line { int ha, hb, va, vb; pixel_t colors[64]; uint8_t shown, backdrop; };
struct smooth_sprite { int x, y, w, h, word, dx, dy, raw; uint8_t known, hud; };
struct smooth_scene {
    struct smooth_line line[SMOOTH_H];
    struct smooth_sprite sprite[MAX_SPRITES_FRAME];
    int sprites, wide, left, ok;
};

static int smooth_on, smooth_lines, smooth_width, smooth_turn;
static struct smooth_scene smooth_scenes[2], *smooth_now = smooth_scenes, *smooth_was = smooth_scenes + 1;
static pixel_t smooth_real[SMOOTH_H * WIDE_NATIVE];
static pixel_t smooth_pixels[WIDE_W * SMOOTH_H];
static struct smooth_stats smooth_count;
static struct wide_config layers_config;
static pixel_t layers_pixels[2][3][WIDE_W * SMOOTH_H];
static struct layers layers_made[2];
static pixel_t (*layers_to)[WIDE_W * SMOOTH_H];  // where smooth_draw also puts the three layers, or NULL

__attribute__((visibility("default"))) void smooth_setup(int on) { smooth_on = on; smooth_lines = smooth_width = 0; smooth_scenes[0].ok = smooth_scenes[1].ok = 0; }
__attribute__((visibility("default"))) const uint32_t *smooth_frame(int *width) { *width = smooth_width; return smooth_width ? smooth_pixels : NULL; }
__attribute__((visibility("default"))) const struct smooth_stats *smooth_counts(void) { return &smooth_count; }

__attribute__((visibility("default"))) void layers_setup(const struct wide_config *config)
{
    layers_config = config ? *config : (struct wide_config){0};
    layers_made[0].width = layers_made[1].width = 0;
}
__attribute__((visibility("default"))) const struct layers *layers_frame(int between) { return layers_made[!!between].width ? layers_made + !!between : NULL; }

// Whether Sonic can stand on or run into the block at a place in the level, on either side of a loop.
static int layers_solid(int x, int y)
{
    const struct wide_config keep = wide;
    wide = layers_config;
    uint32_t word = 0, chunk;
    if (x >= 0) {
        if (wide.big_chunks) {
            chunk = wide_big(x, y, 0);
            if (chunk) word = wide_piece(((chunk - 1) & 0x7F) * 512 + (y >> 4 & 15) * 32 + (x >> 4 & 15) * 2) & 0x6000;
        } else {
            if (wide.row_mask) {
                uint32_t row = wide_ram16(wide.layout + 8 + (y >> 5 & wide_ram16(wide.row_mask)));
                chunk = x >> 7 < (int)wide_ram16(wide.layout) ? wide_ram8(row + (x >> 7)) : 0;
            } else chunk = wide_ram8(wide.layout + (y >> 7 & 15) * 256 + (x >> 7 & 0x7F));
            word = wide_ram16(chunk * 128 + (y & 0x70) + (x >> 3 & 0xE)) & 0xF000;
        }
    }
    wide = keep;
    return word != 0;
}

static void layers_give(int between, int width)
{
    pixel_t (*p)[WIDE_W * SMOOTH_H] = layers_pixels[between];
    layers_made[between] = (struct layers){p[0], p[1], p[2], width};
}

// v as the smallest step in either direction on a ring of size, a power of two.
static int smooth_step(int v, int size) { return ((v + size / 2) & (size - 1)) - size / 2; }
static int smooth_abs(int v) { return v < 0 ? -v : v; }
static int smooth_row(int line) { return line < 0 ? 0 : line >= SMOOTH_H ? SMOOTH_H - 1 : line; }

static void smooth_list(vdp_context *c, struct smooth_scene *s)
{
    uint32_t table = (c->regs[REG_SAT] << 9) & 0xFC00;
    s->sprites = 0;
    for (int i = 0; s->sprites < MAX_SPRITES_FRAME; ) {
        uint32_t at = table + i * 8, size = c->vdpmem[at + 2];
        struct smooth_sprite *p = s->sprite + s->sprites++;
        int x = wide_vram16(c, at + 6);
        p->raw = wide.ram ? x : x & 0x1FF; // 0 hides the sprites after it
        p->x = (s->wide ? (int16_t)x : x & 0x1FF) - 128;
        p->y = (int)(wide_vram16(c, at) & 0x1FF) - 128;
        p->w = ((size >> 2 & 3) + 1) * 8;
        p->h = ((size & 3) + 1) * 8;
        p->word = wide_vram16(c, at + 4);
        p->dx = p->dy = p->known = 0;
        // The numbers stand in two corners, in front of everything. Rings and enemies there are not.
        int sx = p->x + s->left;
        p->hud = (p->word & 0x8000) && ((sx >= 12 && sx < 120 && p->y >= 4 && p->y + p->h <= 60) || (sx >= 12 && sx < 90 && p->y >= 196));
        i = c->vdpmem[at + 3] & 0x7F;
        if (!i || i >= MAX_SPRITES_FRAME) break;
    }
}

// One layer in one line. where is the place of the leftmost pixel in the plane, or in the level's map outside the console's screen.
static void smooth_layer(vdp_context *c, uint32_t plane, int x, int y, int from, int to, int map, int map_y, int layer, uint8_t *out)
{
    for (int i = from; i < to; ) {
        int px, py = y;
        uint32_t word;
        if (map != SMOOTH_NONE && (!layer || wide_back_has(map + i, map_y))) {
            px = map + i;
            py = map_y;
            word = px < 0 ? 0 : wide_map(px, py, layer);
        } else {
            px = x + i;
            word = wide_vram16(c, plane + (y >> 3 & 31) * 128 + (px >> 3 & 63) * 2);
        }
        uint32_t at = ((word & 0x7FF) * 32 + ((word & 0x1000 ? ~py : py) & 7) * 4) & 0xFFFF;
        uint32_t row = (uint32_t)c->vdpmem[at] << 24 | c->vdpmem[at + 1] << 16 | c->vdpmem[at + 2] << 8 | c->vdpmem[at + 3];
        uint32_t high = word >> 9 & 0x70;
        for (int bit = px & 7; bit < 8 && i < to; bit++, i++) {
            uint32_t color = row >> (word & 0x800 ? bit : 7 - bit) * 4 & 0xF;
            out[i] = color ? color | high : 0;
        }
    }
}

// The sprites in one line, with the console's limits inside its own screen.
static void smooth_sprites(vdp_context *c, const struct smooth_scene *s, int half, int line, int left, int width, uint8_t *out, uint8_t *rings)
{
    int count = 0, dots = 0, masked = 0;
    for (const struct smooth_sprite *p = s->sprite, *end = p + s->sprites; p < end; p++) {
        int y = p->y - (half ? p->dy / 2 : 0);
        if (line < y || line >= y + p->h) continue;
        if (!p->raw && count) masked = 1;
        int full = masked || count >= MAX_SPRITES_LINE || dots >= WIDE_NATIVE;
        int fits = WIDE_NATIVE - dots;
        count++;
        dots += p->w;
        int x = p->x - (half ? p->dx / 2 : 0);
        int row = p->word & 0x1000 ? p->h - 1 - (line - y) : line - y;
        int ring = layers_config.rings && (unsigned)((p->word & 0x7FF) - layers_config.rings) < RING_TILES;
        for (int px = x < -left ? -left : x; px < x + p->w && px < width - left; px++) {
            if (px >= 0 && px < WIDE_NATIVE && (full || px - x >= fits)) continue;
            if (out[px + left]) continue;
            int col = p->word & 0x800 ? p->w - 1 - (px - x) : px - x;
            out[px + left] = wide_tile(c, (p->word & 0xE000) | ((p->word + col / 8 * (p->h / 8) + row / 8) & 0x7FF), col, row);
            if (p->hud && out[px + left]) out[px + left] |= 0x80;
            rings[px + left] = ring;
        }
    }
}

// How far a layer moved, halved, at the line of the new picture that shows the same part of the layer.
static int smooth_half(const struct smooth_scene *s, const struct smooth_scene *was, int line, int up, int back)
{
    const struct smooth_line *a = s->line + smooth_row(line - up / 2), *b = was->line + smooth_row(line + up - up / 2);
    int d = back ? smooth_step(a->hb - b->hb, 512) : smooth_step(a->ha - b->ha, 512);
    return smooth_abs(d) > SMOOTH_FAR ? 0 : d / 2;
}

static int smooth_up(int now, int was)
{
    int d = smooth_step(now - was, 256);
    return smooth_abs(d) > SMOOTH_FAR ? 0 : d;
}

// Draws the scene as the console did, or halfway back to was.
static void smooth_draw(vdp_context *c, const struct smooth_scene *s, const struct smooth_scene *was, int half, pixel_t *to, int width, int left)
{
    uint32_t plane_a = (c->regs[REG_SCROLL_A] & 0x38) << 10, plane_b = (c->regs[REG_SCROLL_B] & 7) << 13;
    uint8_t a[WIDE_W], b[WIDE_W], sprites[WIDE_W], rings[WIDE_W];
    for (int y = 0; y < SMOOTH_H; y++) {
        const struct smooth_line *l = s->line + y, *w = was->line + y;
        pixel_t *out = to + y * width, backdrop = l->colors[l->backdrop];
        pixel_t *la = layers_to ? layers_to[0] + y * width : NULL, *fr = layers_to ? layers_to[1] + y * width : NULL, *sr = layers_to ? layers_to[2] + y * width : NULL;
        if (!l->shown) { for (int i = 0; i < width; i++) { out[i] = backdrop; if (la) { la[i] = backdrop; fr[i] = sr[i] = 0; } } continue; }
        int up_a = half ? smooth_up(l->va, w->va) : 0, up_b = half ? smooth_up(l->vb, w->vb) : 0;
        int half_a = half ? smooth_half(s, was, y, up_a, 0) : 0, half_b = half ? smooth_half(s, was, y, up_b, 1) : 0;
        // The line of the new picture with the same part of each layer.
        int ya = smooth_row(y - up_a / 2), yb = smooth_row(y - up_b / 2);
        int xa = -(s->line[ya].ha - half_a), xb = -(s->line[yb].hb - half_b);
        int ra = y + l->va - up_a / 2, rb = y + l->vb - up_b / 2;
        memset(sprites, 0, width);
        smooth_sprites(c, s, half, y, left, width, sprites, rings);
        // From the middle to the sides: video memory for the console's own screen, the level's map beyond it.
        smooth_layer(c, plane_a, xa - left, ra, left, left + WIDE_NATIVE, SMOOTH_NONE, 0, 0, a);
        if (width > WIDE_NATIVE) {
            int map = wide_at[ya].camera + half_a - left, row = wide_at[y].ya - up_a / 2;
            smooth_layer(c, 0, 0, 0, 0, left, map, row, 0, a);
            smooth_layer(c, 0, 0, 0, left + WIDE_NATIVE, width, map, row, 0, a);
        }
        smooth_layer(c, plane_b, xb - left, rb, left, left + WIDE_NATIVE, SMOOTH_NONE, 0, 128, b);
        if (width > WIDE_NATIVE && wide.mirrored >> (wide_ram8(wide.zone_at) & 31) & 1) {
            for (int i = 0; i < left; i++) b[i] = b[2 * left - 1 - i];
            for (int i = left + WIDE_NATIVE; i < width; i++) b[i] = b[2 * (left + WIDE_NATIVE) - 1 - i];
        } else if (width > WIDE_NATIVE) {
            int back = wide_at[yb].back;
            int map = back < 0 ? SMOOTH_NONE : back + half_b - left, row = back < 0 ? 0 : wide_at[y].yb - up_b / 2;
            smooth_layer(c, plane_b, xb - left, rb, 0, left, map, row, 128, b);
            smooth_layer(c, plane_b, xb - left, rb, left + WIDE_NATIVE, width, map, row, 128, b);
        }
        // Where this line is in the level.
        int level_x = 0, level_y = 0, thin = 0, cell = INT32_MIN;
        if (la) {
            level_x = wide_nearest(layers_config.ram[layers_config.camera_x >> 1], xa, 512) - left;
            level_y = wide_nearest((int16_t)layers_config.ram[layers_config.camera_y >> 1] + y, ra, 256);
        }
        for (int i = 0; i < width; i++) {
            uint32_t sp = sprites[i], pa = a[i], pb = b[i];
            uint32_t p = sp & 0x40 ? sp : pa & 0x40 ? pa : pb & 0x40 ? pb : sp ? sp : pa ? pa : pb;
            out[i] = p ? l->colors[p & 0x3F] : backdrop;
            if (la) {
                la[i] = pb ? l->colors[pb & 0x3F] : backdrop;
                // Parts of the background in front of the level belong to the level.
                uint32_t f = pb & 0x40 && !(pa & 0x40) ? pb : pa;
                if ((level_x + i) >> 4 != cell) { cell = (level_x + i) >> 4; thin = layers_solid(level_x + i, level_y) ? 0 : LAYER_THIN; }
                fr[i] = f ? (l->colors[f & 0x3F] & 0xFFFFFF) | (uint32_t)((f & 0x40 ? LAYER_HIGH : LAYER_LOW) - thin) << 24 : 0;
                sr[i] = sp ? (l->colors[sp & 0x3F] & 0xFFFFFF) | (uint32_t)(sp & 0x80 ? LAYER_HUD : sp & 0x40 ? LAYER_HIGH - rings[i] * LAYER_RING : LAYER_LOW + rings[i] * LAYER_RING) << 24 : 0;
            }
        }
    }
}

// Finds where every sprite was one picture ago. The game writes its list anew each time, so there is nothing to tell them by but
// their looks and places. (cx, cy) is how far the level moved on the screen.
static void smooth_match(struct smooth_scene *s, const struct smooth_scene *was, int cx, int cy)
{
    for (int i = 0; i < s->sprites; i++) {
        struct smooth_sprite *p = s->sprite + i;
        // Numbers at the top of the screen: the same place in the list and on the screen.
        const struct smooth_sprite *q = was->sprite + i;
        if (i < was->sprites && q->x == p->x && q->y == p->y && q->w == p->w && q->h == p->h) { p->known = 1; continue; }
        int best = SMOOTH_FAR, moved = cx || cy;
        for (int n = 0; n < was->sprites; n++) {
            q = was->sprite + n;
            if (q->word != p->word || q->w != p->w || q->h != p->h) continue;
            int dx = p->x - q->x, dy = p->y - q->y;
            if (smooth_abs(dx) > SMOOTH_FAR || smooth_abs(dy) > SMOOTH_FAR) continue;
            // Most things stand in the level or move slowly in it. The rest keep their place on the screen.
            int level = smooth_abs(dx - cx) + smooth_abs(dy - cy), screen = smooth_abs(dx) + smooth_abs(dy) + (moved ? 2 : 0);
            int far = level < screen ? level : screen;
            if (far < best) { best = far; p->dx = dx; p->dy = dy; p->known = 1; }
        }
    }
    // What is left changed its looks. It is mostly one figure in several parts, which must move as one: compare the middles.
    for (int i = 0; i < s->sprites; ) {
        int end = i + 1, x0 = s->sprite[i].x, y0 = s->sprite[i].y, x1 = x0 + s->sprite[i].w, y1 = y0 + s->sprite[i].h, unknown = !s->sprite[i].known;
        for (; end < s->sprites; end++) {
            const struct smooth_sprite *p = s->sprite + end;
            if (((p->word ^ s->sprite[i].word) & 0x6000) || p->x > x1 + 4 || p->x + p->w < x0 - 4 || p->y > y1 + 4 || p->y + p->h < y0 - 4) break;
            if (p->x < x0) x0 = p->x;
            if (p->y < y0) y0 = p->y;
            if (p->x + p->w > x1) x1 = p->x + p->w;
            if (p->y + p->h > y1) y1 = p->y + p->h;
            unknown |= !p->known;
        }
        if (unknown) {
            int best = SMOOTH_FAR, dx = cx, dy = cy;
            for (int n = 0; n < was->sprites; ) {
                const struct smooth_sprite *q = was->sprite + n;
                int qx0 = q->x, qy0 = q->y, qx1 = q->x + q->w, qy1 = q->y + q->h, m = n + 1;
                for (; m < was->sprites; m++) {
                    const struct smooth_sprite *r = was->sprite + m;
                    if (((r->word ^ q->word) & 0x6000) || r->x > qx1 + 4 || r->x + r->w < qx0 - 4 || r->y > qy1 + 4 || r->y + r->h < qy0 - 4) break;
                    if (r->x < qx0) qx0 = r->x;
                    if (r->y < qy0) qy0 = r->y;
                    if (r->x + r->w > qx1) qx1 = r->x + r->w;
                    if (r->y + r->h > qy1) qy1 = r->y + r->h;
                }
                int ex = (x0 + x1 - qx0 - qx1) / 2, ey = (y0 + y1 - qy0 - qy1) / 2, far = smooth_abs(ex) + smooth_abs(ey);
                if (!((q->word ^ s->sprite[i].word) & 0x6000) && far < best) { best = far; dx = ex; dy = ey; }
                n = m;
            }
            for (int n = i; n < end; n++) { s->sprite[n].dx = dx; s->sprite[n].dy = dy; s->sprite[n].known = 1; }
        }
        i = end;
    }
}

static void smooth_finish(vdp_context *c)
{
    struct smooth_scene *s = smooth_now, *was = smooth_was;
    s->wide = wide_lines == WIDE_H;
    s->left = s->wide ? wide_left : 0;
    smooth_list(c, s);
    smooth_draw(c, s, s, 0, smooth_pixels, WIDE_NATIVE, 0);
    int unlike = 0;
    for (int i = 0; i < SMOOTH_H * WIDE_NATIVE; i++) unlike += smooth_pixels[i] != smooth_real[i];
    s->ok = unlike <= SMOOTH_UNLIKE;
    int layers = layers_config.ram && unlike <= LAYERS_UNLIKE && (layers_config.ram[layers_config.mode_at >> 1] >> (layers_config.mode_at & 1 ? 0 : 8) & 0xFF) == layers_config.mode;
    if (layers) {
        layers_to = layers_pixels[0];
        smooth_draw(c, s, s, 0, smooth_pixels, s->wide ? WIDE_W : WIDE_NATIVE, s->left);
        layers_to = NULL;
        layers_give(0, s->wide ? WIDE_W : WIDE_NATIVE);
    }
    smooth_was = s;
    smooth_now = was;
    if (!s->ok) { smooth_count.unlike++; return; }
    if (!smooth_on) return;
    if (!was->ok || was->wide != s->wide) { smooth_count.cut++; return; }
    int middle = SMOOTH_H / 2;
    int cx = smooth_step(s->line[middle].ha - was->line[middle].ha, 512), cy = -smooth_step(s->line[middle].va - was->line[middle].va, 256);
    if (smooth_abs(cx) > SMOOTH_FAR || smooth_abs(cy) > SMOOTH_FAR) { smooth_count.cut++; return; }
    smooth_match(s, was, cx, cy);
    int width = s->wide ? WIDE_W : WIDE_NATIVE;
    if (layers) layers_to = layers_pixels[1];
    smooth_draw(c, s, was, 1, smooth_pixels, width, s->wide ? s->left - (s->left - was->left) / 2 : 0);
    layers_to = NULL;
    if (layers) layers_give(1, width);
    smooth_width = width;
    smooth_count.made++;
}

static void smooth_line(vdp_context *c, int line)
{
    if ((!smooth_on && !layers_config.ram) || line < 0 || line >= SMOOTH_H) return;
    if (line == 0) {
        smooth_lines = smooth_width = 0;
        layers_made[0].width = layers_made[1].width = 0;
        if (smooth_on == 2 && (++smooth_turn & 1)) smooth_lines = -1;
    }
    if (line != smooth_lines) return;
    // Only what a level uses: 320 pixels, planes of 64 x 32 tiles that move up and down in one piece, no window and no shadows.
    if (!(c->regs[REG_MODE_4] & BIT_H40) || (c->regs[REG_MODE_4] & BIT_HILIGHT) || c->double_res || (c->regs[REG_SCROLL] & 0x33) != 1
        || (c->regs[REG_MODE_3] & BIT_VSCROLL) || c->regs[REG_WINDOW_H] || c->regs[REG_WINDOW_V] || c->inactive_start != SMOOTH_H) {
        smooth_lines = -1;
        smooth_was->ok = 0;
        smooth_count.other++;
        return;
    }
    uint32_t scroll = (c->regs[REG_HSCROLL] & 0x3F) << 10;
    int mode = c->regs[REG_MODE_3] & 3;
    if (mode == 3) scroll += line * 4; else if (mode == 2) scroll += (line & ~7) * 4;
    struct smooth_line *l = smooth_now->line + line;
    l->ha = wide_vram16(c, scroll);
    l->hb = wide_vram16(c, scroll + 2);
    l->va = c->vsram[0];
    l->vb = c->vsram[1];
    l->shown = !!(c->regs[REG_MODE_2] & BIT_DISP_EN);
    l->backdrop = c->regs[REG_BG_COLOR] & 0x3F;
    memcpy(l->colors, c->colors, sizeof l->colors);
    memcpy(smooth_real + line * WIDE_NATIVE, c->output + BORDER_LEFT, WIDE_NATIVE * sizeof(pixel_t));
    if (++smooth_lines == SMOOTH_H) smooth_finish(c);
}
