#include "picture.h"
#include "../genesis/smooth.h"
#include <pthread.h>
#include <stdlib.h>
#include <string.h>

#define FAR 40          // pixels a thing moves at most in one picture. What moves further jumps.
#define UNLIKE 600      // pixels of 38400 that may differ from the console's picture
#define LOOK_AT 4       // one line of so many is compared, others in the next picture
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
        if (!full && !(x & 7) && i + 8 <= width) { // a whole tile, as nearly all are
            uint32_t v;
            memcpy(&v, row, 4);
            x += 8;
            if (!v) memset(out + i, 0, 16);
            else if (t & 0x400) for (int k = 0; k < 8; k++) { int c = v >> (28 - k * 4) & 15; out[i + k] = c ? c | pal : 0; }
            else for (int k = 0; k < 8; k++) { int c = v >> k * 4 & 15; out[i + k] = c ? c | pal : 0; }
            i += 8;
            continue;
        }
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

// A banner across the console's screen is a row of sprites that ends there, while this picture goes on. So the row goes on too,
// with the tiles it repeats. The new pieces stand next to the old ones in the list, for the first ones lie in front.
static void go_on(struct scene *s)
{
    int room = EXTRA_ROWS;
    for (int i = 0; i < s->sprites;) {
        const struct picture_sprite first = s->sprite[i];
        int n = 1, w = first.w;
        while (i + n < s->sprites && w == 32) {
            const struct picture_sprite *p = s->sprite + i + n;
            if (p->a0 != first.a0 || (p->a1 ^ first.a1) & 0xF000 || (p->a2 ^ first.a2) & 0xFC00 || p->x != first.x + n * w) break;
            n++;
        }
        int end = first.x + n * w, turn = 1, at = i;
        i += n;
        if (n < 7 || first.x > 0 || end < SCREEN_W || first.hud || first.a0 & 0x100) continue;
        for (int k = 0; turn < n && k + turn < n; k++) if ((s->sprite[at + k].a2 ^ s->sprite[at + k + turn].a2) & 0x3FF) { turn++; k = -1; }
        if (turn == n) continue;
        // To either side by all the picture has more than the console's: at an end of the level that is on one side only.
        int side = ADV_W - SCREEN_W, left = first.x <= -side ? 0 : (first.x + side + w - 1) / w, right = end >= SCREEN_W + side ? 0 : (SCREEN_W + side - end + w - 1) / w;
        if (left + right > room) continue;
        room -= left + right;
        struct picture_sprite row[MOST_SPRITES];
        memcpy(row, s->sprite + at, n * sizeof *row);
        memmove(s->sprite + at + n + left + right, s->sprite + at + n, (s->sprites - at - n) * sizeof *row);
        for (int k = -left; k < n + right; k++) {
            struct picture_sprite *p = s->sprite + at + left + k;
            *p = row[k < 0 ? (k + left * turn) % turn : k < n ? k : k % turn];
            p->x = first.x + k * w;
        }
        s->sprites += left + right;
        i += left + right;
    }
}

