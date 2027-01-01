#include "tiny_view.h"
#include "tiny_scenery.h"

#include <mgba/core/core.h>
#include <mgba/internal/gba/gba.h>
#include <mgba/internal/gba/io.h>
#include <mgba-util/image.h>

#include <string.h>
#undef IN // Windows has one of its own

enum {
    PAGE_X = 174, PAGE_W = TINY_WIDTH - PAGE_X,      // where the page begins in the console's picture
    SHOP_TILE = 0x139, SHOP_COLORS = 15, SHOP_W = 48, // a piece of the shop's box, which slides in from the left
    MENU_X = 57, MENU_W = 128,
    SCENERY = 0x1F83, PAGE = 0x1E02,                  // how the garden sets the console's layers 3 and 2
};

struct look {
    const uint16_t *vram, *oam, *palette, *io;
    uint32_t *to;
    int stride, w, h;
    bool clear; // leaves out that the console fades to white or black
};

static struct look look_at(struct mCore *core)
{
    struct GBA *gba = core->board;
    return (struct look){.vram = gba->video.vram, .oam = gba->video.oam.raw, .palette = gba->video.palette, .io = gba->memory.io};
}

static bool scenery(const struct look *l) { return l->io[GBA_REG(BG3CNT)] == SCENERY && l->io[GBA_REG(BG2CNT)] == PAGE && (l->io[GBA_REG(DISPCNT)] & 0x1C07) == 0x1C00; }

bool tiny_in_garden(struct mCore *core, const struct tiny_numbers *n)
{
    struct look l = look_at(core);
    uint32_t screen = core->busRead32(core, n->screen);
    return (screen == n->garden || screen == n->leaving) && scenery(&l);
}

static int mix(int a, int b, int by) { return a + (b - a) * by / 16; }

// A color of the palette, lighter or darker as the console makes it for a layer (its bit in the register).
static uint32_t color(const struct look *l, int place, int layer)
{
    int c = l->palette[place], how = l->io[GBA_REG(BLDCNT)], by = l->clear ? 0 : l->io[GBA_REG(BLDY)] & 31;
    if (by > 16) by = 16;
    if (by && how & 0x80 && how >> layer & 1) {
        int end = how & 0x40 ? 0 : 31;
        c = mix(c & 31, end, by) | mix(c >> 5 & 31, end, by) << 5 | mix(c >> 10 & 31, end, by) << 10;
    }
    return mColorFrom555(c) | 0xFF000000;
}

// One dot of a layer as a place in the palette, or 0 where one sees through it. All layers here are 256 x 256.
static int layer_dot(const struct look *l, int layer, int x, int y)
{
    int how = l->io[GBA_REG(BG0CNT) + layer];
    x = (x + l->io[GBA_REG(BG0HOFS) + layer * 2]) & 255;
    y = (y + l->io[GBA_REG(BG0VOFS) + layer * 2]) & 255;
    int t = l->vram[(how >> 8 & 31) * 0x400 + y / 8 * 32 + x / 8], full = how & 0x80;
    int fx = t & 0x400 ? 7 - x % 8 : x % 8, fy = t & 0x800 ? 7 - y % 8 : y % 8;
    int at = (how >> 2 & 3) * 0x4000 + (t & 0x3FF) * (full ? 64 : 32) + (full ? fy * 8 + fx : fy * 4 + fx / 2);
    if (at >= 0x10000) return 0;
    int c = l->vram[at / 2] >> at % 2 * 8 & 255;
    if (full) return c;
    c = c >> fx % 2 * 4 & 15;
    return c ? (t >> 12) * 16 + c : 0;
}

static bool on(const struct look *l, int layer) { return l->io[GBA_REG(DISPCNT)] >> (8 + layer) & 1; }

static inline void dot(const struct look *l, int x, int y, uint32_t c) { if (x >= 0 && x < l->w && y >= 0 && y < l->h) l->to[y * l->stride + x] = c; }

// The dots x0 to x1 of a layer, with the console's corner at dx, dy.
static void layer_draw(const struct look *l, int layer, int x0, int x1, int dx, int dy)
{
    if (!on(l, layer)) return;
    for (int y = 0; y < TINY_HEIGHT; y++)
        for (int x = x0; x < x1; x++) {
            int c = layer_dot(l, layer, x, y);
            if (c) dot(l, x + dx, y + dy, color(l, c, layer));
        }
}

