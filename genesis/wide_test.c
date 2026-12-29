// Draws made-up levels and compares the sides with a slow, plain drawing of the same scene.
// Run: tools/test-wide.sh
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "vdp.h"
#include "wide.c"

static uint16_t ram[0x8000];
static vdp_context *c;
static pixel_t line_out[LINEBUF_SIZE];
static void put8(uint32_t a, int v) { ram[a >> 1] = a & 1 ? (ram[a >> 1] & 0xFF00) | v : (ram[a >> 1] & 0xFF) | v << 8; }
static void put16(uint32_t a, int v) { ram[(a & 0xFFFF) >> 1] = v; }
static void vput(uint32_t a, int v) { c->vdpmem[a & 0xFFFF] = v >> 8; c->vdpmem[(a + 1) & 0xFFFF] = v; }
static void sprite(int i, int x, int y, int size, int word, int link) {
    uint32_t a = 0xF800 + i * 8;
    vput(a, y + 128 + (i % 2 ? 0x200 : 0)); c->vdpmem[a + 2] = size; c->vdpmem[a + 3] = link; vput(a + 4, word); vput(a + 6, x + 128);
}
// The tile the game's own drawing code would put at a place, by the letter of s2.asm.
static int tile_at(int x, int y, int plane) {
    int id = ram[(0x8000 + ((y * 2) & 0xF00) + plane + ((x / 128) & 0x7F)) >> 1];
    id = ((x / 128) & 1) ? id & 0xFF : id >> 8;
    int b = ram[(id * 128 + (y / 16 % 8) * 16 + (x / 16 % 8) * 2) >> 1];
    int tx = x / 8 % 2, ty = y / 8 % 2;
    if (b & 0x400) tx = 1 - tx;
    if (b & 0x800) ty = 1 - ty;
    int t = ram[(0x9000 + (b & 0x3FF) * 8 + ty * 4 + tx * 2) >> 1];
    if (b & 0x400) t ^= 0x800;
    if (b & 0x800) t ^= 0x1000;
    return t;
}
static int dot(int t, int x, int y) {
    x %= 8; y %= 8;
    if (t & 0x800) x = 7 - x;
    if (t & 0x1000) y = 7 - y;
    int v = c->vdpmem[(t & 0x7FF) * 32 + y * 4 + x / 2];
    return x % 2 ? v % 16 : v / 16;
}
static int pal(int t) { return (t >> 13 & 3) * 16; }

// Sonic 1, by the letter of GetBlockData in s1disasm.
static int big_tile_at(int x, int y, int plane) {
    int at = 0xA400 + (plane ? 0x40 : 0) + ((y >> 1) & 0x380) + ((x >> 8) & 0x7F);
    int id = at & 1 ? ram[at >> 1] & 0xFF : ram[at >> 1] >> 8;
    int b = id ? ram[((((id - 1) & 0x7F) << 9) + ((y * 2) & 0x1E0) + ((x >> 3) & 0x1E)) >> 1] : 0;
    int tx = x / 8 % 2, ty = y / 8 % 2;
    if (b & 0x800) tx = 1 - tx;
    if (b & 0x1000) ty = 1 - ty;
    return ram[(0xB000 + (b & 0x3FF) * 8 + ty * 4 + tx * 2) >> 1] ^ (b & 0x1800);
}