// A number for what a sprite shows. The games copy each pose of a figure to the same tiles, so the tile's number does not tell.
static uint32_t looks(const struct picture_sprite *p, bool one)
{
    bool full = p->a0 & 0x2000;
    int bytes = p->bw / 8 * (full ? 64 : 32), stride = (one ? p->bw / 8 * (full ? 2 : 1) : 32) * 32;
    uint32_t sum = 2166136261u ^ (p->a1 & (p->a0 & 0x100 ? 0 : 0x3000));
    for (int row = 0; row < p->bh / 8; row++) {
        const uint8_t *at = vram + 0x10000 + (((p->a2 & 0x3FF) * 32 + row * stride) & 0x7FFF);
        if (at + bytes > vram + 0x18000) break;
        for (int i = 0; i < bytes; i += 4) { uint32_t v; memcpy(&v, at + i, 4); sum = (sum ^ v) * 16777619u; }
    }
    return sum;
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
    for (int i = 0; picture_smooth && i < s->sprites; i++) s->sprite[i].looks = looks(s->sprite + i, !two);
    if (picture_wide) go_on(s);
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

// Returns whether there are any.
static bool sprites(const struct scene *s, int half, int y, int width, int left, bool hud_too, struct dots *d)
{
    const struct picture_line *l = s->line + y;
    memset(d->color, 0, width * 2);
    memset(d->window, 0, width);
    if (!(l->dispcnt & 0x1000)) return false;
    bool some = false, one = l->dispcnt & 0x40, bitmap = (l->dispcnt & 7) > 2;
    for (int i = 0; i < s->sprites; i++) {
        const struct picture_sprite *p = s->sprite + i;
        int top = p->y - (half ? p->dy / 2 : 0);
        if (y < top || y >= top + p->h) continue;
        int x = p->x - (half ? p->dx / 2 : 0) + left;
        if (hud_too && p->hud) x = p->x + (p->hud == 1 ? 0 : p->hud == 2 ? (width - SCREEN_W) / 2 : width - SCREEN_W);
        if (x >= width || x + p->w <= 0) continue;
        some = true;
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
    return some;
}

// In the console's own window. An edge at the edge of its screen goes on to the sides.
static bool inside(int at, int from, int to, int end)
{
    if (to > end) to = end;
    if (from == to) return false;
    if (from > to) return at >= from || at < to;
    return (at >= from || !from) && (at < to || to == end);
}

// The three parts of a color stand 10 bits apart for this, so that all of them go through at once.
#define EACH(v) ((uint32_t)(v) | (uint32_t)(v) << 10 | (uint32_t)(v) << 20)
static uint32_t apart_of(uint32_t c) { return (c & 31) | (c & 31 << 5) << 5 | (c & 31 << 10) << 10; }
static uint32_t mix(uint16_t a, uint16_t b, int ea, int eb)
{
    uint32_t v = (apart_of(a) * ea + apart_of(b) * eb) >> 4 & EACH(63), over = v & EACH(32);
    v = (v | (over - (over >> 5))) & EACH(31);
    v = v << 3 | (v >> 2 & EACH(7));
    return (v & 255) << 16 | (v >> 2 & 0xFF00) | (v >> 20 & 255);
}

static uint32_t shade(uint16_t c, int how, int by) { return how == 2 ? mix(c, 0x7FFF, 16 - by, by) : how == 3 ? mix(c, 0, 16 - by, 0) : picture_color(c); }

// What lies in front and right behind it, and the same picture in three: what is far away, the level with all that is in front
// of its map, and the sprites. Of each the color's number and the layer it is from.
struct pile { uint16_t top[ADV_W], next[ADV_W], far[ADV_W], front[ADV_W], sprite[ADV_W], top_is[ADV_W], next_is[ADV_W], far_is[ADV_W], front_is[ADV_W], seen[ADV_W]; };

// Puts one more layer on it. These loops are plain so that the compiler can do 8 pixels at a time.
static void put(struct pile *restrict p, const uint16_t *restrict c, int is, bool level, bool layers, int width)
{
    for (int i = 0; i < width; i++) {
        uint16_t on = c[i] ? 0xFFFF : 0;
        p->next[i] = (p->top[i] & on) | (p->next[i] & ~on); p->next_is[i] = (p->top_is[i] & on) | (p->next_is[i] & ~on);
        p->top[i] = (c[i] & on) | (p->top[i] & ~on); p->top_is[i] = (is & on) | (p->top_is[i] & ~on);
    }
    if (!layers) return;
    if (is == OBJ) { for (int i = 0; i < width; i++) p->sprite[i] = c[i] ? c[i] : p->sprite[i]; return; }
    if (level) for (int i = 0; i < width; i++) p->seen[i] |= c[i] ? 0xFFFF : 0;
    for (int i = 0; i < width; i++) {
        uint16_t on = c[i] ? 0xFFFF : 0, near = on & p->seen[i], away = on & ~p->seen[i];
        p->front[i] = (c[i] & near) | (p->front[i] & ~near); p->front_is[i] = (is & near) | (p->front_is[i] & ~near);
        p->far[i] = (c[i] & away) | (p->far[i] & ~away); p->far_is[i] = (is & away) | (p->far_is[i] & ~away);
        p->sprite[i] &= ~near;
    }
}

// The palette, darker or lighter, as many lines in a row need it.
struct shaded { int palette, effect, by; uint32_t rgb[512]; };

static void draw_line(const struct scene *s, const struct scene *w, int half, int y, int width, int left, bool hud, const uint32_t *rgb, struct shaded *shaded, uint32_t *to, uint32_t (*layer)[ADV_W * SCREEN_H])
{
    uint16_t bg[4][ADV_W], shown[ADV_W];
    uint8_t on[ADV_W];
    struct dots d;
    struct pile pile;
    const struct picture_line *l = s->line + y;
    const uint16_t *pal = s->palette[l->palette];
    uint32_t *restrict out = to + y * width, *restrict lb = layer ? layer[0] + y * width : NULL, *restrict lf = layer ? layer[1] + y * width : NULL, *restrict ls = layer ? layer[2] + y * width : NULL;
    int mode = l->dispcnt & 7, order[4], n = 0;
    bool level[4] = {0};
    if (l->dispcnt & 0x80) { for (int i = 0; i < width; i++) { out[i] = 0xF8F8F8; if (layer) { lb[i] = out[i]; lf[i] = ls[i] = 0; } } return; }
    for (int p = 0; p < 4; p++) for (int b = 0; b < 4; b++) {
        if (!(l->dispcnt & 0x100 << b) || (l->bgcnt[b] & 3) != p || (mode == 1 && b == 3) || (mode == 2 && b < 2)) continue;
        if (mode == 0 || (mode == 1 && b < 2)) text(s, w, half, b, y, width, left, bg[b]); else turned(s, w, half, b, y, width, left, bg[b]);
        level[b] = map_of(s, l, b) != NULL;
        order[n++] = b;
    }
    bool some = sprites(s, half, y, width, left, hud, &d);
    bool windows = l->dispcnt & 0xE000, in0 = false, in1 = false;
    if (windows) {
        if (l->dispcnt & 0x2000) in0 = inside(y, l->win_v[0] >> 8, l->win_v[0] & 255, SCREEN_H);
        if (l->dispcnt & 0x4000) in1 = inside(y, l->win_v[1] >> 8, l->win_v[1] & 255, SCREEN_H);
        for (int i = 0; i < width; i++) {
            int x = i - left;
            if (in0 && inside(x, l->win_h[0] >> 8, l->win_h[0] & 255, SCREEN_W)) on[i] = l->win_in & 63;
            else if (in1 && inside(x, l->win_h[1] >> 8, l->win_h[1] & 255, SCREEN_W)) on[i] = l->win_in >> 8 & 63;
            else if (l->dispcnt & 0x8000 && d.window[i]) on[i] = l->win_out >> 8 & 63;
            else on[i] = l->win_out & 63;
            if (hud && d.color[i] && d.hud[i]) on[i] |= 0x10;
        }
        for (int j = 0; j < n; j++) for (int i = 0; i < width; i++) if (!(on[i] >> order[j] & 1)) bg[order[j]][i] = 0;
        for (int i = 0; i < width; i++) if (!(on[i] & 0x10)) d.color[i] = 0;
    }
    memset(&pile, 0, sizeof pile);
    for (int i = 0; i < width; i++) pile.top_is[i] = pile.far_is[i] = BACKDROP;
    // From the back to the front. Of two with the same number a sprite is in front of a background, and a background of a later one.
    for (int p = 3, j = n - 1; p >= 0; p--) {
        for (; j >= 0 && (l->bgcnt[order[j]] & 3) == p; j--) put(&pile, bg[order[j]], order[j], level[order[j]], layer, width);
        if (!some) continue;
        for (int i = 0; i < width; i++) shown[i] = d.prio[i] == p ? d.color[i] : 0;
        put(&pile, shown, OBJ, false, layer, width);
    }
    int effect = l->blend >> 6 & 3, ea = l->alpha & 31, eb = l->alpha >> 8 & 31, by = l->bright & 31;
    ea = ea > 16 ? 16 : ea; eb = eb > 16 ? 16 : eb; by = by > 16 ? 16 : by;
    bool semi = false;
    for (int i = 0; some && i < width; i++) semi |= d.how[i] == SEMI && d.color[i];
    if (!semi && (!effect || !(l->blend & 63))) { // nothing shines through and nothing is darker: the colors as they are
        for (int i = 0; i < width; i++) out[i] = rgb[pile.top[i]];
        for (int i = 0; layer && i < width; i++) lb[i] = rgb[pile.far[i]];
        for (int i = 0; layer && i < width; i++) lf[i] = pile.front[i] ? rgb[pile.front[i]] | (uint32_t)LAYER_LOW << 24 : 0;
    } else {
        if (effect > 1 && (shaded->palette != l->palette || shaded->effect != effect || shaded->by != by)) {
            for (int i = 0; i < 512; i++) shaded->rgb[i] = shade(pal[i], effect, by);
            shaded->palette = l->palette; shaded->effect = effect; shaded->by = by;
        }
        for (int i = 0; i < width; i++) {
            int first = pile.top_is[i], over = windows ? on[i] : 0x3F;
            bool second = first != BACKDROP && l->blend >> (8 + pile.next_is[i]) & 1;
            uint32_t c;
            if (first == OBJ && d.how[i] == SEMI && second) c = mix(pal[pile.top[i]], pal[pile.next[i]], ea, eb);
            else {
                int how = over & 0x20 && l->blend >> first & 1 ? effect : 0;
                if (how == 1) c = second ? mix(pal[pile.top[i]], pal[pile.next[i]], ea, eb) : rgb[pile.top[i]];
                else c = how ? shaded->rgb[pile.top[i]] : rgb[pile.top[i]];
            }
            out[i] = c;
            if (!layer) continue;
            const uint16_t color[2] = {pile.far[i], pile.front[i]}, is[2] = {pile.far_is[i], pile.front_is[i]};
            uint32_t part[2];
            for (int j = 0; j < 2; j++) part[j] = (is[j] == first ? c : over & 0x20 && effect > 1 && l->blend >> is[j] & 1 ? shaded->rgb[color[j]] : rgb[color[j]]) & 0xFFFFFF;
            lb[i] = part[0];
            lf[i] = pile.front[i] ? part[1] | (uint32_t)LAYER_LOW << 24 : 0;
        }
    }
    if (!layer) return;
    if (!some) { memset(ls, 0, width * 4); return; }
    for (int i = 0; i < width; i++) {
        if (!pile.sprite[i]) { ls[i] = 0; continue; }
        uint32_t c = pile.top_is[i] == OBJ ? out[i] : (windows ? on[i] : 0x3F) & 0x20 && effect > 1 && l->blend >> OBJ & 1 ? shade(pal[pile.sprite[i]], effect, by) : rgb[pile.sprite[i]];
        ls[i] = (c & 0xFFFFFF) | (uint32_t)(d.hud[i] ? LAYER_HUD : LAYER_HIGH - d.ring[i] * LAYER_RING) << 24;
    }
}

// A picture to draw. every: only one line of so many, beginning with the line first.
struct job { const struct scene *s, *w; int half, width, left; bool hud; uint32_t *to; uint32_t (*layer)[ADV_W * SCREEN_H]; int first, every; };

static void draw_part(const struct job *j, int from, int to)
{
    uint32_t rgb[512];
    struct shaded shaded = {.palette = -1};
    int have = -1;
    for (int y = from + j->first; y < to; y += j->every) {
        int palette = j->s->line[y].palette;
        if (palette != have) { for (int i = 0; i < 512; i++) rgb[i] = picture_color(j->s->palette[palette][i]); have = palette; }
        draw_line(j->s, j->w, j->half, y, j->width, j->left, j->hud, rgb, &shaded, j->to, j->layer);
    }
}

// The pictures are drawn in strips, by this thread and by two others, because a small processor is too slow with one.
#define STRIP 16 // lines, a multiple of LOOK_AT
#define STRIPS (SCREEN_H / STRIP)
#define HELPERS 2
static struct job jobs[2];
static int job_n, strip_next, strips_left;
static pthread_mutex_t job_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t job_more = PTHREAD_COND_INITIALIZER, job_done = PTHREAD_COND_INITIALIZER;

// With the lock held. Returns when nobody has to begin a strip any more.
static void draw_strips(void)
{
    while (strip_next < job_n * STRIPS) {
        int i = strip_next++;
        pthread_mutex_unlock(&job_lock);
        draw_part(jobs + i / STRIPS, i % STRIPS * STRIP, (i % STRIPS + 1) * STRIP);
        pthread_mutex_lock(&job_lock);
        if (!--strips_left) pthread_cond_signal(&job_done);
    }
}

static void *helper(void *arg)
{
    (void)arg;
    pthread_mutex_lock(&job_lock);
    while (true) { draw_strips(); pthread_cond_wait(&job_more, &job_lock); }
    return NULL;
}

static void draw_jobs(int n)
{
    static bool started;
    if (!started) {
        started = true;
        // Without helpers it only takes longer.
        for (int i = 0; i < HELPERS; i++) { pthread_t t; if (!pthread_create(&t, NULL, helper, NULL)) pthread_detach(t); }
    }
    pthread_mutex_lock(&job_lock);
    job_n = n; strip_next = 0; strips_left = n * STRIPS;
    pthread_cond_broadcast(&job_more);
    draw_strips();
    while (strips_left) pthread_cond_wait(&job_done, &job_lock);
    pthread_mutex_unlock(&job_lock);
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
            if (far >= best) continue;
            best = far; p->dx = dx; p->dy = dy; p->known = true;
            // Another pose lies elsewhere around the same feet, which is no movement: half of it would make the figure jump for one picture.
            if (p->looks == q->looks) continue;
            bool player = p->x < s->px + 40 && p->x + p->w > s->px - 40 && p->y < s->py + 48 && p->y + p->h > s->py - 48;
            p->dx = player ? s->px - w->px : q->dx; p->dy = player ? s->py - w->py : q->dy;
            if (abs(p->dx) > FAR || abs(p->dy) > FAR) p->dx = p->dy = 0;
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
    s->px = n->px; s->py = n->py;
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
    static unsigned turn;
    int first = turn++ % LOOK_AT, unlike = 0;
    jobs[0] = (struct job){s, s, 0, SCREEN_W, 0, false, check, NULL, first, LOOK_AT};
    draw_part(jobs, 0, SCREEN_H);
    for (int y = first; y < SCREEN_H; y += LOOK_AT) for (int i = y * SCREEN_W; i < (y + 1) * SCREEN_W; i++) unlike += LOOK_AT * differs(check[i], real[i]);
    picture_last_unlike = unlike;
    if (unlike > UNLIKE) { picture_count.unlike++; return; }
    s->ok = true;
    int cx = 0, cy = 0;
    bool cut = !before->ok || before->level != s->level;
    for (int i = 0; i < 2; i++) if (map[i].map) { cx = before->map[i].x - map[i].x; cy = before->map[i].y - map[i].y; break; }
    cut |= abs(cx) > FAR || abs(cy) > FAR;
    bool mid = picture_smooth && !cut;
    if (mid) match(s, before, cx, cy);
    jobs[0] = (struct job){s, s, 0, width, s->left, true, whole, picture_layers ? part[0] : NULL, 0, 1};
    if (mid) jobs[1] = (struct job){s, before, 1, width, s->left - (s->left - before->left) / 2, true, middle, picture_layers ? part[1] : NULL, 0, 1};
    draw_jobs(mid ? 2 : 1);
    whole_ok = picture_wide;
    if (picture_layers) apart[0] = (struct layers3){part[0][0], part[0][1], part[0][2], width};
    if (!picture_smooth) return;
    if (!mid) { picture_count.cut++; return; }
    if (picture_layers) apart[1] = (struct layers3){part[1][0], part[1][1], part[1][2], width};
    middle_w = width;
    picture_count.made++;
}

const uint32_t *picture_whole(void) { return whole_ok ? whole : NULL; }
const uint32_t *picture_between(int *width) { *width = middle_w; return middle_w ? middle : NULL; }
const struct layers3 *picture_apart(int between) { return apart[between].width ? &apart[between] : NULL; }
