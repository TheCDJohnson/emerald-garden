#include "picture.h"
#include "../genesis/smooth.h"
#include <stdlib.h>
#include <string.h>

#define FAR 40          // pixels a thing moves at most in one picture. What moves further jumps.
#define UNLIKE 600      // pixels of 38400 that may differ from the console's picture
#define SEMI 1
#define NONE 0xFFFF
#define OBJ 4           // a layer's number: 0 to 3 the backgrounds, then the sprites and what is behind everything
#define BACKDROP 5

struct picture_stats picture_count;
bool picture_wide, picture_layers;
int picture_smooth, picture_last_unlike;

static struct scene scenes[2], *now = &scenes[0], *was = &scenes[1];
static uint32_t whole[ADV_W * SCREEN_H], middle[ADV_W * SCREEN_H], check[SCREEN_W * SCREEN_H], part[2][3][ADV_W * SCREEN_H];
static struct layers3 apart[2];
static bool whole_ok;
static int middle_w;
static const uint8_t *vram;
static struct { bool have; uint16_t a0, a1, a2; } ring_like;

uint32_t picture_color(uint16_t c)
{
    uint32_t r = c & 31, g = c >> 5 & 31, b = c >> 10 & 31;
    return (r << 3 | r >> 2) << 16 | (g << 3 | g >> 2) << 8 | (b << 3 | b >> 2);
}

void picture_forget(void) { now->ok = was->ok = false; whole_ok = false; middle_w = 0; apart[0].width = apart[1].width = 0; ring_like.have = false; }

void picture_line(int y, const uint16_t *io, const uint16_t *palette, bool palette_new, const int32_t affine[2][2])
{
    struct picture_line *l = now->line + y;
    if (!y) now->palettes = 0;
    if (!y || palette_new) memcpy(now->palette[now->palettes++], palette, sizeof now->palette[0]);
    l->palette = now->palettes - 1;
    l->dispcnt = io[0];
    for (int i = 0; i < 4; i++) { l->bgcnt[i] = io[4 + i]; l->h[i] = io[8 + i * 2] & 511; l->v[i] = io[9 + i * 2] & 511; }
    for (int i = 0; i < 2; i++) {
        l->dx[i] = io[0x10 + i * 8]; l->dy[i] = io[0x12 + i * 8];
        l->ax[i] = affine[i][0]; l->ay[i] = affine[i][1];
        l->win_h[i] = io[0x20 + i]; l->win_v[i] = io[0x22 + i];
    }
    l->win_in = io[0x24]; l->win_out = io[0x25]; l->mosaic = io[0x26]; l->blend = io[0x28]; l->alpha = io[0x29]; l->bright = io[0x2A];
}

// v as the smallest step in either direction on a ring of size, a power of two.
static int step(int v, int size) { return ((v + size / 2) & (size - 1)) - size / 2; }

static uint16_t map_tile(const struct level_map *m, int x, int y)
{
    int tx = x >> 3, ty = y >> 3;
    if (tx < 0 || ty < 0 || tx >= m->w * 12 || ty >= m->h * 12) return 0;
    int at = ty / 12 * m->w + tx / 12;
    int block = m->bytes == 1 ? m->map[at] : ((const uint16_t *)m->map)[at];
    return m->tile[block * 144 + ty % 12 * 12 + tx % 12];
}

static const struct level_map *map_of(const struct scene *s, const struct picture_line *l, int bg)
{
    if (!s->level || (l->dispcnt & 7) > 1 || ((l->dispcnt & 7) == 1 && bg > 1)) return NULL;
    uint32_t at = (l->bgcnt[bg] >> 8 & 31) * 0x800;
    for (int i = 0; i < 2; i++) if (s->map[i].map && s->map[i].tiles_at == at) return s->map + i;
    return NULL;
}

