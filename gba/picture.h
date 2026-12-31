// The picture of a Sonic Advance game, drawn a second time from what the console had in its video memory: 16:9, halfway
// between two pictures for 120 fps, and in three layers for the 2.5D look. See picture.c.
#pragma once
#include <stdbool.h>
#include <stdint.h>

#define SCREEN_W 240
#define SCREEN_H 160
#define ADV_W 284 // 16:9
#define ADV_SIDE ((ADV_W - SCREEN_W) / 2)
#define MOST_SPRITES 128
#define EXTRA_RINGS 24
#define EXTRA_ROWS 16 // pieces that carry a row of sprites on to the sides

// One of the two layers of the level. The game keeps the map in the cartridge and copies only what the console's screen shows.
struct level_map {
    uint32_t tiles_at;    // where the game puts it in video memory
    const uint16_t *tile; // 12 x 12 tiles for each block
    const uint8_t *map;
    int w, h, bytes;      // in blocks, and the size of one number
    int x, y;             // of the screen's corner in the level
};

struct picture_line {
    uint16_t dispcnt, bgcnt[4], h[4], v[4], win_h[2], win_v[2], win_in, win_out, blend, alpha, bright, mosaic;
    int32_t ax[2], ay[2];
    int16_t dx[2], dy[2];
    uint16_t palette; // number of the copy
};

struct picture_sprite { int x, y, w, h, bw, bh, dx, dy; uint16_t a0, a1, a2; bool known; uint8_t hud, ring; uint32_t looks; };

struct scene {
    bool ok, level;
    int left, sprites, px, py;
    struct level_map map[2];
    struct picture_line line[SCREEN_H];
    uint16_t palette[SCREEN_H + 1][512];
    int palettes;
    uint16_t oam[512];
    int width[4], moves[4]; // of backgrounds that are one picture, or 0
    struct picture_sprite sprite[MOST_SPRITES + EXTRA_RINGS + EXTRA_ROWS];
};

// A background that is one picture as wide as the console's screen or a little more, with nothing beside it. It goes on mirrored.
struct one_picture { uint8_t level, bg; int moves, width; }; // moves: how far a line may scroll and still be a part of it
// hud_frame: when the score's tiles move about, how far after the first of them the frame around the rings is, a sprite of 64 x 32.
// px, py: the player's place on the console's screen.
struct picture_numbers { int px, py; int hud_from, hud_to, hud_frame, ring_tile, level, ones; const struct one_picture *one; };

// Rings the game leaves out because its own screen ends before them, in places on the console's screen.
struct extra_ring { int x, y; };

struct layers3 { const uint32_t *back, *front, *sprites; int width; };
struct picture_stats { unsigned made, unlike, other, cut; };

extern struct picture_stats picture_count;
extern bool picture_wide, picture_layers;
extern int picture_smooth;
extern int picture_last_unlike;

// vram, palette and oam as the console has them; sw_* are the inner counters of the turned backgrounds.
void picture_line(int y, const uint16_t *io, const uint16_t *palette, bool palette_new, const int32_t affine[2][2]);
// real is the console's own picture. Returns nothing: ask for the results below.
void picture_finish(const uint8_t *vram, const uint16_t *oam, const uint32_t *real, bool level, const struct level_map map[2], const struct picture_numbers *n, const struct extra_ring *rings, int ring_n);
void picture_forget(void);
const uint32_t *picture_whole(void);          // ADV_W x SCREEN_H, or NULL
const uint32_t *picture_between(int *width);  // or NULL
const struct layers3 *picture_apart(int between); // or NULL
uint32_t picture_color(uint16_t c);