static const unsigned char SIZES[3][4][2] = {{{8, 8}, {16, 16}, {32, 32}, {64, 64}}, {{16, 8}, {32, 8}, {32, 16}, {64, 32}}, {{8, 16}, {8, 32}, {16, 32}, {32, 64}}};

static uint32_t through(const struct look *l, uint32_t under, uint32_t over)
{
    int how = l->io[GBA_REG(BLDALPHA)], a = how & 31, b = how >> 8 & 31;
    if (a > 16) a = 16;
    if (b > 16) b = 16;
    uint32_t c = 0xFF000000;
    for (int s = 0; s < 24; s += 8) {
        int v = ((over >> s & 255) * a + (under >> s & 255) * b) / 16;
        c |= (uint32_t)(v > 255 ? 255 : v) << s;
    }
    return c;
}

// The sprites of one of the four depths. The first of the list lie in front.
static void sprites_draw(const struct look *l, int depth, int dx, int dy)
{
    if (!on(l, 4)) return;
    for (int i = 127; i >= 0; i--) {
        int a0 = l->oam[i * 4], a1 = l->oam[i * 4 + 1], a2 = l->oam[i * 4 + 2];
        if ((a0 & 0x300) == 0x200 || a0 >> 14 == 3 || (a2 >> 10 & 3) != depth) continue;
        int w = SIZES[a0 >> 14][a1 >> 14][0], h = SIZES[a0 >> 14][a1 >> 14][1], x0 = a1 & 511, y0 = a0 & 255;
        if (x0 >= 312) x0 -= 512;
        if (y0 >= TINY_HEIGHT) y0 -= 256;
        bool turned = a0 & 0x100, full = a0 & 0x2000, glass = (a0 >> 10 & 3) == 1;
        int boxW = turned && a0 & 0x200 ? w * 2 : w, boxH = turned && a0 & 0x200 ? h * 2 : h;
        const int16_t *m = (const int16_t *)l->oam + (a1 >> 9 & 31) * 16;
        // One row of tiles follows the other, or there are 32 tiles from one to the next.
        int row = l->io[GBA_REG(DISPCNT)] & 0x40 ? w / 8 << full : 32;
        for (int y = 0; y < boxH; y++)
            for (int x = 0; x < boxW; x++) {
                int sx = x, sy = y;
                if (turned) {
                    int cx = x - boxW / 2, cy = y - boxH / 2;
                    sx = ((m[3] * cx + m[7] * cy) >> 8) + w / 2;
                    sy = ((m[11] * cx + m[15] * cy) >> 8) + h / 2;
                    if (sx < 0 || sx >= w || sy < 0 || sy >= h) continue;
                } else {
                    if (a1 & 0x1000) sx = w - 1 - x;
                    if (a1 & 0x2000) sy = h - 1 - y;
                }
                int tile = ((a2 & 0x3FF) + sy / 8 * row + (sx / 8 << full)) & 0x3FF;
                int at = 0x10000 + tile * 32 + (full ? sy % 8 * 8 + sx % 8 : sy % 8 * 4 + sx % 8 / 2);
                if (at >= 0x18000) continue;
                int c = l->vram[at / 2] >> at % 2 * 8 & 255;
                if (!full) { c = c >> sx % 2 * 4 & 15; if (c) c += (a2 >> 12) * 16; }
                int px = x0 + x + dx, py = y0 + y + dy;
                if (!c || px < 0 || px >= l->w || py < 0 || py >= l->h) continue;
                uint32_t *to = l->to + py * l->stride + px;
                *to = glass ? through(l, *to, mColorFrom555(l->palette[256 + c])) : color(l, 256 + c, 4);
            }
    }
}

static unsigned char land[LAND_W * LAND_H];
static void unfold(void)
{
    if (land[0]) return;
    unsigned char *to = land;
    for (size_t i = 0; i < sizeof LAND && to < land + sizeof land; i += 2) { memset(to, LAND[i], LAND[i + 1]); to += LAND[i + 1]; }
}

static int within(int v, int from, int to) { return v < from ? from : v > to ? to : v; }

// How far the shop is out, 0 to 48.
static int shop(const struct look *l)
{
    for (int i = 0; i < 128; i++) {
        int a0 = l->oam[i * 4], x = l->oam[i * 4 + 1] & 511, a2 = l->oam[i * 4 + 2];
        if ((a0 & 0x300) != 0x200 && (a2 & 0x3FF) == SHOP_TILE && a2 >> 12 == SHOP_COLORS) return within((x >= 312 ? x - 512 : x) + SHOP_W, 0, SHOP_W);
    }
    return 0;
}

