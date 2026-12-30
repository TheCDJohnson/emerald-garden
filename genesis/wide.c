// Real level at both sides of the picture, for Sonic 1, 2, 3 and CD. Included at the end of BlastEm's vdp.c (genesis/blastem.patch).
//
// The console's own 320 pixels stay in the middle, untouched. The sides are drawn here, line by line and at the time the
// console draws that line, so palette changes such as water reach them too:
//  - The level comes from the game's map in RAM, because video memory holds only what the console's own screen needs.
//  - The background comes from video memory, or from the map in the zones that draw it a column at a time. Sonic 3 does that
//    nearly everywhere, and with many speeds in one picture, so there each line is looked up in the map by what the console shows.
//    Sonic 1 is treated the same way.
//  - Sprites come from the sprite table. RomPatch makes the game put sprites beyond its own screen in there.
#include "wide.h"
#include "drive.h"

#define WIDE_NATIVE 320
#define WIDE_SIDE ((WIDE_W - WIDE_NATIVE) / 2)

static struct wide_config wide;
static pixel_t wide_pixels[WIDE_W * WIDE_H];
static int wide_lines;  // lines drawn in a row since the top of this frame
static struct { int camera, ya, yb, back; } wide_at[WIDE_H];  // where each line is in the level, for smooth.c. back is -1 without a camera
static int wide_left;   // how much of the extra width is at the left in this frame
static int wide_back;   // how wide the background's map is, in pixels. Only for the games whose lines are looked up in it

__attribute__((visibility("default"))) void wide_setup(const struct wide_config *config) { wide = *config; wide_lines = 0; }
__attribute__((visibility("default"))) const uint32_t *wide_frame(void) { return wide_lines == WIDE_H ? wide_pixels : NULL; }

static uint32_t wide_ram16(uint32_t at) { return wide.ram[(at & 0xFFFF) >> 1]; }
static uint32_t wide_ram8(uint32_t at) { return at & 1 ? wide_ram16(at) & 0xFF : wide_ram16(at) >> 8; }
// A word of the pieces a level is made of. Sonic CD keeps them where its level runs, 64 KB in, and the others in RAM.
static uint32_t wide_piece(uint32_t at)
{
    if (wide.big_chunks < 2) return wide_ram16(at);
    const uint16_t *level = drive_level();
    return level ? level[(0x10000 + at) >> 1] : 0;
}
static int wide_beyond(vdp_context *c, uint32_t at) { return wide.ram && (c->vdpmem[at & 0xFFFF] << 8 | c->vdpmem[(at + 1) & 0xFFFF]); }
static uint32_t wide_vram16(vdp_context *c, uint32_t at) { return c->vdpmem[at & 0xFFFF] << 8 | c->vdpmem[(at + 1) & 0xFFFF]; }

// The number nearest to near that equals v in the low bits. size is a power of two.
static int wide_nearest(int near, int v, int size) { return near + ((v - near + size / 2) & (size - 1)) - size / 2; }

// One pixel of a tile: priority in bit 6, palette and color in the lower bits. 0 is see-through.
static uint32_t wide_tile(vdp_context *c, uint32_t word, int x, int y)
{
    x &= 7;
    y &= 7;
    if (word & 0x800) x ^= 7;
    if (word & 0x1000) y ^= 7;
    uint8_t two = c->vdpmem[((word & 0x7FF) * 32 + y * 4 + x / 2) & 0xFFFF];
    uint32_t color = x & 1 ? two & 0xF : two >> 4;
    return color ? color | (word >> 9 & 0x30) | (word >> 9 & 0x40) : 0;
}

// Sonic 1: the piece of 256 x 256 pixels at a place. Its map has 8 rows of 64 for the level, each followed by one for the background.
static uint32_t wide_big(int x, int y, int plane) { return wide_ram8(wide.layout + (y >> 8 & 7) * 128 + (plane ? 64 : 0) + (x >> 8 & 63)); }

