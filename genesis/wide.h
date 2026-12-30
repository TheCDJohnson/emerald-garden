// A 16:9 picture from a console that draws 320 pixels a line. See wide.c.
#ifndef EG_WIDE_H
#define EG_WIDE_H
#include <stdint.h>

#define WIDE_W 400
#define WIDE_H 224
#define RING_TILES 14

struct wide_config {
    const uint16_t *ram;           // the console's work RAM, each word in the host's order. NULL turns this off
    uint16_t mode_at, mode;        // where the game keeps its mode, and the mode in a running level
    uint16_t zone_at;
    uint16_t camera_x, camera_y;   // of the level
    uint16_t back_x, back_y, back2_x;  // of the background, and of its second layer
    uint16_t layout, blocks;
    uint32_t back_follows;         // one bit per zone whose background is drawn a column at a time
    uint16_t row_mask;             // for Sonic 3, whose map has a list of rows: where the game keeps the mask for it. 0 for the others
    uint16_t big_chunks;           // 1 for the map of Sonic 1, which is made of pieces of 256 x 256 pixels instead of 128 x 128, and 2 for that of Sonic CD
    uint32_t mirrored;             // one bit per zone whose background is one picture as wide as the console's screen, with nothing beside it
    uint16_t rings;                // the first of the RING_TILES pictures of a ring in video memory, or 0. Only for the light in the 2.5D look
    // A piece of the level that only the sides would show, in one act (zone and act, or 0 for none): from this place to the right and above that line.
    uint16_t hide_in, hide_right_of, hide_above;
};

void wide_setup(const struct wide_config *config);
// The last frame, WIDE_W x WIDE_H, or NULL when it was not a level.
const uint32_t *wide_frame(void);
#endif
