// Real level at both sides of the picture, for Sonic 2. Included at the end of BlastEm's vdp.c (genesis/blastem.patch).
//
// The console's own 320 pixels stay in the middle, untouched. The sides are drawn here, line by line and at the time the
// console draws that line, so palette changes such as water reach them too:
//  - The level comes from the game's map in RAM, because video memory holds only what the console's own screen needs.
//  - The background comes from video memory, or from the map in the zones that draw it a column at a time.
//  - Sprites come from the sprite table. RomPatch makes the game put sprites beyond its own screen in there.
#include "wide.h"

#define WIDE_NATIVE 320
#define WIDE_SIDE ((WIDE_W - WIDE_NATIVE) / 2)

static struct wide_config wide;
static pixel_t wide_pixels[WIDE_W * WIDE_H];
static int wide_lines;  // lines drawn in a row since the top of this frame
static struct { int camera, ya, yb, back; } wide_at[WIDE_H];  // where each line is in the level, for smooth.c. back is -1 without a camera
static int wide_left;   // how much of the extra width is at the left in this frame

__attribute__((visibility("default"))) void wide_setup(const struct wide_config *config) { wide = *config; wide_lines = 0; }
__attribute__((visibility("default"))) const uint32_t *wide_frame(void) { return wide_lines == WIDE_H ? wide_pixels : NULL; }

static uint32_t wide_ram16(uint32_t at) { return wide.ram[(at & 0xFFFF) >> 1]; }
static uint32_t wide_ram8(uint32_t at) { return at & 1 ? wide_ram16(at) & 0xFF : wide_ram16(at) >> 8; }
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

// The tile at a place in the level. plane is 0 for the level and 128 for its background.
static uint32_t wide_map(int x, int y, int plane)
{
    uint32_t chunk = wide_ram8(wide.layout + (y >> 7 & 15) * 256 + plane + (x >> 7 & 0x7F));
    uint32_t block = wide_ram16(chunk * 128 + (y & 0x70) + (x >> 3 & 0xE));
    uint32_t tx = x >> 3 & 1, ty = y >> 3 & 1, flip = 0;
    if (block & 0x400) { tx ^= 1; flip |= 0x800; }
    if (block & 0x800) { ty ^= 1; flip |= 0x1000; }
    return wide_ram16(wide.blocks + (block & 0x3FF) * 8 + ty * 4 + tx * 2) ^ flip;
}

static void wide_sprites(vdp_context *c, int line, uint8_t *out)
{
    uint32_t table = (c->regs[REG_SAT] << 9) & 0xFC00;
    int left = -wide_left, right = left + WIDE_W;
    for (int i = 0, n = 0; n < MAX_SPRITES_FRAME; n++) {
        uint32_t at = table + i * 8;
        int y = (int)(wide_vram16(c, at) & 0x3FF) - 128;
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

static void wide_line(vdp_context *c, int line)
{
    if (!wide.ram || line < 0 || line >= WIDE_H) return;
    // A level always uses 320 pixels, two planes of 64 x 32 tiles, and one height for the whole plane.
    if (line != 0 && line != wide_lines) return;
    if (wide_ram8(wide.mode_at) != wide.mode || !(c->regs[REG_MODE_4] & BIT_H40) || c->double_res || (c->regs[REG_SCROLL] & 0x33) != 1 || (c->regs[REG_MODE_3] & BIT_VSCROLL)) {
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

    int ya = wide_nearest((int16_t)wide_ram16(wide.camera_y) + line, line + c->vsram[0], 256);
    int yb = wide_nearest((int16_t)wide_ram16(wide.back_y) + line, line + c->vsram[1], 256);
    // Which of the background's cameras this line follows, if any. A ripple moves it a few pixels.
    int back = -1;
    if (wide.back_follows >> (wide_ram8(wide.zone_at) & 31) & 1) {
        const uint16_t cameras[2] = {wide.back_x, wide.back2_x};
        for (int i = 0; i < 2 && back < 0; i++) {
            int near = wide_ram16(cameras[i]), exact = wide_nearest(near, -hb, 512);
            if (exact - near >= -4 && exact - near <= 4) back = exact;
        }
    }
    wide_at[line].camera = camera;
    wide_at[line].ya = ya;
    wide_at[line].yb = yb;
    wide_at[line].back = back;
    uint32_t plane = (c->regs[REG_SCROLL_B] & 7) << 13;
    uint32_t ta = 0, tb = 0;
    int cell_a = INT32_MIN, cell_b = INT32_MIN;
    for (int i = 0; i < WIDE_W; i++) {
        int x = i - wide_left;
        if (x == 0) { i += WIDE_NATIVE - 1; continue; }
        if (!shown) { out[i] = backdrop; continue; }
        int xa = camera + x, xb = (x - hb) & 511;
        if (xa >> 3 != cell_a) { cell_a = xa >> 3; ta = wide_map(xa, ya, 0); }
        if (xb >> 3 != cell_b) {
            cell_b = xb >> 3;
            tb = back >= 0 && back + x >= 0 ? wide_map(back + x, yb, 128) : wide_vram16(c, plane + (yb >> 3 & 31) * 128 + cell_b * 2);
        }
        uint32_t a = wide_tile(c, ta, xa, ya), b = wide_tile(c, tb, xb, yb), s = sprites[i];
        uint32_t p = s & 0x40 ? s : a & 0x40 ? a : b & 0x40 ? b : s ? s : a ? a : b;
        out[i] = p ? c->colors[p & 0x3F] : backdrop;
    }
    wide_lines = line + 1;
}
