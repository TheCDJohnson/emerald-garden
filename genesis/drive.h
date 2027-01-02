// Starts a Sega CD game without the console's own BIOS. See drive.c.
#ifndef EG_DRIVE_H
#define EG_DRIVE_H
#include <stddef.h>
#include <stdint.h>

// Changes to the game's files as they are read. The disc image itself is never written to. To call before a disc is loaded;
// copies everything. The list has one entry after the other, with every number in two bytes, the high one first:
//   n, offset, m, then n bytes to find, n bytes that say which of their bits count, and m bytes to put offset bytes further on.
//   With n = 0 the m bytes are new code, at the address offset where the BIOS would be (0x1000 to 0x1FFF).
void drive_setup(const uint8_t *list, size_t size);
// The 256 KB that hold the running level, in words of the host's order, or NULL without a disc.
const uint16_t *drive_level(void);
// What the drive did when the last state was saved, for a state that outlives the process. Writes at most drive_state_size bytes.
// Taking it back counts for the next state that is loaded.
#define drive_state_size 64
void drive_keep(uint8_t *to);
void drive_back(const uint8_t *from);
#endif