static void text(const struct scene *s, const struct scene *w, int half, int bg, int y, int width, int left, uint16_t *out)
{
    const struct picture_line *l = s->line + y, *o = w->line + y;
    const struct level_map *m = map_of(s, l, bg), *mo = half ? map_of(w, o, bg) : NULL;
    int big = l->bgcnt[bg] >> 14, sx = big & 1 ? 512 : 256, sy = big & 2 ? 512 : 256;
    int px, py;
    if (m) {
        px = (m->x & ~7) + (l->h[bg] & 7); py = (m->y & ~7) + (l->v[bg] & 7);
        if (mo) {
            int dx = px - ((mo->x & ~7) + (o->h[bg] & 7)), dy = py - ((mo->y & ~7) + (o->v[bg] & 7));
            if (abs(dx) <= FAR && abs(dy) <= FAR) { px -= dx / 2; py -= dy / 2; }
        }
    } else {
        px = l->h[bg]; py = l->v[bg];
        if (half && o->bgcnt[bg] == l->bgcnt[bg]) {
            // The line of the picture before that showed the same part. Without up and down it is the same line.
            int dy = step(py - o->v[bg], sy);
            if (abs(dy) > FAR) dy = 0;
            int from = y + dy; from = from < 0 ? 0 : from >= SCREEN_H ? SCREEN_H - 1 : from;
            int dx = step(px - w->line[from].h[bg], sx);
            if (abs(dx) <= FAR) px -= dx / 2;
            py -= dy / 2;
        }
    }
    py += y;
    uint32_t chars = (l->bgcnt[bg] >> 2 & 3) * 0x4000, screen = (l->bgcnt[bg] >> 8 & 31) * 0x800;
    bool full = l->bgcnt[bg] & 0x80;
    int x = px - left, one = left || width > SCREEN_W ? s->width[bg] : 0;
    if (one && abs(step(l->h[bg], sx)) > s->moves[bg]) one = 0;
    if (one) x = step(px, sx) - left;
    if (l->bgcnt[bg] & 0x40 && l->mosaic >> 4 & 15) { int k = (l->mosaic >> 4 & 15) + 1; py -= y % k; }
    for (int i = 0; i < width;) {
        uint16_t t;
        if (one) { // a pixel at a time, for its edges need not be those of a tile
            int qx = x < 0 ? -1 - x : x >= one ? 2 * one - 1 - x : x, qy = py & (sy - 1);
            x++;
            t = *(const uint16_t *)(vram + ((screen + (qx >> 8 & sx >> 9) * 0x800 + (qy >> 8) * (sx == 512 ? 0x1000 : 0x800) + (qy >> 3 & 31) * 64 + (qx >> 3 & 31) * 2) & 0xFFFE));
            int fx = (qx & 7) ^ (t & 0x400 ? 7 : 0), fy = (qy & 7) ^ (t & 0x800 ? 7 : 0);
            uint32_t at = chars + (t & 0x3FF) * (full ? 64 : 32) + fy * (full ? 8 : 4) + (full ? fx : fx >> 1);
            int c = at >= 0x10000 ? 0 : full ? vram[at] : vram[at] >> (fx & 1) * 4 & 15;
            out[i++] = c ? c | (full ? 0 : t >> 8 & 0xF0) : 0;
            continue;
        }
        if (m) t = map_tile(m, x, py);
        else {
            int qx = x & (sx - 1), qy = py & (sy - 1);
            uint32_t at = screen + (qx >> 8) * 0x800 + (qy >> 8) * (sx == 512 ? 0x1000 : 0x800) + (qy >> 3 & 31) * 64 + (qx >> 3 & 31) * 2;
            t = *(const uint16_t *)(vram + (at & 0xFFFE));
        }
        int fine = (py & 7) ^ (t & 0x800 ? 7 : 0);
        uint32_t at = chars + (t & 0x3FF) * (full ? 64 : 32) + fine * (full ? 8 : 4);
        if (at >= 0x10000) { do out[i++] = 0; while (++x & 7 && i < width); continue; }
        const uint8_t *row = vram + at;
        int pal = full ? 0 : t >> 8 & 0xF0;
        do {
            int f = (x & 7) ^ (t & 0x400 ? 7 : 0);
            int c = full ? row[f] : row[f >> 1] >> (f & 1) * 4 & 15;
            out[i++] = c ? c | pal : 0;
        } while (++x & 7 && i < width);
    }
    if (l->bgcnt[bg] & 0x40 && l->mosaic & 15) { int k = (l->mosaic & 15) + 1; for (int i = 0; i < width; i++) out[i] = out[i - (i - left % k + k) % k < 0 ? 0 : i - (i - left % k + k) % k]; }
}