// The garden's own tree stands where the icons are when they are in the middle, so there is lawn in its place.
static int lawn(int x, int y, int dot)
{
    enum { TREE_X = 79, TREE_END = 105, TREE_LOW = 26, LIGHT = 254, DARK = 246 };
    return x >= TREE_X && x < TREE_END && y < TREE_LOW ? (x / 8 + y / 8) % 2 ? DARK : LIGHT : dot;
}

static int middle_of(const struct look *l, bool page) { return within(((page ? l->w - PAGE_W : l->w) - PAGE_X) / 2, 0, LAND_LEFT); }

static int garden(const struct look *l, bool page)
{
    unfold();
    // The place in the middle that is left for the garden. When the shop slides in, the garden moves over, so that it comes from the side.
    int dy = (l->h - TINY_HEIGHT) / 2, middle = middle_of(l, page), out = shop(l);
    int dx = middle + (within(dy, 0, middle) - middle) * out / SHOP_W;
    for (int y = 0; y < l->h; y++)
        for (int x = 0; x < l->w; x++) {
            int gx = x - dx, gy = y - dy, c = 0;
            if (gx >= 0 && gx < LAND_GARDEN_W && gy >= 0 && gy < TINY_HEIGHT) { c = layer_dot(l, 3, gx, gy); if (!page) c = lawn(gx, gy, c); }
            else c = land[within(gy + LAND_TOP, 0, LAND_H - 1) * LAND_W + within(gx + LAND_LEFT, 0, LAND_W - 1)];
            l->to[y * l->stride + x] = color(l, c, 3);
        }
    sprites_draw(l, 3, dx, dy);
    layer_draw(l, 2, 0, PAGE_X, dx, dy);
    int pageX = page ? l->w - PAGE_W : l->w;
    // Above and below the page its edge goes on: that has the same four lines again and again.
    for (int y = 0; y < l->h; y++)
        for (int x = pageX; x < l->w; x++) {
            int gy = y - dy, c = layer_dot(l, 2, x - pageX + PAGE_X, gy < 0 || gy >= TINY_HEIGHT ? gy & 3 : gy);
            if (c) l->to[y * l->stride + x] = color(l, c, 2);
        }
    sprites_draw(l, 2, dx, dy);
    layer_draw(l, 1, 0, TINY_WIDTH, dx, dy);
    sprites_draw(l, 1, dx, dy);
    // The menu stands in the middle. Its box is all there is on this layer.
    bool menu = on(l, 0) && layer_dot(l, 0, MENU_X + MENU_W / 2, TINY_HEIGHT / 2);
    int mx = menu ? (l->w - MENU_W) / 2 - MENU_X : dx;
    layer_draw(l, 0, 0, TINY_WIDTH, mx, dy);
    sprites_draw(l, 0, dx, dy);
    return TINY_IN_GARDEN | (mx + 256) << 8 | dy;
}

// The page alone has four pixels for each of its dots, so that the ring can be half as large as the game draws it.
static void big(const struct look *l, int x, int y, uint32_t c) { for (int i = 0; i < 4; i++) dot(l, x * 2 + i % 2, y * 2 + i / 2, c); }

// Letters of the page at another place, with x and y in the console's picture. They keep the softer dots that the game rounds them with.
static void letters(const struct look *l, int x0, int y0, int w, int toX, int toY, uint32_t paper, uint32_t light)
{
    for (int y = 0; y < 8; y++) for (int x = 0; x < w; x++) {
        int c = layer_dot(l, 2, x0 + x, y0 + y);
        uint32_t is = color(l, c, 2);
        if (c && is != paper && is != light) big(l, toX + x, toY + y, is);
    }
}

// How dark a color is on the paper, from 0 to 255.
static int dark(uint32_t is, uint32_t paper)
{
    #define LIGHT(c) ((int)((c) & 255) * 3 + (int)((c) >> 8 & 255) * 6 + (int)((c) >> 16 & 255))
    int most = LIGHT(paper), d = most ? (most - LIGHT(is)) * 255 / most : 0;
    #undef LIGHT
    return d < 24 ? 0 : d > 255 ? 255 : d;
}

