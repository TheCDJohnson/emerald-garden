#include "tiny_garden.h"

#include <mgba/core/core.h>
#include <mgba/internal/arm/arm.h>
#include <mgba/internal/arm/isa-inlines.h>
#include <mgba/internal/gba/gba.h>

#include <fcntl.h>
#include <sys/file.h>
#include <unistd.h>

enum { BOOT_FRAMES = 90, FRAME = 280896 };

static struct ARMCore *cpu_of(struct mCore *core) { return core->cpu; }
static uint32_t at(struct mCore *core) { struct ARMCore *c = cpu_of(core); return c->gprs[ARM_PC] - (c->executionMode == MODE_THUMB ? 2 : 4); }

static void go(struct mCore *core, uint32_t to, uint32_t back)
{
    struct ARMCore *c = cpu_of(core);
    c->gprs[ARM_LR] = back | 1;
    c->gprs[ARM_PC] = to & ~1u;
    ThumbWritePC(c);
}

// Runs until the game is about to do what stands at "to".
static bool until(struct mCore *core, uint32_t to, int frames)
{
    struct GBA *gba = core->board;
    for (int start = gba->video.frameCounter; gba->video.frameCounter - start < frames;) {
        core->step(core);
        if (at(core) == to && cpu_of(core)->executionMode == MODE_THUMB && cpu_of(core)->privilegeMode != MODE_IRQ) return true;
    }
    return false;
}

bool tiny_enter(struct mCore *core, const struct tiny_numbers *n)
{
    struct GBA *gba = core->board;
    for (int i = 0; i < BOOT_FRAMES; i++) {
        int now = gba->video.frameCounter;
        while (gba->video.frameCounter == now) core->step(core);
    }
    if (!until(core, n->mainLoop, 60)) return false;
    core->busWrite8(core, n->language, 1);
    go(core, n->enter, n->mainLoop);
    for (int i = 0; i < 240; i++) {
        if (!until(core, n->gardenLoop, 60)) return false;
        if (tiny_there(core, n)) return true;
        core->step(core);
    }
    return false;
}

bool tiny_there(struct mCore *core, const struct tiny_numbers *n)
{
    uint32_t screen = core->busRead32(core, n->screen);
    return screen >> 24 == 2 && screen != n->first && core->busRead32(core, n->screen + 8) > 1;
}

bool tiny_left(struct mCore *core, const struct tiny_numbers *n)
{
    return core->busRead32(core, n->screen) == n->leaving && !core->busRead32(core, n->screen + 4);
}

bool tiny_save(struct mCore *core, const struct tiny_numbers *n)
{
    if (!until(core, n->gardenLoop, 60) || !tiny_there(core, n) || tiny_left(core, n)) return false;
    go(core, n->save, n->gardenLoop);
    core->step(core);
    return until(core, n->gardenLoop, 300);
}

bool tiny_linked(struct mCore *core, const struct tiny_numbers *n) { return tiny_there(core, n) && core->busRead8(core, n->linked); }

// Each part has its function first. The hand keeps its place at 10 and 14, and the menu its line at 14.
enum { PARTS = 70, PART = 36 };
static uint32_t part(struct mCore *core, const struct tiny_numbers *n, uint32_t function)
{
    for (int i = 0; i < PARTS; i++)
        if (core->busRead32(core, n->parts + i * PART) == function) return n->parts + i * PART;
    return 0;
}

unsigned tiny_touch(struct mCore *core, const struct tiny_numbers *n, struct tiny_finger *finger, int touch)
{
    int frame = ((struct GBA *)core->board)->video.frameCounter, x = touch >> 8, y = touch & 0xFF;
    if (touch < 0) { finger->held = 0; finger->beside = false; return 0; }
    if (frame != finger->frame || !finger->held) {
        finger->frame = frame;
        finger->held++;
        if (tiny_there(core, n) && core->busRead32(core, n->screen) == n->garden) {
            uint32_t menu = part(core, n, n->menu), hand = part(core, n, n->hand);
            if (menu) {
                // Its box lies in the middle of the picture, with a line of 16 for each.
                if (finger->held == 1) finger->beside = x < 57 || x >= 185 || y < 58 || y >= 104;
                if (!finger->beside) core->busWrite16(core, menu + 14, y >= 82);
            } else if (hand) {
                core->busWrite16(core, hand + 10, x);
                core->busWrite16(core, hand + 14, y);
            }
        }
    }
    return finger->held > 2 && !finger->beside;
}

int tiny_hold(const char *save, int ms)
{
    int file = open(save, O_CREAT | O_RDWR | O_CLOEXEC, 0600);
    if (file < 0) return -1;
    for (; flock(file, LOCK_EX | LOCK_NB); ms -= 20) {
        if (ms <= 0) { close(file); return -1; }
        usleep(20000);
    }
    return file;
}

void tiny_release(int hold) { if (hold >= 0) close(hold); }