static void turned(const struct scene *s, const struct scene *w, int half, int bg, int y, int width, int left, uint16_t *out)
{
    const struct picture_line *l = s->line + y, *o = w->line + y;
    int n = bg - 2, size = 128 << (l->bgcnt[bg] >> 14), cx = l->ax[n], cy = l->ay[n], dx = l->dx[n], dy = l->dy[n];
    if (half && o->bgcnt[bg] == l->bgcnt[bg]) {
        int ex = cx - o->ax[n], ey = cy - o->ay[n];
        if (abs(ex) < FAR << 8 && abs(ey) < FAR << 8) { cx -= ex / 2; cy -= ey / 2; dx = (dx + o->dx[n]) / 2; dy = (dy + o->dy[n]) / 2; }
    }
    uint32_t chars = (l->bgcnt[bg] >> 2 & 3) * 0x4000, screen = (l->bgcnt[bg] >> 8 & 31) * 0x800;
    bool wraps = l->bgcnt[bg] & 0x2000;
    cx -= dx * left; cy -= dy * left;
    for (int i = 0; i < width; i++, cx += dx, cy += dy) {
        int px = cx >> 8, py = cy >> 8;
        if (wraps) { px &= size - 1; py &= size - 1; }
        else if (px < 0 || py < 0 || px >= size || py >= size) { out[i] = 0; continue; }
        uint32_t at = chars + vram[(screen + (py >> 3) * (size >> 3) + (px >> 3)) & 0xFFFF] * 64 + (py & 7) * 8 + (px & 7);
        out[i] = at < 0x10000 ? vram[at] : 0;
    }
}

static const uint8_t SIZES[3][4][2] = {{{8, 8}, {16, 16}, {32, 32}, {64, 64}}, {{16, 8}, {32, 8}, {32, 16}, {64, 32}}, {{8, 16}, {8, 32}, {16, 32}, {32, 64}}};

static bool sprite_of(struct picture_sprite *p, uint16_t a0, uint16_t a1, uint16_t a2)
{
    if ((a0 & 0x300) == 0x200 || a0 >> 14 == 3) return false;
    *p = (struct picture_sprite){.a0 = a0, .a1 = a1, .a2 = a2};
    p->bw = p->w = SIZES[a0 >> 14][a1 >> 14][0];
    p->bh = p->h = SIZES[a0 >> 14][a1 >> 14][1];
    if ((a0 & 0x300) == 0x300) { p->w *= 2; p->h *= 2; }
    p->x = a1 & 511; if (p->x >= 512 - 200) p->x -= 512;
    p->y = a0 & 255; if (p->y >= SCREEN_H) p->y -= 256;
    return true;
}