// Our own words in the letters that the game keeps for names, each as wide as it is, with "size" pixels for each dot. x and y are
// in pixels. Gives the width, and only draws with a color.
static int words(const struct look *l, const char *s, int x, int y, int size, uint32_t paper, uint32_t with)
{
    enum { LETTERS = 0x28F };
    int start = x;
    for (; *s; s++) {
        if (*s == ' ') { x += 4 * size; continue; }
        const uint16_t *tile = l->vram + (LETTERS + *s) * 16;
        int on[64], from = 8, end = 0;
        for (int i = 0; i < 64; i++) {
            on[i] = dark(color(l, tile[i / 4] >> i % 4 * 4 & 15, 2), paper);
            if (!on[i]) continue;
            if (i % 8 < from) from = i % 8;
            if (i % 8 > end) end = i % 8;
        }
        for (int i = 0; with && i < 64 * size * size; i++) {
            int px = i % (8 * size), py = i / (8 * size), much = on[py / size * 8 + px / size];
            uint32_t is = 0xFF000000;
            for (int k = 0; k < 24; k += 8) is |= ((with >> k & 255) * much + (paper >> k & 255) * (255 - much)) / 255 << k;
            if (much) dot(l, x + px - from * size, y + py, is);
        }
        x += (end - from + 2) * size;
    }
    return x - start - size;
}

static void page_alone(const struct look *l)
{
    // The letters of the game's lines begin 2 dots into their cell.
    enum { EDGE = 5, CELL = 56, IN = 2, CELL_X = 179, NAME_Y = 8, KIND_Y = 16, LINES_Y = 32, ROW = 16, BEADS = 8, BEADS_H = 5, RING_Y = 144, RING = 16, COUNT_X = 203, COUNT_Y = 152, COUNT_W = 32 };
    int w = l->w / 2, h = l->h / 2, more = h > 120 ? h - 120 : 0;
    uint32_t paper = color(l, layer_dot(l, 2, CELL_X, 0), 2), dots = color(l, layer_dot(l, 2, PAGE_X + 2, 1), 2);
    // The color of "Mood", and the paper around the beads, which is a little lighter. Here all of it is the same.
    uint32_t navy = color(l, layer_dot(l, 2, 181, 34), 2);
    uint32_t light = color(l, layer_dot(l, 2, CELL_X + CELL / 2, LINES_Y + 14), 2);
    for (int y = 0; y < l->h; y++) for (int x = 0; x < l->w; x++) l->to[y * l->stride + x] = paper;
    // The small boxes of its edge go around all of it.
    int across = (w - 6 + 2) / 4, down = (h - 6 + 2) / 4;
    for (int i = 0; i <= across; i++) for (int k = 0; k < 4; k++) {
        int x = 2 + (i * (w - 6) + across / 2) / across + k % 2;
        big(l, x, 2 + k / 2, dots); big(l, x, h - 4 + k / 2, dots);
    }
    for (int i = 0; i <= down; i++) for (int k = 0; k < 4; k++) {
        int y = 2 + (i * (h - 6) + down / 2) / down + k / 2;
        big(l, 2 + k % 2, y, dots); big(l, w - 4 + k % 2, y, dots);
    }
    static const char TITLE[] = "Tiny Chao Garden", UNDER[] = "Chao Stats";
    words(l, TITLE, (l->w - words(l, TITLE, 0, 0, 3, paper, 0)) / 2, (8 + more / 12) * 2, 3, paper, navy);
    words(l, UNDER, (l->w - words(l, UNDER, 0, 0, 2, paper, 0)) / 2, (20 + more / 8) * 2, 2, paper, navy);
    int gap = (w - 2 * EDGE - 2 * CELL) / 3, left = EDGE + gap, right = w - EDGE - gap - CELL;
    int head = 30 + more / 4, top = 39 + more / 3, step = 15 + more / 8;
    letters(l, CELL_X, NAME_Y, CELL, left + IN, head, paper, light);
    // The sign before the kind of chao keeps its color.
    for (int i = 0; i < 64; i++) { int c = layer_dot(l, 2, CELL_X + 8 + i % 8, KIND_Y + i / 8); uint32_t is = color(l, c, 2); if (c && is != light) big(l, right + IN + i % 8, head + i / 8, is); }
    letters(l, CELL_X + 16, KIND_Y, CELL - 16, right + IN + 9, head, paper, light);
    for (int i = 0; i < 7; i++) {
        int x = i < 4 ? left : right, y = top + i % 4 * step, from = LINES_Y + i * ROW;
        letters(l, CELL_X, from, CELL, x, y, paper, light);
        for (int k = 0; k < BEADS_H * CELL; k++) {
            int c = layer_dot(l, 2, CELL_X + k % CELL, from + BEADS + k / CELL);
            uint32_t is = color(l, c, 2);
            // The first bead begins below the first letter.
            if (c && is != light) big(l, x + k % CELL - 1, y + BEADS + 1 + k / CELL, is);
        }
    }
    // The ring stands in the middle of a square of 16, 2 dots from its side, and is as tall as the number now.
    int y = h - 18;
    for (int i = 0; i < RING * RING; i++) {
        int c = layer_dot(l, 2, CELL_X + i % RING, RING_Y + i / RING);
        uint32_t is = c ? color(l, c, 2) : paper;
        if (is != paper) dot(l, (right + IN) * 2 - 2 + i % RING, y * 2 + i / RING, is);
    }
    letters(l, COUNT_X - 8, COUNT_Y, 8, right + IN + 9, y, paper, light);
    letters(l, COUNT_X, COUNT_Y, COUNT_W, right + CELL - COUNT_W - 2, y, paper, light);
}

