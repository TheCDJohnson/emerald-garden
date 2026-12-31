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

// The cartridge's title moves its picture line by line, with a DMA that would go on under the garden and pull its page around.
static void calm(struct mCore *core)
{
    for (int dma = 0; dma < 4; dma++) if (dma == 0 || dma == 3) core->busWrite16(core, 0x040000BA + dma * 12, 0);
}

bool tiny_enter(struct mCore *core, const struct tiny_numbers *n)
{
    struct GBA *gba = core->board;
    // A button that is still held, from the menu before, would take the cartridge to its title or reset it.
    core->setKeys(core, 0);
    for (int i = 0; i < BOOT_FRAMES; i++) {
        int now = gba->video.frameCounter;
        while (gba->video.frameCounter == now) core->step(core);
    }
    if (!until(core, n->mainLoop, 60)) return false;
    core->busWrite8(core, n->language, 1);
    calm(core);
    go(core, n->enter, n->mainLoop);
    for (int i = 0; i < 240; i++) {
        if (!until(core, n->gardenLoop, 60)) return false;
        calm(core);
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

static int32_t in_purse(int64_t rings) { return rings < 0 ? 0 : rings > TINY_RINGS ? TINY_RINGS : rings; }

void tiny_rings(struct mCore *core, const struct tiny_numbers *n, struct tiny_purse *purse)
{
    if (!purse->on) return;
    if (!tiny_there(core, n) || tiny_linked(core, n)) { purse->there = false; return; }
    int32_t now = core->busRead32(core, n->rings);
    if (purse->there || purse->join) {
        // The first time its own rings are all new.
        int32_t won = purse->join ? in_purse(now) : now - purse->total;
        purse->join = false;
        purse->change += won;
        purse->total = in_purse((int64_t)purse->total + won);
    }
    purse->there = true;
    purse->total = in_purse((int64_t)purse->total + purse->add);
    purse->add = 0;
    if (now != purse->total) core->busWrite32(core, n->rings, purse->total);
}

// Each part has its function first. The hand keeps its place at 10 and 14, and the menu its line at 14.
enum { PARTS = 70, PART = 36 };
static uint32_t part(struct mCore *core, const struct tiny_numbers *n, uint32_t function)
{
    for (int i = 0; i < PARTS; i++)
        if (core->busRead32(core, n->parts + i * PART) == function) return n->parts + i * PART;
    return 0;
}

enum { ICONS_Y = 12, ICONS_LOW = 24, ICON_HALF = 14 };

void tiny_icons(struct mCore *core, const struct tiny_numbers *n, int x)
{
    int side = -16;
    for (int i = 0; i < PARTS && side <= 16; i++) {
        uint32_t at = n->parts + i * PART;
        if (core->busRead32(core, at) != n->icons) continue;
        if (core->busRead16(core, at + 10) != x + side) core->busWrite16(core, at + 10, x + side);
        side += 32;
    }
}

// A finger on an icon counts as one in the middle of it, for the hand only opens a game from the upper part.
static void to_icon(struct mCore *core, const struct tiny_numbers *n, int *x, int *y)
{
    if (*y >= ICONS_LOW) return;
    for (int i = 0; i < PARTS; i++) {
        uint32_t at = n->parts + i * PART;
        if (core->busRead32(core, at) != n->icons) continue;
        int icon = (int16_t)core->busRead16(core, at + 10);
        if (*x >= icon - ICON_HALF && *x < icon + ICON_HALF) { *x = icon; *y = ICONS_Y; return; }
    }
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
                to_icon(core, n, &x, &y);
                core->busWrite16(core, hand + 10, x);
                core->busWrite16(core, hand + 14, y);
            }
        }
    }
    return finger->held > 2 && !finger->beside;
}

enum { KEY_A = 1, KEY_B = 2, READING = 240, IDLE = 60, CABLE_WAITS = 0x19 };

unsigned tiny_answer(struct mCore *core, const struct tiny_numbers *n, struct tiny_wait *wait, bool playing)
{
    int frame = ((struct GBA *)core->board)->video.frameCounter;
    bool next = frame != wait->frame, pressed = (frame & 15) < 4;
    wait->frame = frame;
    // The garden clears this byte in each turn and sets it again.
    if (next) { wait->talked = wait->talk; wait->talk = false; }
    if (tiny_there(core, n) && core->busRead8(core, n->talk)) wait->talk = true;
    if (!tiny_there(core, n)) { wait->message = wait->game = 0; return 0; }
    bool linked = core->busRead8(core, n->linked);
    if (core->busRead32(core, n->screen) != n->garden) {
        // A game that nobody has touched for a moment. Its rings come in when it ends, so somebody who plays is left alone.
        wait->message = 0;
        if (!linked || playing) wait->game = 0;
        else if (next && ++wait->game >= IDLE) {
            wait->game = 0;
            if (tiny_save(core, n)) return TINY_AGAIN;
        }
        return 0;
    }
    wait->game = 0;
    uint32_t cable = part(core, n, n->cable);
    if (cable && core->busRead8(core, cable + CABLE_WAITS)) {
        // Stays long enough to read, unless the Chao Garden tries again before that.
        if (next) wait->message++;
        return (linked || wait->message > READING) && pressed ? KEY_A : 0;
    }
    wait->message = 0;
    if (!linked || !pressed) return 0;
    return part(core, n, n->menu) ? KEY_B : wait->talk || wait->talked ? KEY_A : 0;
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