static void list(struct scene *s, const uint16_t *oam, const struct picture_numbers *n, const struct extra_ring *rings, int ring_n)
{
    s->sprites = 0;
    bool two = !(s->line[0].dispcnt & 0x40);
    int from = n->hud_from, to = n->hud_to;
    for (int i = 0; n->hud_frame && i < 128; i++) {
        struct picture_sprite p;
        if (!sprite_of(&p, oam[i * 4], oam[i * 4 + 1], oam[i * 4 + 2]) || p.w != 64 || p.h != 32 || p.x > 0 || p.y || p.a2 & 0xC00) continue;
        to += (p.a2 & 0x3FF) - n->hud_frame - from;
        from = (p.a2 & 0x3FF) - n->hud_frame;
        break;
    }
    for (int i = 0; i < 128; i++) {
        struct picture_sprite *p = s->sprite + s->sprites;
        if (!sprite_of(p, oam[i * 4], oam[i * 4 + 1], oam[i * 4 + 2]) || p->y + p->h <= 0) continue;
        int tile = p->a2 & 0x3FF;
        p->ring = !two && n->ring_tile && tile == n->ring_tile && p->w == 16 && p->h == 16;
        if (p->ring && !(p->a0 & 0x100)) { ring_like.have = true; ring_like.a0 = p->a0 & 0xFF00; ring_like.a1 = p->a1 & 0xFE00; ring_like.a2 = p->a2; }
        // Score, time and lives stand in the corners, in front of everything.
        if (s->level && !(p->a2 & 0xC00) && !(p->a0 & 0x100) && tile >= from && tile < to && (p->y < 40 || p->y >= 128)) p->hud = p->x + p->w / 2 < 85 ? 1 : p->x + p->w / 2 > 155 ? 3 : 2;
        s->sprites++;
    }
    for (int i = 0; ring_like.have && i < ring_n && i < EXTRA_RINGS; i++) {
        struct picture_sprite *p = s->sprite + s->sprites;
        if (!sprite_of(p, ring_like.a0 | (rings[i].y & 255), ring_like.a1 | (rings[i].x & 511), ring_like.a2)) continue;
        bool there = false;
        for (int k = 0; k < s->sprites && !there; k++) there = s->sprite[k].ring && s->sprite[k].x == p->x && s->sprite[k].y == p->y;
        if (there) continue;
        p->ring = 1;
        s->sprites++;
    }
}

struct dots { uint16_t color[ADV_W]; uint8_t prio[ADV_W], how[ADV_W], hud[ADV_W], ring[ADV_W], window[ADV_W]; };

static void sprites(const struct scene *s, int half, int y, int width, int left, bool hud_too, struct dots *d)
{
    const struct picture_line *l = s->line + y;
    memset(d->color, 0, width * 2);
    memset(d->window, 0, width);
    if (!(l->dispcnt & 0x1000)) return;
    bool one = l->dispcnt & 0x40, bitmap = (l->dispcnt & 7) > 2;
    for (int i = 0; i < s->sprites; i++) {
        const struct picture_sprite *p = s->sprite + i;
        int top = p->y - (half ? p->dy / 2 : 0);
        if (y < top || y >= top + p->h) continue;
        int x = p->x - (half ? p->dx / 2 : 0) + left;
        if (hud_too && p->hud) x = p->x + (p->hud == 1 ? 0 : p->hud == 2 ? (width - SCREEN_W) / 2 : width - SCREEN_W);
        if (x >= width || x + p->w <= 0) continue;
        bool full = p->a0 & 0x2000;
        int tile = p->a2 & 0x3FF, prio = p->a2 >> 10 & 3, pal = full ? 0 : p->a2 >> 8 & 0xF0, mode = p->a0 >> 10 & 3;
        if (bitmap && tile < 512) continue;
        int stride = one ? p->bw / 8 * (full ? 2 : 1) : 32, row = y - top;
        int fx = 0, fy = 0, pa = 256, pc = 0;
        bool turn = p->a0 & 0x100;
        if (turn) {
            const int16_t *m = (const int16_t *)s->oam + (p->a1 >> 9 & 31) * 16;
            pa = m[3]; pc = m[11];
            int ry = row - p->h / 2, rx = -p->w / 2;
            fx = pa * rx + m[7] * ry + (p->bw / 2 << 8); fy = pc * rx + m[15] * ry + (p->bh / 2 << 8);
        }
        for (int k = 0; k < p->w; k++, fx += pa, fy += pc) {
            int px = x + k;
            if (px < 0 || px >= width) continue;
            int u, v;
            if (turn) { u = fx >> 8; v = fy >> 8; if (u < 0 || v < 0 || u >= p->bw || v >= p->bh) continue; }
            else { u = p->a1 & 0x1000 ? p->bw - 1 - k : k; v = p->a1 & 0x2000 ? p->bh - 1 - row : row; }
            uint32_t at = 0x10000 + (((tile + (v >> 3) * stride + (u >> 3) * (full ? 2 : 1)) * 32 + (v & 7) * (full ? 8 : 4) + (full ? u & 7 : (u & 7) >> 1)) & 0x7FFF);
            int c = full ? vram[at] : vram[at] >> (u & 1) * 4 & 15;
            if (!c) continue;
            if (mode == 2) { d->window[px] = 1; continue; }
            if (d->color[px] && d->prio[px] <= prio) continue;
            d->color[px] = 256 | pal | c;
            d->prio[px] = prio;
            d->how[px] = mode == 1 ? SEMI : 0;
            d->hud[px] = hud_too && p->hud;
            d->ring[px] = p->ring;
        }
    }
}