// The tile at a place in the level. plane is 0 for the level and 128 for its background.
static uint32_t wide_map(int x, int y, int plane)
{
    uint32_t chunk;
    if (wide.hide_in && !plane && x >= wide.hide_right_of && y < wide.hide_above && wide_ram16(wide.zone_at) == wide.hide_in) return 0;
    if (wide.big_chunks) {
        // They count from 1, and 0 is empty. The highest bit marks a loop.
        chunk = wide_big(x, y, plane);
        uint32_t b = chunk ? wide_piece(((chunk - 1) & 0x7F) * 512 + (y >> 4 & 15) * 32 + (x >> 4 & 15) * 2) : 0;
        uint32_t right = (x >> 3 & 1) ^ (b >> 11 & 1), down = (y >> 3 & 1) ^ (b >> 12 & 1);
        return wide_ram16(wide.blocks + (b & 0x3FF) * 8 + down * 4 + right * 2) ^ (b & 0x1800);
    }
    if (wide.row_mask) {
        // Sonic 3: the widths of the level and its background, their heights, then the places of their rows in turns.
        uint32_t row = wide_ram16(wide.layout + 8 + (y >> 5 & wide_ram16(wide.row_mask)) + (plane ? 2 : 0));
        chunk = x >> 7 < (int)wide_ram16(wide.layout + (plane ? 2 : 0)) ? wide_ram8(row + (x >> 7)) : 0;
    } else chunk = wide_ram8(wide.layout + (y >> 7 & 15) * 256 + plane + (x >> 7 & 0x7F));
    uint32_t block = wide_ram16(chunk * 128 + (y & 0x70) + (x >> 3 & 0xE));
    uint32_t tx = x >> 3 & 1, ty = y >> 3 & 1, flip = 0;
    if (block & 0x400) { tx ^= 1; flip |= 0x800; }
    if (block & 0x800) { ty ^= 1; flip |= 0x1000; }
    return wide_ram16(wide.blocks + (block & 0x3FF) * 8 + ty * 4 + tx * 2) ^ flip;
}

// Whether the background's map has something at this place. Beyond its end, and where it is empty, the console goes on with what
// is in video memory: some backgrounds are one strip that repeats.
static int wide_back_has(int x, int y)
{
    if (wide.big_chunks) return x >= 0 && x < wide_back && wide_big(x, y, 128);
    if (x < 0 || !wide.row_mask) return x >= 0;
    if (x >> 7 >= (int)wide_ram16(wide.layout + 2)) return 0;
    return wide_ram8(wide_ram16(wide.layout + 10 + (y >> 5 & wide_ram16(wide.row_mask))) + (x >> 7)) != 0;
}

static void wide_sprites(vdp_context *c, int line, uint8_t *out)
{
    uint32_t table = (c->regs[REG_SAT] << 9) & 0xFC00;
    int left = -wide_left, right = left + WIDE_W;
    for (int i = 0, n = 0; n < MAX_SPRITES_FRAME; n++) {
        uint32_t at = table + i * 8;
        int y = (int)(wide_vram16(c, at) & 0x1FF) - 128;
        uint32_t size = c->vdpmem[at + 2], word = wide_vram16(c, at + 4);
        // The console looks at 9 bits. RomPatch makes the game store all of them, so left and right cannot be mixed up.
        int x = (int16_t)wide_vram16(c, at + 6) - 128;
        int w = ((size >> 2 & 3) + 1) * 8, h = ((size & 3) + 1) * 8;
        if (line >= y && line < y + h) {
            int row = word & 0x1000 ? h - 1 - (line - y) : line - y;
            for (int px = x < left ? left : x; px < x + w && px < right; px++) {
                if (px >= 0 && px < WIDE_NATIVE) { px = WIDE_NATIVE - 1; continue; }
                if (out[px - left]) continue;
                int col = word & 0x800 ? w - 1 - (px - x) : px - x;
                // Tiles go down first, then right. The flips are already in row and col.
                uint32_t tile = (word & 0xE000) | ((word + col / 8 * (h / 8) + row / 8) & 0x7FF);
                out[px - left] = wide_tile(c, tile, col, row);
            }
        }
        i = c->vdpmem[at + 3] & 0x7F;
        if (!i || i >= MAX_SPRITES_FRAME) break;
    }
}

// Whether the console shows the background's map at x, y in this line.
static int wide_shows(vdp_context *c, uint32_t row, int x, int y)
{
    int wrong = 0;
    for (int i = 4; i < WIDE_NATIVE - 4; i += 8) {
        if (wide_map(x + i, y, 128) != wide_vram16(c, row + ((x + i) >> 3 & 63) * 2) && ++wrong > 3) return 0;
    }
    return 1;
}

static int wide_back_width(void)
{
    if (!wide.big_chunks) return (int)wide_ram16(wide.layout + 2) * 128;
    // Sonic 1 keeps no width. The rest of each row is empty.
    int width = 0;
    for (int y = 0; y < 8; y++) for (int x = width; x < 64; x++) if (wide_big(x * 256, y * 256, 128)) width = x + 1;
    return width * 256;
}

// Where in the background's map this line is, or -1. The console says it only within 512 pixels.
static int wide_find(vdp_context *c, uint32_t plane, int line, int hb, int y)
{
    static int last;
    int width = wide_back, low = -hb & 511;
    uint32_t row = plane + (y >> 3 & 31) * 128;
    if (line == 0) last = wide_ram16(wide.back_x);
    // Most likely it is near the line above.
    int near = wide_nearest(last, low, 512);
    if (near >= 0 && near < width && wide_shows(c, row, near, y)) return last = near;
    for (int x = low; x < width; x += 512) if (x != near && wide_shows(c, row, x, y)) return last = x;
    return -1;
}

