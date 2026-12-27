// A picture halfway between the last two, for a 120 Hz screen. See smooth.c.
#ifndef EG_SMOOTH_H
#define EG_SMOOTH_H
#include <stdint.h>

// How the last frames went, for the report.
struct smooth_stats { uint32_t made, unlike, other, cut; };

// 0 turns this off, 1 on. 2 looks at every second picture only, so that a test can compare the one between with the real one.
void smooth_setup(int on);
// The picture between the last one and the one before, or NULL. It is *width x 224: as wide as wide_frame() when that gives one, else 320.
const uint32_t *smooth_frame(int *width);
const struct smooth_stats *smooth_counts(void);
#endif