// In the console's own window. An edge at the edge of its screen goes on to the sides.
static bool inside(int at, int from, int to, int end)
{
    if (to > end) to = end;
    if (from == to) return false;
    if (from > to) return at >= from || at < to;
    return (at >= from || !from) && (at < to || to == end);
}

static uint32_t mix(uint16_t a, uint16_t b, int ea, int eb)
{
    int out = 0;
    for (int i = 0; i < 15; i += 5) { int v = ((a >> i & 31) * ea + (b >> i & 31) * eb) >> 4; out |= (v > 31 ? 31 : v) << i; }
    return picture_color(out);
}

static uint32_t shade(uint16_t c, int how, int by) { return how == 2 ? mix(c, 0x7FFF, 16 - by, by) : how == 3 ? mix(c, 0, 16 - by, 0) : picture_color(c); }

static void draw(const struct scene *s, const struct scene *w, int half, int width, int left, bool hud, uint32_t *to, uint32_t (*layer)[ADV_W * SCREEN_H])
{
    static uint16_t bg[4][ADV_W];
    static struct dots d;
    for (int y = 0; y < SCREEN_H; y++) {
        const struct picture_line *l = s->line + y;
        const uint16_t *pal = s->palette[l->palette];
        uint32_t *out = to + y * width, *lb = layer ? layer[0] + y * width : NULL, *lf = layer ? layer[1] + y * width : NULL, *ls = layer ? layer[2] + y * width : NULL;
        int mode = l->dispcnt & 7, order[4], n = 0;
        bool level[4] = {0};
        if (l->dispcnt & 0x80) { for (int i = 0; i < width; i++) { out[i] = 0xF8F8F8; if (layer) { lb[i] = out[i]; lf[i] = ls[i] = 0; } } continue; }
        for (int p = 0; p < 4; p++) for (int b = 0; b < 4; b++) {
            if (!(l->dispcnt & 0x100 << b) || (l->bgcnt[b] & 3) != p || (mode == 1 && b == 3) || (mode == 2 && b < 2)) continue;
            if (mode == 0 || (mode == 1 && b < 2)) text(s, w, half, b, y, width, left, bg[b]); else turned(s, w, half, b, y, width, left, bg[b]);
            level[b] = map_of(s, l, b) != NULL;
            order[n++] = b;
        }
        sprites(s, half, y, width, left, hud, &d);
        bool windows = l->dispcnt & 0xE000, in0 = false, in1 = false;
        if (l->dispcnt & 0x2000) in0 = inside(y, l->win_v[0] >> 8, l->win_v[0] & 255, SCREEN_H);
        if (l->dispcnt & 0x4000) in1 = inside(y, l->win_v[1] >> 8, l->win_v[1] & 255, SCREEN_H);
        int effect = l->blend >> 6 & 3, ea = l->alpha & 31, eb = l->alpha >> 8 & 31, by = l->bright & 31;
        ea = ea > 16 ? 16 : ea; eb = eb > 16 ? 16 : eb; by = by > 16 ? 16 : by;
        for (int i = 0; i < width; i++) {
            int on = 0x3F, x = i - left;
            if (windows) {
                if (in0 && inside(x, l->win_h[0] >> 8, l->win_h[0] & 255, SCREEN_W)) on = l->win_in & 63;
                else if (in1 && inside(x, l->win_h[1] >> 8, l->win_h[1] & 255, SCREEN_W)) on = l->win_in >> 8 & 63;
                else if (l->dispcnt & 0x8000 && d.window[i]) on = l->win_out >> 8 & 63;
                else on = l->win_out & 63;
                if (hud && d.color[i] && d.hud[i]) on |= 0x10;
            }
            int found[6], color[6], k = 0;
            bool sp = d.color[i] && on & 0x10;
            for (int j = 0; j < n; j++) {
                int b = order[j];
                if (sp && d.prio[i] <= (l->bgcnt[b] & 3)) { found[k] = OBJ; color[k++] = d.color[i]; sp = false; }
                if (bg[b][i] && on >> b & 1) { found[k] = b; color[k++] = bg[b][i]; }
            }
            if (sp) { found[k] = OBJ; color[k++] = d.color[i]; }
            found[k] = BACKDROP; color[k++] = 0;
            uint32_t c = 0;
            int first = found[0], how = 0;
            bool semi = first == OBJ && d.how[i] == SEMI, second = k > 1 && l->blend >> (8 + found[1]) & 1;
            if (semi && second) c = mix(pal[color[0]], pal[color[1]], ea, eb);
            else {
                if (on & 0x20 && l->blend >> first & 1) how = effect;
                if (how == 1) c = second ? mix(pal[color[0]], pal[color[1]], ea, eb) : picture_color(pal[color[0]]);
                else c = shade(pal[color[0]], how, by);
            }
            out[i] = c;
            if (!layer) continue;
            // The same in three: what is far away, the level with all that is in front of its map, and the sprites.
            int far = -1, front = -1, spr = -1, last = -1;
            for (int j = 0; j < k; j++) if (found[j] < 4 && level[found[j]]) last = j;
            for (int j = 0; j < k; j++) {
                if (found[j] == OBJ) spr = j;
                else if (found[j] < 4 && (level[found[j]] || j < last)) { if (front < 0) front = j; }
                else if (far < 0) far = j;
            }
            uint32_t part[3];
            int which[3] = {far, front, spr};
            for (int j = 0; j < 3; j++) {
                int at = which[j];
                if (at < 0) part[j] = 0;
                else if (!at) part[j] = c;
                else part[j] = shade(pal[color[at]], on & 0x20 && effect > 1 && l->blend >> found[at] & 1 ? effect : 0, by);
            }
            lb[i] = part[0] & 0xFFFFFF;
            lf[i] = front < 0 ? 0 : (part[1] & 0xFFFFFF) | (uint32_t)LAYER_LOW << 24;
            ls[i] = spr < 0 || (front >= 0 && front < spr) ? 0 : (part[2] & 0xFFFFFF) | (uint32_t)(d.hud[i] ? LAYER_HUD : LAYER_HIGH - d.ring[i] * LAYER_RING) << 24;
        }
    }
}

