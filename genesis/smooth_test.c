// Moves made-up levels and checks that the picture in between is the one the level would have shown halfway.
// Run: tools/test-wide.sh
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "vdp.h"
#include "wide.c"
#include "smooth.c"

static uint16_t ram[0x8000];
static vdp_context *c;
static pixel_t line_out[LINEBUF_SIZE];
static struct smooth_scene plain;
static void vput(uint32_t a, int v) { c->vdpmem[a & 0xFFFF] = v >> 8; c->vdpmem[(a + 1) & 0xFFFF] = v; }

// One picture of the level at (x, y) with the background at half the speed. Thing i stands in the level, Sonic on the screen.
static void picture(int x, int y, int spoil) {
    ram[0xEE00 >> 1] = x; ram[0xEE04 >> 1] = y; ram[0xEE0C >> 1] = y / 2;
    c->vsram[0] = y; c->vsram[1] = y / 2;
    for (int l = 0; l < 224; l++) { vput(0xFC00 + l * 4, -x); vput(0xFC02 + l * 4, -(x / 2)); }
    int n = 0;
#define PUT(sx, sy, size, word) do { uint32_t a = 0xF800 + n++ * 8; vput(a, (sy) + 128); c->vdpmem[a + 2] = size; c->vdpmem[a + 3] = n; vput(a + 4, word); vput(a + 6, (sx) + 128); } while (0)
    PUT(16, 8, 0x0D, 0x8500);
    PUT(150, 100, 0x0F, 0x2400 + (rand() % 4) * 16);
    for (int i = 0; i < 12; i++) if (1000 + i * 24 - x > -100 && 1000 + i * 24 - x < 480) PUT(1000 + i * 24 - x, 560 + i * 3 - y, 0x05, 0x4600);
    c->vdpmem[0xF800 + (n - 1) * 8 + 3] = 0;
    // What the console would show: this drawing itself, so a fault common to both is found only with a real game.
    for (int l = 0; l < 224; l++) {
        plain.line[l] = (struct smooth_line){-x, -(x / 2), y, y / 2, {0}, 1, 0x20};
        memcpy(plain.line[l].colors, c->colors, sizeof plain.line[l].colors);
    }
    plain.wide = 1; plain.left = 0;
    smooth_list(c, &plain);
    static pixel_t shown[224][320];
    smooth_draw(c, &plain, &plain, 0, shown[0], 320, 0);
    if (spoil) for (int i = 0; i < 2000; i++) shown[50 + i / 320][i % 320] ^= 0x55;
    for (int l = 0; l < 224; l++) { memcpy(line_out + BORDER_LEFT, shown[l], sizeof shown[l]); wide_line(c, l); smooth_line(c, l); }
}

