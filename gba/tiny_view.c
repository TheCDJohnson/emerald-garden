#include "tiny_view.h"
#include "tiny_scenery.h"

#include <mgba/core/core.h>
#include <mgba/internal/gba/gba.h>
#include <mgba/internal/gba/io.h>
#include <mgba-util/image.h>

#include <string.h>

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
    int c = l->palette[place], how = l->io[GBA_REG(BLDCNT)], by = l->io[GBA_REG(BLDY)] & 31;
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

// A block of the page at another place.
static void block(const struct look *l, int x0, int y0, int w, int h, int toX, int toY)
{
    for (int y = 0; y < h; y++)
        for (int x = 0; x < w; x++) {
            int c = layer_dot(l, 2, x0 + x, y0 + y);
            if (c) dot(l, toX + x, toY + y, color(l, c, 2));
        }
}

static void page_alone(const struct look *l)
{
    enum { EDGE = 5, CELL = 56, CELL_X = 179, NAME = 28, ROW = 16, LINES_Y = 32, RING_Y = 144 };
    uint32_t paper = color(l, layer_dot(l, 2, CELL_X, 0), 2);
    for (int y = 0; y < l->h; y++) for (int x = 0; x < l->w; x++) l->to[y * l->stride + x] = paper;
    int gap = (l->w - 2 * EDGE - 2 * CELL) / 3, left = EDGE + gap, right = l->w - EDGE - gap - CELL;
    int step = within((l->h - NAME - ROW - 8) / 4, ROW, 26), top = NAME + within((l->h - NAME - ROW - 4 - 4 * step) / 2, 0, 8);
    for (int y = 0; y < l->h; y += 4) {
        block(l, PAGE_X, 0, EDGE, 4, 0, y);
        block(l, TINY_WIDTH - EDGE, 0, EDGE, 4, l->w - EDGE, y);
    }
    // The same dots along the top and the bottom.
    uint32_t dots = color(l, layer_dot(l, 2, PAGE_X + 2, 1), 2);
    for (int x = EDGE; x < l->w - EDGE - 2; x += 4) for (int i = 0; i < 4; i++) { dot(l, x + 1 + i % 2, 2 + i / 2, dots); dot(l, x + 1 + i % 2, l->h - 4 + i / 2, dots); }
    block(l, CELL_X, 4, CELL, NAME - 4, left, 4);
    for (int i = 0; i < 7; i++) block(l, CELL_X, LINES_Y + i * ROW, CELL, ROW, i < 4 ? left : right, top + i % 4 * step);
    block(l, CELL_X, RING_Y, CELL, ROW, right, l->h - ROW - 6);
}

bool tiny_says(struct mCore *core, const struct tiny_numbers *n, int32_t *to)
{
    enum { LEVEL = 0x7C, DIGIT = 0x142, LV = 0xEF, FIRST_BEAD = 185, BEAD = 5 };
    struct look l = look_at(core);
    if (l.io[GBA_REG(DISPCNT)] & 0x80 || !tiny_in_garden(core, n)) return false;
    const uint16_t *map = l.vram + (PAGE >> 8 & 31) * 0x400;
    #define TILE(x, y) (map[(y) * 32 + (x)] & 0x3FF)
    for (int i = 0; i < 14; i++) *to++ = TILE(1 + i % 7, 1 + i / 7);
    *to++ = color(&l, layer_dot(&l, 2, PAGE_X + 5 + 12, 20), 2);
    for (int i = 0; i < 5; i++) {
        int level = TILE(7, 8 + i * 2) - LEVEL;
        if (TILE(6, 8 + i * 2) != LV || level < 0 || level > 99) return false;
        *to++ = level;
    }
    int rings = 0, digits = 0;
    for (int x = 3; x < 8; x++) {
        int d = TILE(x, 19) - DIGIT;
        if (d >= 0 && d < 10) { rings = rings * 10 + d; digits++; }
    }
    if (!digits) return false;
    *to++ = rings;
    #undef TILE
    for (int i = 0; i < 7; i++) for (int k = 0; k < 10; k++) *to++ = color(&l, layer_dot(&l, 2, FIRST_BEAD + k * BEAD, 42 + i * 16), 2);
    return true;
}

// The console's picture in the middle, and around it the background of the game: the same color, or the same squares.
static int game(const struct look *l, const uint32_t *picture)
{
    enum { SQUARE = 32, SIDE = 192, CHECKS_W = 16 };
    int dx = (l->w - TINY_WIDTH) / 2, dy = (l->h - TINY_HEIGHT) / 2;
    bool plain = true;
    for (int x = 0; x < TINY_WIDTH && plain; x++) plain = picture[x] == picture[0] && picture[(TINY_HEIGHT - 1) * TINY_WIDTH + x] == picture[0];
    for (int y = 0; y < TINY_HEIGHT && plain; y++) plain = picture[y * TINY_WIDTH] == picture[0] && picture[y * TINY_WIDTH + TINY_WIDTH - 1] == picture[0];
    bool squares = !plain && on(l, 3) && (l->io[GBA_REG(DISPCNT)] & 7) == 0;
    for (int y = 0; y < l->h; y++)
        for (int x = 0; x < l->w; x++) {
            int gx = x - dx, gy = y - dy;
            uint32_t c;
            if (gx >= 0 && gx < TINY_WIDTH && gy >= 0 && gy < TINY_HEIGHT) c = picture[gy * TINY_WIDTH + gx] | 0xFF000000;
            else if (plain) c = picture[0] | 0xFF000000;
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
    if (part == TINY_PAGE) { page_alone(&l); return TINY_IN_GARDEN; }
    // On a screen of its own the garden has the icons in the middle.
    if (part == TINY_SCENE && core->busRead32(core, n->screen) == n->garden) tiny_icons(core, n, l.w / 2 - middle_of(&l, false));
    return garden(&l, part == TINY_WHOLE);
}