// Finds where every sprite was one picture ago, by its looks and its place. (cx, cy) is how far the level moved on the screen.
static void match(struct scene *s, const struct scene *w, int cx, int cy)
{
    for (int i = 0; i < s->sprites; i++) {
        struct picture_sprite *p = s->sprite + i;
        p->dx = p->dy = 0; p->known = false;
        if (p->hud) { p->known = true; continue; }
        int best = FAR;
        for (int n = 0; n < w->sprites; n++) {
            const struct picture_sprite *q = w->sprite + n;
            if ((q->a2 ^ p->a2) & 0x3FF || q->w != p->w || q->h != p->h || q->hud) continue;
            int dx = p->x - q->x, dy = p->y - q->y;
            if (abs(dx) > FAR || abs(dy) > FAR) continue;
            // Most things stand in the level or move slowly in it. The rest keep their place on the screen.
            int level = abs(dx - cx) + abs(dy - cy), screen = abs(dx) + abs(dy) + (cx || cy ? 2 : 0), far = level < screen ? level : screen;
            if (far < best) { best = far; p->dx = dx; p->dy = dy; p->known = true; }
        }
    }
    // What is left goes with its neighbor in the list if they touch, for a figure is made of several, or with the level.
    for (int i = 0; i < s->sprites; i++) {
        struct picture_sprite *p = s->sprite + i;
        if (p->known) continue;
        p->dx = cx; p->dy = cy;
        for (int k = i - 1; k <= i + 1; k += 2) {
            if (k < 0 || k >= s->sprites || !s->sprite[k].known || s->sprite[k].hud) continue;
            const struct picture_sprite *q = s->sprite + k;
            if ((q->a2 ^ p->a2) & 0xC00 || q->x > p->x + p->w + 4 || q->x + q->w < p->x - 4 || q->y > p->y + p->h + 4 || q->y + q->h < p->y - 4) continue;
            p->dx = q->dx; p->dy = q->dy;
            break;
        }
    }
}