// The level and its background, which scrolls at another speed in every band and is up to date only inside the console's screen.
static long big_chunks(void) {
    struct wide_config k = {ram, 0xF600, 0x0C, 0xFE10, 0xF700, 0xF704, 0xF708, 0xF70C, 0xF710, 0xA400, 0xB000, 0, 0, 1};
    wide_setup(&k);
    long pixels = 0;
    for (int run = 0; run < 100; run++) {
        srand(run);
        memset(ram, 0, sizeof ram);
        for (int i = 0; i < 0xA400 / 2; i++) ram[i] = rand() ^ (unsigned)rand() << 8;
        for (int i = 0; i < 0x1800 / 2; i++) ram[(0xB000 >> 1) + i] = rand() ^ (unsigned)rand() << 8;
        int wide_back_chunks = 3 + rand() % 40;
        for (int y = 0; y < 8; y++) for (int x = 0; x < 64; x++) {
            put8(0xA400 + y * 128 + x, x < 50 && rand() % 6 ? 1 + rand() % 0x52 + (rand() % 8 ? 0 : 0x80) : 0);
            put8(0xA440 + y * 128 + x, x < wide_back_chunks ? 1 + rand() % 0x52 : 0);
        }
        int cx = run % 5 == 0 ? rand() % 60 : 600 + rand() % 9000, cy = rand() % 1500, by = rand() % 700;
        int room = wide_back_chunks * 256 - 400, slow = rand() % room, band[3] = {slow, slow, rand() % room};
        put8(0xF600, 0x0C); put16(0xF700, cx); put16(0xF704, cy); put16(0xF708, slow); put16(0xF70C, by);
        c->vsram[0] = cy; c->vsram[1] = by;
        for (int y = 0; y < 224; y++) { vput(0xFC00 + y * 4, -cx); vput(0xFC02 + y * 4, -band[y / 80]); }
        for (int i = 0; i < 64 * 32; i++) vput(0xE000 + i * 2, 0xFFFF);
        for (int y = 0; y < 224; y++) for (int x = 0; x < 320; x++) {
            int wx = band[y / 80] + x, wy = by + y;
            vput(0xE000 + (wy / 8 % 32) * 128 + wx / 8 % 64 * 2, big_tile_at(wx, wy, 1));
        }
        vput(0xF800, 0); c->vdpmem[0xF803] = 0;
        for (int y = 0; y < 224; y++) wide_line(c, y);
        const uint32_t *f = wide_frame();
        assert(f);
        int left = cx < 40 ? cx : 40;
        // A row of 8 lines that two bands share holds only the later one. Leave those out.
        for (int y = 0; y < 224; y++) for (int i = 0; i < 400; i++) {
            int x = i - left;
            if ((x >= 0 && x < 320) || (y / 80 && y % 80 < 8) || y % 80 > 71) continue;
            int bx = band[y / 80] + x;
            if (bx < 0) continue;
            int ta = big_tile_at(cx + x, cy + y, 0), a = dot(ta, cx + x, cy + y), tb = big_tile_at(bx, by + y, 1), b = dot(tb, bx, by + y);
            int color = a && ta & 0x8000 ? pal(ta) + a : b && tb & 0x8000 ? pal(tb) + b : a ? pal(ta) + a : b ? pal(tb) + b : 0x20;
            pixels++;
            if (f[y * 400 + i] != 0x1000 + color) { printf("Sonic 1, run %d line %d x %d: %x, not %x\n", run, y, x, f[y * 400 + i], 0x1000 + color); exit(1); }
        }
    }
    return pixels;
}

