// Draws a level like a stage: its three layers at different depths, with light and shadow. See stage.c.
#ifndef EG_STAGE_H
#define EG_STAGE_H
#include <stdbool.h>
#include <stdint.h>

#define STAGE_W 400
#define STAGE_H 224 // of the Mega Drive. What is so many pixels large here looks as large with another console's picture

// What the player chose. All 0 draws the picture as it is.
struct stage_look {
    int blur;     // of the background: 0, 1 soft, 2 strong
    int depth;    // of the level: 0 flat, 1 a little, 2 deep
    int shadows;
    int light;
    bool sharp;   // the edges of the game's pixels, whatever the rest is
    float much;   // from 0, flat, to 1, all of the above
};

// Three layers of w x h pixels as in genesis/smooth.h, or only flat, as large, in the window's order.
struct stage_picture { const uint32_t *back, *front, *sprites, *flat; int w, h; };

// All with an OpenGL ES 3 context current, on one thread. Returns NULL, or why it cannot draw.
const char *stage_open(void);
// Fills out_w x out_h pixels of the current framebuffer, from x and y on.
void stage_draw(const struct stage_picture *p, const struct stage_look *look, int out_w, int out_h, int x, int y);
#endif