// The console's picture in the middle, and around it the background of the game: the same color, or the same squares.
static int game(const struct look *l, const uint32_t *picture)
{
    enum { SQUARE = 32, SIDE = 192, CHECKS_W = 16 };
    int dx = (l->w - TINY_WIDTH) / 2, dy = (l->h - TINY_HEIGHT) / 2;
    // One color all around makes the background plain. A thrown card flies over the edge for a few pictures, so most of it is enough.
    enum { AROUND = 2 * (TINY_WIDTH + TINY_HEIGHT) };
    uint32_t edge[AROUND], most = 0;
    int n = 0, lead = 0, same = 0;
    for (int x = 0; x < TINY_WIDTH; x++) { edge[n++] = picture[x]; edge[n++] = picture[(TINY_HEIGHT - 1) * TINY_WIDTH + x]; }
    for (int y = 0; y < TINY_HEIGHT; y++) { edge[n++] = picture[y * TINY_WIDTH]; edge[n++] = picture[y * TINY_WIDTH + TINY_WIDTH - 1]; }
    for (int i = 0; i < AROUND; i++) { if (!lead) most = edge[i]; lead += edge[i] == most ? 1 : -1; }
    for (int i = 0; i < AROUND; i++) same += edge[i] == most;
    bool plain = same * 4 >= AROUND * 3;
    bool squares = !plain && on(l, 3) && (l->io[GBA_REG(DISPCNT)] & 7) == 0;
    for (int y = 0; y < l->h; y++)
        for (int x = 0; x < l->w; x++) {
            int gx = x - dx, gy = y - dy;
            uint32_t c;
            if (gx >= 0 && gx < TINY_WIDTH && gy >= 0 && gy < TINY_HEIGHT) c = picture[gy * TINY_WIDTH + gx] | 0xFF000000;
            else if (plain) c = most | 0xFF000000;
            else if (squares && gx >= SIDE) c = picture[(gy & (CHECKS_W - 1)) * TINY_WIDTH + SIDE + ((gx - SIDE) & (CHECKS_W - 1))] | 0xFF000000;
            else if (squares) c = color(l, layer_dot(l, 3, gx & (SQUARE - 1), gy & (SQUARE - 1)), 3);
            else c = picture[within(gy, 0, TINY_HEIGHT - 1) * TINY_WIDTH + within(gx, 0, TINY_WIDTH - 1)] | 0xFF000000;
            l->to[y * l->stride + x] = c;
        }
    return TINY_IN_GAME | (dx + 256) << 8 | dy;
}

int tiny_look(struct mCore *core, const struct tiny_numbers *n, const uint32_t *picture, enum tiny_part part, uint32_t *to, int stride, int w, int h)
{
    struct look l = look_at(core);
    l.to = to; l.stride = stride; l.w = w; l.h = h;
    if (l.io[GBA_REG(DISPCNT)] & 0x80) return 0;
    if (!tiny_in_garden(core, n)) return part == TINY_PAGE ? 0 : game(&l, picture);
    if (part == TINY_PAGE) {
        // The page stays on its screen during a game, so it never fades with the garden. All white, the garden may not have drawn it yet.
        if (l.io[GBA_REG(BLDCNT)] & 0x80 && (l.io[GBA_REG(BLDY)] & 31) >= 16) return 0;
        l.clear = true;
        page_alone(&l);
        return TINY_IN_GARDEN;
    }
    // On a screen of its own the garden has the icons in the middle.
    if (part == TINY_SCENE && core->busRead32(core, n->screen) == n->garden) tiny_icons(core, n, l.w / 2 - middle_of(&l, false));
    return garden(&l, part == TINY_WHOLE);
}