// mGBA rounds a mixed color in its own way. One step of the console's 32 is the same color.
static bool differs(uint32_t a, uint32_t b)
{
    if ((a & 0xFFFFFF) == (b & 0xFFFFFF)) return false;
    for (int i = 3; i < 24; i += 8) if (abs((int)(a >> i & 31) - (int)(b >> i & 31)) > 1) return true;
    return false;
}

void picture_finish(const uint8_t *v, const uint16_t *oam, const uint32_t *real, bool level, const struct level_map map[2], const struct picture_numbers *n, const struct extra_ring *rings, int ring_n)
{
    struct scene *s = now;
    vram = v;
    whole_ok = false; middle_w = 0; apart[0].width = apart[1].width = 0;
    if (!picture_wide && !picture_layers && !picture_smooth) return;
    now = was; was = s; // this one is the last from here on
    struct scene *before = now;
    s->level = level;
    s->ok = false;
    if (!level) { picture_count.other++; return; }
    for (int y = 0; y < SCREEN_H; y++) if ((s->line[y].dispcnt & 7) > 2) { picture_count.other++; return; }
    for (int i = 0; i < 4; i++) s->width[i] = 0;
    for (int i = 0; i < n->ones; i++) if (n->one[i].level == n->level) { s->width[n->one[i].bg & 3] = n->one[i].width; s->moves[n->one[i].bg & 3] = n->one[i].moves; }
    s->map[0] = map[0]; s->map[1] = map[1];
    memcpy(s->oam, oam, sizeof s->oam);
    list(s, oam, n, rings, ring_n);
    // At an end of the level the picture shows more of the other side instead of nothing.
    s->left = 0;
    int width = SCREEN_W;
    if (picture_wide) {
        const struct level_map *m = map[0].map ? map : map + 1;
        width = ADV_W; s->left = ADV_SIDE;
        if (m->map) {
            int right = m->w * 96 - SCREEN_W - m->x;
            if (right < ADV_SIDE) s->left = ADV_W - SCREEN_W - (right < 0 ? 0 : right);
            if (s->left > m->x) s->left = m->x < 0 ? 0 : m->x;
        }
    }
    draw(s, s, 0, SCREEN_W, 0, false, check, NULL);
    int unlike = 0;
    for (int i = 0; i < SCREEN_W * SCREEN_H; i++) unlike += differs(check[i], real[i]);
    picture_last_unlike = unlike;
    if (unlike > UNLIKE) { picture_count.unlike++; return; }
    s->ok = true;
    draw(s, s, 0, width, s->left, true, whole, picture_layers ? part[0] : NULL);
    whole_ok = picture_wide;
    if (picture_layers) apart[0] = (struct layers3){part[0][0], part[0][1], part[0][2], width};
    if (!picture_smooth) return;
    if (!before->ok || before->level != s->level) { picture_count.cut++; return; }
    int cx = 0, cy = 0;
    for (int i = 0; i < 2; i++) if (map[i].map) { cx = before->map[i].x - map[i].x; cy = before->map[i].y - map[i].y; break; }
    if (abs(cx) > FAR || abs(cy) > FAR) { picture_count.cut++; return; }
    match(s, before, cx, cy);
    draw(s, before, 1, width, s->left - (s->left - before->left) / 2, true, middle, picture_layers ? part[1] : NULL);
    if (picture_layers) apart[1] = (struct layers3){part[1][0], part[1][1], part[1][2], width};
    middle_w = width;
    picture_count.made++;
}

const uint32_t *picture_whole(void) { return whole_ok ? whole : NULL; }
const uint32_t *picture_between(int *width) { *width = middle_w; return middle_w ? middle : NULL; }
const struct layers3 *picture_apart(int between) { return apart[between].width ? &apart[between] : NULL; }
