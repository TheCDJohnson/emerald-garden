// The Tiny Chao Garden drawn again from the console's own memory, as wide and as high as the screen: the scenery goes on in
// tiny_scenery.h, which is our own drawing, and the page with the numbers can stand by itself.
#pragma once
#include "tiny_garden.h"

enum tiny_part {
    TINY_WHOLE,  // the garden with the page at its right
    TINY_SCENE,  // the garden without the page
    TINY_PAGE,   // the page alone, in two columns, with four pixels for each dot
};
enum { TINY_IN_GARDEN = 1 << 24, TINY_IN_GAME = 2 << 24 };

// Whether the garden itself is on the screen, and not one of its games.
bool tiny_in_garden(struct mCore *core, const struct tiny_numbers *n);
// Draws w x h pixels, "stride" pixels from line to line. Outside the garden it is the console's picture with its background going on.
// Gives TINY_IN_ and where the console's own corner lies, (x + 256) * 256 + y, or 0 when there is nothing to draw, like the page during a game.
int tiny_look(struct mCore *core, const struct tiny_numbers *n, const uint32_t *picture, enum tiny_part part, uint32_t *to, int stride, int w, int h);