int main(void) {
    c = calloc(1, sizeof *c + VRAM_SIZE);
    c->output = line_out;
    struct wide_config k = {ram, 0xF600, 0x0C, 0xFE10, 0xEE00, 0xEE04, 0xEE08, 0xEE0C, 0xEE10, 0x8000, 0x9000, 1u << 4, 0, 0, 1u << 9};
    wide_setup(&k);
    long pixels = 0;
    for (int run = 0; run < 400; run++) {
        srand(run);
        for (int i = 0; i < 0xA800 / 2; i++) ram[i] = rand() ^ (unsigned)rand() << 8;
        for (int i = 0; i < 0xC000; i++) c->vdpmem[i] = rand() % 3 ? rand() : 0;
        for (int i = 0; i < 64; i++) c->colors[i] = 0x1000 + i;
        c->regs[REG_MODE_2] = BIT_DISP_EN | BIT_MODE_5;
        c->regs[REG_MODE_4] = BIT_H40; c->regs[REG_SCROLL] = 1; c->regs[REG_MODE_3] = 3; c->regs[REG_HSCROLL] = 0x3F;
        c->regs[REG_SCROLL_B] = 7; c->regs[REG_SAT] = 0x7C; c->regs[REG_BG_COLOR] = 0x20; c->inactive_start = 224;
        int follows = run % 2, mirrored = !follows && run % 6 == 0, tilt = run % 7 == 3 ? 24 : 0;
        int cx = run % 5 == 0 ? rand() % 60 : 600 + rand() % 9000, cy = rand() % 1500, bx = follows ? 100 + rand() % 3000 : 0, by = rand() % 700;
        put8(0xF600, 0x0C); put8(0xFE10, follows ? 4 : mirrored ? 9 : 0);
        // The camera in memory is one frame ahead of the screen.
        int ahead = rand() % 33 - 16; if (cx + ahead < 0) ahead = 0;
        put16(0xEE00, cx + ahead); put16(0xEE04, cy + rand() % 17 - 8); put16(0xEE08, bx + (follows ? rand() % 3 : 0)); put16(0xEE0C, by); put16(0xEE10, 0x7000);
        c->vsram[0] = cy; c->vsram[1] = by;
        // With a height for each two columns, only the last ones differ here.
        if (tilt) { c->regs[REG_MODE_3] |= BIT_VSCROLL; c->vsram[38] = cy + tilt; c->vsram[39] = by + tilt; }
        // The plane in video memory. In a zone that follows, what is beyond the console's screen is out of date.
        for (int i = 0; i < 64 * 32; i++) vput(0xE000 + i * 2, follows ? 0xFFFF : rand());
        for (int y = 0; y < 224; y++) { vput(0xFC00 + y * 4, -cx); vput(0xFC02 + y * 4, follows ? -bx : -(y * 3)); }
        sprite(0, -40, 10, 0x0F, 0x8100, 1);   // left, high
        sprite(1, 330, 50, 0x0B, 0x2200 | 0x800, 2);
        sprite(2, 332, 60, 0x05, 0x4300 | 0x1000, 3);
        sprite(3, 390, 90, 0x0F, 0x8300, 0);   // beyond what 9 bits can hold
        int want_left = cx < 40 ? cx : 40;
        for (int y = 0; y < 224; y++) {
            for (int i = 0; i < LINEBUF_SIZE; i++) line_out[i] = 0x900000 + y * 1000 + i;
            wide_line(c, y);
        }
        const uint32_t *f = wide_frame();
        assert(f);
        for (int y = 0; y < 224; y++) for (int i = 0; i < 400; i++) {
            int x = i - want_left;
            uint32_t want;
            if (x >= 0 && x < 320) want = 0x900000 + y * 1000 + x + 13;
            else {
                int down = x < 0 ? 0 : tilt, ta = tile_at(cx + x, cy + y + down, 0), a = dot(ta, cx + x, cy + y + down);
                int bxx = !mirrored ? x : x < 0 ? -x - 1 : 639 - x;
                int wx = follows ? bx + x : (bxx + y * 3 + 512) % 512, wy = by + y + down;
                int e = 0xE000 + (wy / 8 % 32) * 128 + wx / 8 * 2;
                int tb = follows ? tile_at(wx, wy, 128) : c->vdpmem[e] << 8 | c->vdpmem[e + 1], b = dot(tb, wx, wy);
                static const int S[4][5] = {{-40, 10, 32, 32, 0x8100}, {330, 50, 24, 32, 0x2A00}, {332, 60, 16, 16, 0x5300}, {390, 90, 32, 32, 0x8300}};
                int s = 0, ts = 0;
                for (int n = 0; n < 4 && !s; n++) {
                    int dx = x - S[n][0], dy = y - S[n][1], w = S[n][2], h = S[n][3], t = S[n][4];
                    if (dx < 0 || dy < 0 || dx >= w || dy >= h) continue;
                    if (t & 0x800) dx = w - 1 - dx;
                    if (t & 0x1000) dy = h - 1 - dy;
                    ts = t; s = dot((t & 0x7FF) + dx / 8 * (h / 8) + dy / 8, dx, dy);
                }
                int color = s && ts & 0x8000 ? pal(ts) + s : a && ta & 0x8000 ? pal(ta) + a : b && tb & 0x8000 ? pal(tb) + b
                    : s ? pal(ts) + s : a ? pal(ta) + a : b ? pal(tb) + b : 0x20;
                want = 0x1000 + color;
                pixels++;
            }
            if (f[y * 400 + i] != want) { printf("run %d line %d x %d: %x, not %x\n", run, y, x, f[y * 400 + i], want); return 1; }
        }
        // Outside a level there is no wide picture.
        put8(0xF600, 0x8C); wide_line(c, 0); assert(!wide_frame());
    }
    printf("%ld side pixels match\n", pixels);
    printf("%ld side pixels match in a Sonic 1 map\n", big_chunks());
}
