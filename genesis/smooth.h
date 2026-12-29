// A picture halfway between the last two, for a 120 Hz screen. See smooth.c.
#ifndef EG_SMOOTH_H
#define EG_SMOOTH_H
#include <stdint.h>
#include "wide.h"

// How the last frames went, for the report.
struct smooth_stats { uint32_t made, unlike, other, cut; };

// 0 turns this off, 1 on. 2 looks at every second picture only, so that a test can compare the one between with the real one.
void smooth_setup(int on);
// The picture between the last one and the one before, or NULL. It is *width x 224: as wide as wide_frame() when that gives one, else 320.
const uint32_t *smooth_frame(int *width);
const struct smooth_stats *smooth_counts(void);

// The picture taken apart, for depth and light (app/src/main/cpp/stage.c). Pixels are the core's, with these in the highest byte:
#define LAYER_NONE 0
#define LAYER_HUD 64    // score, time, rings and lives, only among the sprites
#define LAYER_LOW 128
#define LAYER_THIN 16    // less than LOW or HIGH, only in the front: trees and flowers, which nobody can stand on
#define LAYER_HIGH 255  // in front of everything LOW
#define LAYER_RING 12   // among the sprites, more than LOW or less than HIGH: a ring, which gives light
struct layers { const uint32_t *back, *front, *sprites; int width; };  // width x 224 each. back has no holes
// Only a running level is taken apart. It needs the numbers for the 16:9 picture in 4:3 too. NULL turns this off.
void layers_setup(const struct wide_config *config);
// The last picture, or with between the one that smooth_frame() gives. NULL when there is none, or this drawing does not understand it.
const struct layers *layers_frame(int between);
#endif