static void wide_line(vdp_context *c, int line)
{
    if (!wide.ram || line < 0 || line >= WIDE_H) return;
    // A level always uses 320 pixels and two planes of 64 x 32 tiles.
    if (line != 0 && line != wide_lines) return;
    if (wide_ram8(wide.mode_at) != wide.mode || !(c->regs[REG_MODE_4] & BIT_H40) || c->double_res || (c->regs[REG_SCROLL] & 0x33) != 1) {
        wide_lines = 0;
        return;
    }
    uint32_t scroll = (c->regs[REG_HSCROLL] & 0x3F) << 10;
    int mode = c->regs[REG_MODE_3] & 3;
    if (mode == 3) scroll += line * 4; else if (mode == 2) scroll += (line & ~7) * 4;
    int ha = wide_vram16(c, scroll), hb = wide_vram16(c, scroll + 2);
    // The game may already have moved its camera for the next frame, so the screen tells the exact place.
    int camera = wide_nearest(wide_ram16(wide.camera_x), -ha, 512);
    if (line == 0) wide_left = camera < 0 ? 0 : camera < WIDE_SIDE ? camera : WIDE_SIDE;  // nothing is left of the level

    pixel_t *out = wide_pixels + line * WIDE_W;
    memcpy(out + wide_left, c->output + BORDER_LEFT, WIDE_NATIVE * sizeof(pixel_t));
    pixel_t backdrop = c->colors[c->regs[REG_BG_COLOR] & 0x3F];
    uint8_t sprites[WIDE_W] = {0};
    int shown = c->regs[REG_MODE_2] & BIT_DISP_EN;
    if (shown) wide_sprites(c, line, sprites);

    // Where columns have their own heights, each side goes on with the one next to it.
    int last = c->regs[REG_MODE_3] & BIT_VSCROLL ? 38 : 0;
    int side_a[2], side_b[2];
    for (int i = 0; i < 2; i++) {
        side_a[i] = wide_nearest((int16_t)wide_ram16(wide.camera_y) + line, line + c->vsram[i * last], 256);
        side_b[i] = wide_nearest((int16_t)wide_ram16(wide.back_y) + line, line + c->vsram[i * last + 1], 256);
    }
    int ya = side_a[0], yb = side_b[0];
    // Which of the background's cameras this line follows, if any. A ripple moves it a few pixels.
    int back = -1;
    if (wide.back_follows >> (wide_ram8(wide.zone_at) & 31) & 1) {
        const uint16_t cameras[2] = {wide.back_x, wide.back2_x};
        for (int i = 0; i < 2 && back < 0; i++) {
            int near = wide_ram16(cameras[i]), exact = wide_nearest(near, -hb, 512);
            if (exact - near >= -4 && exact - near <= 4) back = exact;
        }
    }
    if (line == 0 && (wide.row_mask || wide.big_chunks)) wide_back = wide_back_width();
    if ((wide.row_mask || wide.big_chunks) && shown) {
        back = wide_find(c, (c->regs[REG_SCROLL_B] & 7) << 13, line, hb, yb);
        // A background no wider than the plane is there as a whole.
        if (wide_back <= 512) back = -1;
    }
    wide_at[line].camera = camera;
    wide_at[line].ya = ya;
    wide_at[line].yb = yb;
    wide_at[line].back = back;
    uint32_t plane = (c->regs[REG_SCROLL_B] & 7) << 13;
    uint32_t ta = 0, tb = 0;
    int cell_a = INT32_MIN, cell_b = INT32_MIN;
    int mirrored = wide.mirrored >> (wide_ram8(wide.zone_at) & 31) & 1;
    for (int i = 0; i < WIDE_W; i++) {
        int x = i - wide_left;
        if (x == 0) { i += WIDE_NATIVE - 1; ya = side_a[1]; yb = side_b[1]; cell_a = cell_b = INT32_MIN; continue; }
        if (!shown) { out[i] = backdrop; continue; }
        int xa = camera + x, at = !mirrored ? x : x < 0 ? -1 - x : 2 * WIDE_NATIVE - 1 - x, xb = (at - hb) & 511;
        if (xa >> 3 != cell_a) { cell_a = xa >> 3; ta = wide_map(xa, ya, 0); }
        if (xb >> 3 != cell_b) {
            cell_b = xb >> 3;
            tb = !mirrored && back >= 0 && wide_back_has(back + x, yb) ? wide_map(back + x, yb, 128) : wide_vram16(c, plane + (yb >> 3 & 31) * 128 + cell_b * 2);
        }
        uint32_t a = wide_tile(c, ta, xa, ya), b = wide_tile(c, tb, xb, yb), s = sprites[i];
        uint32_t p = s & 0x40 ? s : a & 0x40 ? a : b & 0x40 ? b : s ? s : a ? a : b;
        out[i] = p ? c->colors[p & 0x3F] : backdrop;
    }
    wide_lines = line + 1;
}