int main(void) {
    c = calloc(1, sizeof *c + VRAM_SIZE);
    c->output = line_out;
    struct wide_config k = {ram, 0xF600, 0x0C, 0xFE10, 0xEE00, 0xEE04, 0xEE08, 0xEE0C, 0xEE10, 0x8000, 0x9000, 0};
    wide_setup(&k);
    smooth_setup(1);
    static uint32_t between[400 * 224];
    int width, checked = 0, hud = 0;
    for (int run = 0; run < 120; run++) {
        srand(run);
        for (int i = 0; i < 0xA800 / 2; i++) ram[i] = rand() ^ (unsigned)rand() << 8;
        // No tile may lie where the lists of sprites and of scrolling are, for those change.
        for (int i = 0x9000 / 2; i < 0xB000 / 2; i++) ram[i] = (ram[i] ^ rand()) & 0xFBFF;
        for (int i = 0; i < 0xC000; i++) c->vdpmem[i] = rand() % 3 ? rand() : 0;
        // Four sets of tiles that look the same, as Sonic uses new ones all the time.
        for (int i = 0; i < 512; i++) for (int t = 1; t < 4; t++) c->vdpmem[(0x400 + t * 16) * 32 + i] = c->vdpmem[0x400 * 32 + i];
        for (int i = 0; i < 64; i++) c->colors[i] = 0x1000 + i;
        c->regs[REG_MODE_2] = BIT_DISP_EN | BIT_MODE_5; c->regs[REG_MODE_4] = BIT_H40; c->regs[REG_SCROLL] = 1; c->regs[REG_MODE_3] = 3;
        c->regs[REG_HSCROLL] = 0x3F; c->regs[REG_SCROLL_A] = 0x30; c->regs[REG_SCROLL_B] = 7; c->regs[REG_SAT] = 0x7C; c->regs[REG_BG_COLOR] = 0x20; c->inactive_start = 224;
        ram[0xF600 >> 1] = 0x0C00; ram[0xFE10 >> 1] = 0;
        for (int i = 0; i < 64 * 32; i++) { vput(0xE000 + i * 2, rand() & 0xFBFF); vput(0xC000 + i * 2, rand() & 0xFBFF); }
        layers_setup(&k);
        // Steps of 4 pixels, so half of the background's step is a whole pixel too.
        int x = 4 * (150 + rand() % 60), y = 4 * (110 + rand() % 40), dx = 4 * (rand() % 9 - 4), dy = 4 * (rand() % 9 - 4);
        picture(x - dx, y - dy, 0);
        assert(!smooth_frame(&width) || run);
        picture(x, y, 0);
        if (!smooth_frame(&width)) { printf("run %d: no picture in between\n", run); return 1; }
        assert(width == 400);
        memcpy(between, smooth_pixels, sizeof between);
        const struct layers *l = layers_frame(1);
        assert(l && l->width == 400 && layers_frame(0));
        for (int i = 0; i < 400 * 224; i++) {
            uint32_t s = l->sprites[i], f = l->front[i], p = s >> 24 && !(f >> 24 >= LAYER_HIGH - LAYER_THIN && s >> 24 >= LAYER_LOW && s >> 24 < LAYER_HIGH - LAYER_THIN) ? s : f >> 24 ? f : l->back[i];
            // Black counts too: only the highest byte says that there is nothing.
            if ((p ^ between[i]) & 0xFFFFFF) { printf("run %d: the layers do not make the picture at %d\n", run, i); return 1; }
            hud += s >> 24 == LAYER_HUD;
        }
        uint8_t scroll[224 * 4]; memcpy(scroll, c->vdpmem + 0xFC00, sizeof scroll);
        picture(x - dx / 2, y - dy / 2, 0);
        static pixel_t want[400 * 224];
        smooth_draw(c, smooth_was, smooth_was, 0, want, 400, smooth_was->left);
        int wrong = 0;
        for (int i = 0; i < 400 * 224; i++) wrong += want[i] != between[i];
        if (wrong) { printf("run %d by %d, %d: %d wrong pixels\n", run, dx, dy, wrong); return 1; }
        checked += 400 * 224;
        // A picture that is not what this drawing expects gives nothing, and neither does the next one, nor a jump.
        picture(x, y, 1); assert(!smooth_frame(&width));
        picture(x, y, 0); assert(!smooth_frame(&width));
        picture(x, y, 0); assert(smooth_frame(&width));
        picture(x + 200, y, 0); assert(!smooth_frame(&width));
    }
    assert(hud);
    ram[0xF600 >> 1] = 0x8C00; picture(800, 400, 0); assert(!layers_frame(0)); ram[0xF600 >> 1] = 0x0C00;
    smooth_setup(0); picture(800, 400, 0); assert(!smooth_frame(&width) && layers_frame(0) && !layers_frame(1));
    layers_setup(NULL); picture(800, 400, 0); assert(!layers_frame(0));
    printf("%d pixels in between match\n", checked);
    if (getenv("TIMES")) {
        struct timespec a, b; clock_gettime(CLOCK_MONOTONIC, &a);
        for (int i = 0; i < 300; i++) smooth_draw(c, smooth_was, smooth_was, 1, smooth_pixels, 400, 40);
        clock_gettime(CLOCK_MONOTONIC, &b);
        printf("%.2f ms a picture\n", ((b.tv_sec - a.tv_sec) * 1e3 + (b.tv_nsec - a.tv_nsec) / 1e6) / 300);
    }
}
