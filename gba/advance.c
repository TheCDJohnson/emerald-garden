// Runs the three Sonic Advance games on mGBA for the app, as a libretro core.
//
// The app reads one block of the console's memory and nothing else (LevelGuide.kt). The Advance games keep things in other
// places and shapes, so this makes a block of 64 KB with what the app needs, the same for all three, and passes on to the game
// what the app writes there. The places in it stand below and in the profiles.
//
// Some things have no place in the game's memory: an act that begins, an enemy that breaks, an act that is over. For those
// the game stops at an instruction and this looks at it (a breakpoint in the copy of the game in memory, never in the file).
// All addresses come from the profile, as lines of "name=value".
#include "picture.h"
#include "../genesis/smooth.h"
#include "../genesis/wide.h"
#include <libretro.h>
#include <mgba/core/config.h>
#include <mgba/core/core.h>
#include <mgba/core/log.h>
#include <mgba/internal/arm/arm.h>
#include <mgba/internal/arm/isa-inlines.h>
#include <mgba/gba/core.h>
#include <mgba/internal/gba/gba.h>
#include <mgba/internal/gba/renderers/video-software.h>
#include <mgba-util/audio-buffer.h>
#include <mgba-util/vfs.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

// ---- the block the app sees ----

#define RAM 0x10000
enum {
    AT_REQUEST = 0x100, AT_MODE = 0x102, AT_ZONE = 0x104, AT_ACT = 0x105, AT_RESTART = 0x106, AT_FRAMES = 0x108, AT_PAUSED = 0x10A,
    AT_LIVES = 0x10C, AT_CHECKPOINT = 0x10D, AT_RINGS = 0x10E, AT_MINUTE = 0x110, AT_SECOND = 0x111, AT_WHO = 0x114, AT_CAMERA = 0x118,
    AT_X = 0x200, AT_Y = 0x202, AT_XS = 0x204, AT_YS = 0x206, AT_GS = 0x208, AT_STATUS = 0x20B, AT_ROUTINE = 0x20C, AT_AIR = 0x20D,
    AT_HELD = 0x20E, AT_SAFE = 0x210, AT_LAYER = 0x214, AT_TABLE = 0x400, SLOTS = 16, SLOT = 16,
};
enum { MODE_BOOT = 0, MODE_WAIT = 4, MODE_LEVEL = 0x0C, MODE_LOADING = 0x8C, MODE_AWAY = 0x10 };
enum { PLAYING = 2, DEAD = 6, IN_AIR = 2, ROLLING = 4, ON_OBJECT = 8, ENEMY = 1, BROKEN = 0x27, BY_PLAYER = 0x80, CLEARED = 0x7F00 };

static uint16_t ram[RAM / 2];
static uint8_t before[0x300]; // as this left it, to see what the app wrote
static int get8(int at) { return ((uint8_t *)ram)[at ^ 1]; }
static void put8(int at, int v) { ((uint8_t *)ram)[at ^ 1] = v; }
static int get16(int at) { return ram[at >> 1]; }
static void put16(int at, int v) { ram[at >> 1] = v; }
static bool wrote(int at, int n) { for (int i = 0; i < n; i++) if (get8(at + i) != before[at + i]) return true; return false; }

// ---- the profile's numbers ----

#define NUMBERS(X) \
    X(game) X(mainLoop) X(destroyTasks) X(prepare) X(startLevel) X(level) X(levelBytes) X(who) X(gameMode) X(lives) X(rings) X(courseTime) X(timeBytes) \
    X(stageTime) X(stageTask) X(stageFlags) X(countsDown) X(currentTask) X(player) X(x) X(speed) X(state) X(layer) X(safe) X(air) X(fall) \
    X(deadFlag) X(airFlag) X(rollFlag) X(objectFlag) X(heldFlag) X(checkpoint) X(killed) X(enemies) X(enemyBytes) X(mapA) X(mapB) X(mapBytes) X(hudFrom) X(hudTo) X(hudFrame) X(loadTiles) X(language) X(languageIs) \
    X(ringTile) X(ringTask) X(ringList) X(cleared) X(lastLevel) X(copyFrom1) X(copyTo1) X(copyFrom2) X(copyTo2) X(clear1) X(partner) X(buttons)
#define X(n) static uint32_t n;
NUMBERS(X)
#undef X
#define MOST 12
static uint32_t death[MOST], tooFarLeft[MOST], tooFarRight[MOST], blink[MOST];
static struct one_picture one[16];
static int deaths, lefts, rights, blinks, ones;

void drive_setup(const uint8_t *text, size_t n)
{
    char *all = malloc(n + 1);
    if (!all) return;
    memcpy(all, text, n);
    all[n] = 0;
    for (char *line = all, *end; line && *line; line = end) {
        end = strchr(line, '\n');
        if (end) *end++ = 0;
        char *is = strchr(line, '=');
        if (!is) continue;
        *is++ = 0;
        uint32_t v = strtoul(is, NULL, 16);
#define X(n) if (!strcmp(line, #n)) n = v;
        NUMBERS(X)
#undef X
        if (!strcmp(line, "death") && deaths < MOST) death[deaths++] = v;
        if (!strcmp(line, "tooFarLeft") && lefts < MOST) tooFarLeft[lefts++] = v;
        // two digits for the level, one for the background, two for how far it moves and three for how wide it is
        if (!strcmp(line, "onePicture") && ones < 16) one[ones++] = (struct one_picture){v >> 24, v >> 20 & 15, v >> 12 & 255, v & 0xFFF};
        if (!strcmp(line, "blink") && blinks < MOST) blink[blinks++] = v;
        if (!strcmp(line, "tooFarRight") && rights < MOST) tooFarRight[rights++] = v;
    }
    free(all);
}

// ---- the game ----

static retro_environment_t environment;
static retro_video_refresh_t give_picture;
static retro_audio_sample_batch_t give_sound;
static retro_input_poll_t poll_input;
static retro_input_state_t ask_input;
static retro_log_printf_t say;

static struct mCore *core;
static struct GBA *gba;
static struct ARMCore *cpu;
static mColor screen[SCREEN_W * SCREEN_H];
static uint32_t real[SCREEN_W * SCREEN_H];
static struct GBAVideoRenderer drawer; // the functions of mGBA's own
static bool palette_new, wide_on, layers_on;
static struct level_map maps[2];
static struct picture_numbers seen;
static struct extra_ring extra[EXTRA_RINGS];
static int extras;

// What a saved state must hold besides the console's.
static struct state {
    uint32_t mode, zone, level, wanted, step, frames, count, clock, still, lives_out, gone, checkpoints, checkpoint_x, who;
    uint32_t dying, is_over, ring_list, broken[SLOTS], phase[SLOTS], next, invincible, start, paused, shown;
} s;

static uint32_t r32(uint32_t a)
{
    a &= ~3u;
    if (a >> 24 == 3) return ((uint32_t *)gba->memory.iwram)[(a & 0x7FFF) >> 2];
    if (a >> 24 == 2) return ((uint32_t *)gba->memory.wram)[(a & 0x3FFFF) >> 2];
    if (a >> 25 == 4 && (a & 0x1FFFFFF) < gba->memory.romSize) return ((uint32_t *)gba->memory.rom)[(a & 0x1FFFFFF) >> 2];
    return 0;
}
static uint32_t r16(uint32_t a) { return r32(a) >> (a & 2) * 8 & 0xFFFF; }
static uint32_t r8(uint32_t a) { return r32(a) >> (a & 3) * 8 & 0xFF; }
static void w(uint32_t a, uint32_t v, int n)
{
    uint8_t *m = a >> 24 == 3 ? (uint8_t *)gba->memory.iwram + (a & 0x7FFF) : a >> 24 == 2 ? (uint8_t *)gba->memory.wram + (a & 0x3FFFF) : NULL;
    if (m) memcpy(m, &v, n);
}
static void *rom_at(uint32_t a) { return a >> 25 == 4 && (a & 0x1FFFFFF) < gba->memory.romSize ? (uint8_t *)gba->memory.rom + (a & 0x1FFFFFF) : NULL; }

// ---- where the game stops ----

enum kind { MAIN_LOOP, DEATH, KILL, CLEAR, RINGS, FAR_LEFT, FAR_RIGHT, BLINK };
static struct { uint32_t at; uint16_t was; enum kind kind; } stops[64];
static int stop_n;

static void stop_at(uint32_t at, enum kind kind)
{
    uint16_t *op = rom_at(at);
    if (!op || stop_n >= 64) return;
    stops[stop_n].at = at; stops[stop_n].was = *op; stops[stop_n].kind = kind;
    *op = 0xBE00 | stop_n++;
}

static void go(uint32_t to) { cpu->gprs[ARM_PC] = to & ~1u; ThumbWritePC(cpu); }
static void call(uint32_t to, uint32_t a, uint32_t b) { cpu->gprs[0] = a; cpu->gprs[1] = b; cpu->gprs[ARM_LR] = mainLoop | 1; go(to); }

static uint32_t me(void) { return player + (game == 3 ? r8(level - 0xE + 6) * partner : 0); }
static uint32_t state_of(void) { return r32(me() + state); }

// Steps on the way into the act the app wants, one at each turn of the game's main loop. Returns whether it called the game.
static bool begin_level(void)
{
    if (s.step == 1) {
        s.step = 2;
        if (game != 3) { call(destroyTasks, 0, 0xFFFF); return true; }
    }
    if (s.step == 3) { s.step = 4; call(startLevel, 0, 0); return true; }
    s.step = prepare ? 3 : 4;
    w(gameMode, 0, 1);
    if (language) w(language, languageIs, 1);
    w(lives, 3, 1);
    if (game == 3) {
        // Four players in the game's memory: who is played, the partner, and two that are not there.
        static const uint8_t role[4] = {1, 2, 0, 0}, with[4] = {1, 0, 3, 2};
        w(level - 0xE + 6, 0, 1);
        for (int i = 0; i < 4; i++) {
            uint32_t p = player + i * partner;
            w(p, 0, 4);
            int is = i ? (s.who == 2 ? 0 : 2) : s.who; // Tails goes with everyone, and Sonic with Tails
            if (i < 2) w(p + 0x2A, (r8(p + 0x2A) & 0xF0) | is, 1);
            w(p + 0x2B, (r8(p + 0x2B) & 0xE0) | role[i] << 2 | with[i], 1);
        }
        if (buttons) { w(buttons, 1, 2); w(buttons + 2, 2, 2); w(buttons + 4, 0x100, 2); } // A jumps, B attacks, R does the rest
        call(startLevel, s.level, 0);
        return true;
    }
    w(copyTo1, r8(copyFrom1), 1);
    w(copyTo2, r8(copyFrom2), 1);
    w(clear1, 0, 1);
    w(level, s.level, 1);
    w(who, s.who, 1);
    w(stageFlags, 0, 2);
    call(prepare ? prepare : startLevel, 0, 0);
    return true;
}

static bool stage_there(void) { uint32_t t = r32(stageTask); return t >> 24 == 3 && r32(t + 8) >> 24 == 8; }
static int level_now(void) { return levelBytes == 2 ? r16(level) : r8(level); }

// One level loses the tiles of its backgrounds when it begins: too much waits to be copied in the first picture, and the
// list for it goes round. So this copies them for every struct Background (see read_map) that still waits.
static void load_tiles(void)
{
    for (uint32_t at = 0x03000000; at < 0x03007000; at += 4) {
        uint32_t from = r32(at), to = r32(at + 4), size = r32(at + 8);
        const uint8_t *tiles = rom_at(from);
        if (!tiles || to >> 16 != 0x0600 || !size || size > 0x8000 || (to & 0xFFFF) + size > 0x10000 || r32(at + 0xC) >> 16 != 0x0600 || !rom_at(r32(at + 0x10)) || !rom_at(from + size)) continue;
        memcpy((uint8_t *)gba->video.vram + (to & 0xFFFF), tiles, size);
        w(at + 8, 0, 4);
    }
}

static void read_map(struct level_map *m, uint32_t at)
{
    // struct Background, the same in all three games.
    uint32_t tiles = r32(at + 0x10), map = r32(at + 0x38), to = r32(at + 0xC);
    *m = (struct level_map){.tiles_at = to & 0xFFFF, .tile = rom_at(tiles), .map = rom_at(map), .w = r16(at + 0x3C), .h = r16(at + 0x3E), .bytes = mapBytes, .x = (int16_t)r16(at + 0x30), .y = (int16_t)r16(at + 0x32)};
    if (to >> 16 != 0x0600 || !m->tile || !m->w || !m->h || m->w > 1024 || m->h > 1024 || r32(at + 0x14) != 0x000C000C) m->map = NULL;
}

// The rings beside the console's own screen. The game's list has a part for every 256 x 256 pixels.
static void read_rings(void)
{
    extras = 0;
    const struct level_map *m = maps[0].map ? maps : maps + 1;
    uint32_t list = s.ring_list + 4;
    if (!wide_on || !m->map || s.ring_list >> 24 != 2) return;
    int w_ = r16(list), h_ = r16(list + 4);
    if (!w_ || !h_ || w_ > 256 || h_ > 256) return;
    list += 8;
    for (int side = 0; side < 2; side++) {
        int from = side ? m->x + SCREEN_W : m->x - 2 * ADV_SIDE - 16, to = side ? m->x + SCREEN_W + 2 * ADV_SIDE + 16 : m->x;
        for (int ry = m->y >> 8; ry <= (m->y + SCREEN_H + 16) >> 8; ry++) for (int rx = from >> 8; rx <= to >> 8; rx++) {
            if (rx < 0 || ry < 0 || rx >= w_ || ry >= h_) continue;
            uint32_t at = r32(list + (ry * w_ + rx) * 4);
            if (!at) continue;
            at += list - 8;
            for (int i = 0; i < 256; i++, at += 2) {
                int x = r8(at), y = r8(at + 1);
                if (x == 0xFF) break;
                if (x == 0xFE) continue;
                x = rx * 256 + x * 8 - m->x - 8; y = ry * 256 + y * 8 - m->y - 16;
                if ((side ? x < SCREEN_W - 24 : x > 8) || x < -2 * ADV_SIDE - 16 || x > SCREEN_W + 2 * ADV_SIDE || y <= -16 || y >= SCREEN_H) continue;
                if (extras < EXTRA_RINGS) extra[extras++] = (struct extra_ring){x, y};
            }
        }
    }
}

// Every turn of the game's main loop, just before it moves everything. What it drew the last time goes to the screen now.
static bool main_loop(void)
{
    s.frames++;
    if (s.mode == MODE_BOOT && s.frames > 60) s.mode = MODE_WAIT;
    if (s.wanted) { s.wanted = 0; s.step = 1; s.mode = MODE_LOADING; s.gone = s.lives_out = s.is_over = s.dying = s.checkpoints = 0; s.count = 0; s.ring_list = 0; s.shown = 0; }
    if (s.step && s.step < 4 && begin_level()) return true;
    if (s.step == 4) {
        // The app has to see that it loads, for one frame at least. The first two games can be done sooner.
        if (s.shown && stage_there() && level_now() == (int)s.level && (game != 3 || state_of())) {
            s.step = 0;
            if (loadTiles && s.level == loadTiles) load_tiles();
            s.mode = MODE_LEVEL;
            s.checkpoint_x = r16(checkpoint);
        }
        return false;
    }
    read_map(maps, mapA);
    read_map(maps + 1, mapB);
    if (s.mode != MODE_LEVEL && s.mode != MODE_AWAY) return false;
    read_rings();
    uint32_t t = r32(stageTime);
    bool there = stage_there();
    if (t != s.clock) { s.clock = t; s.count++; s.still = s.paused = 0; } else if (++s.still == 3 && s.start) s.paused = 1;
    if (r16(checkpoint) != s.checkpoint_x) { s.checkpoint_x = r16(checkpoint); if (s.checkpoint_x) s.checkpoints++; }
    if (!s.is_over && level_now() != (int)s.level && game != 3) s.is_over = 1;
    // The last levels of a game go on to its endings, and keep their numbers.
    if (there || !r8(lives)) s.gone = 0; else s.gone++;
    if (lastLevel && s.level >= lastLevel && s.gone > 20) s.is_over = 1;
    // Away from the pause menu: somebody chose to quit.
    s.mode = there || s.gone < 8 ? MODE_LEVEL : s.paused ? MODE_WAIT : MODE_AWAY;
    if (game == 3) {
        if (level_now() != (int)s.level && !s.is_over) s.mode = MODE_WAIT; // it went away without the end of an act
        s.lives_out = !r8(lives) && state_of() & deadFlag ? s.lives_out + 1 : 0;
    } else s.lives_out = !r8(lives) ? s.lives_out + 1 : 0;
    if (s.lives_out > 240 && !s.is_over) s.mode = MODE_WAIT;
    return false;
}

static uint32_t enemy_list(void)
{
    uint32_t t = r32(enemies), list = t >> 24 == 3 ? r32(0x03000000 + r16(t + 6) + 8) : 0;
    return list >> 24 == 2 ? list : 0;
}

// Which one of the game's list of enemies this is, from 1. The list has a part for every 256 x 256 pixels of the level, each
// with an end. 0 is not in it: a part of a boss, or what another enemy let out.
static int number_of(uint32_t entity)
{
    uint32_t list = enemy_list();
    if (!list || entity <= list || entity >= list + r32(list) + 4) return 0;
    int parts = r32(list + 4) * r32(list + 8), n = 0;
    for (int i = 0; i < parts && i < 0x4000; i++) {
        uint32_t at = r32(list + 12 + i * 4);
        if (!at) continue;
        for (at += list + 4; r8(at) != 0xFF && at < list + 0x10000; at += enemyBytes) { n++; if (at == entity) return n; }
    }
    return 0;
}

static void add_broken(uint32_t entity)
{
    int i = s.next++ % SLOTS;
    s.broken[i] = number_of(entity);
    s.phase[i] = 1;
}

// The enemy whose turn it is: the first address in its data that lies in the list of enemies.
static uint32_t enemy_now(void)
{
    uint32_t task = r32(currentTask), list = enemy_list();
    if (!list || task >> 24 != 3) return 0;
    uint32_t data = 0x03000000 + r16(task + 6), end = list + r32(list) + 4;
    for (int i = 0; i < 0x100; i += 4) {
        uint32_t v = r32(data + i);
        if (v > list && v < end) return v;
    }
    return 0;
}

static void flags(int a, int b)
{
    cpu->cpsr.n = a - b < 0; cpu->cpsr.z = a == b; cpu->cpsr.c = (uint32_t)a >= (uint32_t)b; cpu->cpsr.v = 0;
}

static void stopped(struct ARMCore *c, int number)
{
    if (number >= stop_n) return;
    const uint16_t was = stops[number].was;
    int reg = was >> 8 & 7;
    switch (stops[number].kind) {
    case MAIN_LOOP:
        if (main_loop()) return;
        break;
    case DEATH:
        if (!s.invincible || s.mode != MODE_LEVEL) break;
        if (game == 3) { // the function that kills: r0 is who
            if (c->gprs[0] != (int32_t)me()) break;
            s.dying = 1;
            go(c->gprs[ARM_LR]);
            return;
        }
        // "cmp rN, #0", and rN is not 0 when the player has to die.
        if (!c->gprs[reg]) break;
        c->gprs[reg] = 0;
        w(me() + state, state_of() & ~deadFlag, 4);
        if (game == 1) c->gprs[6] &= ~deadFlag;
        s.dying = 1;
        break;
    case KILL:
        if (s.mode != MODE_LEVEL) break;
        if (game != 3) add_broken(enemy_now());
        else if (r32(c->gprs[0] + 4)) add_broken(r32(c->gprs[0]));
        break;
    case CLEAR:
        if (s.mode == MODE_LEVEL) s.is_over = 1;
        break;
    case RINGS: s.ring_list = r32(0x03000000 + r16(r32(currentTask) + 6) + ringList); break;
    case BLINK: if (s.invincible) c->gprs[reg] = 0; break; // whoever cannot be hurt for long need not blink
    case FAR_LEFT: if (!wide_on) break; flags(c->gprs[reg] + 46, 0); return;
    case FAR_RIGHT: if (!wide_on) break; flags(c->gprs[reg] - 46, was & 0xFF); return;
    }
    ARMRunFake(c, was);
}

// ---- from the app and to the app ----

static void from_app(void)
{
    if (get16(AT_REQUEST) & 0x8000) {
        s.zone = get16(AT_REQUEST) >> 8 & 0x7F;
        s.level = get16(AT_REQUEST) & 0xFF;
        s.who = get16(AT_WHO);
        s.wanted = 1;
        s.mode = MODE_LOADING;
        s.count = 0;
        put16(AT_REQUEST, 0);
        put16(AT_RINGS, 0);
        return;
    }
    s.invincible = get16(AT_SAFE) != 0 && s.mode == MODE_LEVEL;
    if (s.mode != MODE_LEVEL || s.step) return;
    uint32_t p = me();
    if (wrote(AT_LIVES, 1)) w(lives, get8(AT_LIVES), 1);
    if (wrote(AT_MINUTE, 2)) w(courseTime, (get8(AT_MINUTE) * 60 + get8(AT_SECOND)) * 60, timeBytes);
    if (s.invincible) {
        if ((int16_t)r16(p + safe) < 5) w(p + safe, 5, 2);
        w(p + air, get8(AT_AIR), 1);
        if (countsDown && r16(stageFlags) & countsDown && r32(courseTime) < 600) w(courseTime, 1200, timeBytes);
    }
    if (s.dying && get8(AT_ROUTINE) == PLAYING) {
        s.dying = 0;
        w(p + x, get16(AT_X) << 8, 4);
        w(p + x + 4, get16(AT_Y) << 8, 4);
        for (int i = 0; i < 3; i++) w(p + speed + i * 2, 0, 2);
        w(p + layer, get8(AT_LAYER), 1);
        w(p + state, (state_of() & ~(deadFlag | rollFlag | objectFlag | heldFlag)) | airFlag, 4);
        if (fall) w(p, fall | 1, 4);
    }
}

static void to_app(void)
{
    uint32_t p = me(), st = state_of();
    bool in = s.mode == MODE_LEVEL && !s.step;
    put8(AT_MODE, s.mode);
    put16(AT_RESTART, 0);
    put16(AT_ZONE, in && s.is_over ? CLEARED : s.zone << 8 | s.level);
    put16(AT_FRAMES, s.count);
    // The game stands still on purpose when its main loop goes on.
    static uint32_t last_frames;
    put16(AT_PAUSED, in && s.still > 1 && s.frames != last_frames);
    last_frames = s.frames;
    put16(AT_SAFE, 0);
    if (in) {
        uint32_t t = timeBytes == 4 ? r32(courseTime) : r16(courseTime);
        put8(AT_LIVES, r8(lives));
        // The first two games take the rings away and go to their next level some frames before the app hears that the act is over.
        if (!s.is_over && level_now() == (int)s.level && r32(stageTime)) put16(AT_RINGS, r16(rings));
        put8(AT_MINUTE, t / 3600);
        put8(AT_SECOND, t / 60 % 60);
        put8(AT_CHECKPOINT, s.checkpoints);
        put16(AT_CAMERA, maps[0].x);
        put16(AT_X, r32(p + x) >> 8);
        put16(AT_Y, r32(p + x + 4) >> 8);
        for (int i = 0; i < 3; i++) put16(AT_XS + i * 2, r16(p + speed + i * 2));
        put8(AT_STATUS, (st & airFlag ? IN_AIR : 0) | (st & rollFlag ? ROLLING : 0) | (st & objectFlag ? ON_OBJECT : 0));
        put8(AT_HELD, (st & heldFlag) != 0);
        put8(AT_LAYER, r8(p + layer));
        put8(AT_AIR, r8(p + air));
        put8(AT_ROUTINE, s.dying || st & deadFlag ? DEAD : PLAYING);
    }
    for (int i = 0; i < SLOTS; i++) {
        int at = AT_TABLE + i * SLOT;
        put8(at, s.phase[i] == 1 ? ENEMY : s.phase[i] == 2 ? BROKEN : 0);
        put8(at + 1, s.phase[i] == 2 ? BY_PLAYER : 0);
        put16(at + 4, s.phase[i] ? s.broken[i] : 0);
        if (in && s.phase[i]) s.phase[i] = s.phase[i] == 1 ? 2 : 0;
    }
    if (s.mode == MODE_LOADING && !s.wanted) s.shown = 1;
    for (int i = 0; i < (int)sizeof before; i++) before[i] = get8(i);
}

// ---- the picture ----

// The same level has no letters for its title either, which would be there for two seconds.
static bool hidden(void) { return loadTiles && s.level == loadTiles && s.mode == MODE_LEVEL && s.count < 170; }

static void palette_write(struct GBAVideoRenderer *r, uint32_t a, uint16_t v) { palette_new = true; drawer.writePalette(r, a, v); }

static void line_done(struct GBAVideoRenderer *r, int y)
{
    if ((picture_wide || picture_layers || picture_smooth) && y < SCREEN_H) {
        const struct GBAVideoSoftwareRenderer *sw = (const struct GBAVideoSoftwareRenderer *)r;
        const int32_t a[2][2] = {{sw->bg[2].sx, sw->bg[2].sy}, {sw->bg[3].sx, sw->bg[3].sy}};
        picture_line(y, gba->memory.io, gba->video.palette, palette_new, a);
        palette_new = false;
    }
    drawer.drawScanline(r, y);
}

static void screen_done(struct GBAVideoRenderer *r)
{
    drawer.finishFrame(r);
    for (int i = 0; i < SCREEN_W * SCREEN_H; i++) { // mGBA has red in the lowest byte
        uint32_t c = screen[i], a = (c >> 3 & 31) | (c >> 11 & 31) << 5 | (c >> 19 & 31) << 10;
        real[i] = picture_color(a);
    }
    seen.level = s.level;
    seen.px = (int16_t)(get16(AT_X) - maps[0].x); seen.py = (int16_t)(get16(AT_Y) - maps[0].y);
    picture_finish((const uint8_t *)gba->video.vram, gba->video.oam.raw, real, s.mode == MODE_LEVEL && !s.step && !hidden(), maps, &seen, extra, extras);
}

static void hook_drawer(void)
{
    struct GBAVideoRenderer *r = gba->video.renderer;
    if (r->drawScanline == line_done) return;
    drawer = *r;
    r->drawScanline = line_done;
    r->finishFrame = screen_done;
    r->writePalette = palette_write;
}

void wide_setup(const struct wide_config *c) { picture_wide = wide_on = c != NULL; picture_forget(); }
const uint32_t *wide_frame(void) { return picture_whole(); }
void wide_size(int *width, int *height) { *width = ADV_W; *height = SCREEN_H; }
void smooth_setup(int on) { picture_smooth = on; }
const uint32_t *smooth_frame(int *width) { return picture_between(width); }
const struct smooth_stats *smooth_counts(void) { return (const struct smooth_stats *)&picture_count; }
void layers_setup(const struct wide_config *c) { picture_layers = layers_on = c != NULL; }
const struct layers *layers_frame(int between) { return (const struct layers *)picture_apart(between); }

// ---- libretro ----

static void log_line(struct mLogger *l, int category, enum mLogLevel level, const char *format, va_list args)
{
    (void)l; (void)category;
    if (!say || !(level & (mLOG_FATAL | mLOG_ERROR))) return;
    char text[256];
    vsnprintf(text, sizeof text, format, args);
    say(RETRO_LOG_ERROR, "%s\n", text);
}
static struct mLogger logger = {.log = log_line};

void retro_set_environment(retro_environment_t f) { environment = f; }
void retro_set_video_refresh(retro_video_refresh_t f) { give_picture = f; }
void retro_set_audio_sample(retro_audio_sample_t f) { (void)f; }
void retro_set_audio_sample_batch(retro_audio_sample_batch_t f) { give_sound = f; }
void retro_set_input_poll(retro_input_poll_t f) { poll_input = f; }
void retro_set_input_state(retro_input_state_t f) { ask_input = f; }
unsigned retro_api_version(void) { return RETRO_API_VERSION; }
void retro_set_controller_port_device(unsigned port, unsigned device) { (void)port; (void)device; }
void retro_get_system_info(struct retro_system_info *i) { *i = (struct retro_system_info){"mGBA for Emerald Garden", "1", "gba", true, false}; }

void retro_init(void)
{
    struct retro_log_callback l = {0};
    if (environment(RETRO_ENVIRONMENT_GET_LOG_INTERFACE, &l)) say = l.log;
    int format = RETRO_PIXEL_FORMAT_XRGB8888;
    environment(RETRO_ENVIRONMENT_SET_PIXEL_FORMAT, &format);
    mLogSetDefaultLogger(&logger);
}
void retro_deinit(void) {}

static bool complete(void)
{
#define X(n) if (!n && strcmp(#n, "layer") && strcmp(#n, "lastLevel") && strcmp(#n, "cleared") && strcmp(#n, "countsDown") && strcmp(#n, "fall") && strcmp(#n, "hudFrame") && strcmp(#n, "loadTiles") && strcmp(#n, "prepare") && strcmp(#n, "buttons") && strncmp(#n, "language", 8) && strcmp(#n, "x") \
        && !(game == 3 && (!strcmp(#n, "destroyTasks") || !strcmp(#n, "who") || !strncmp(#n, "copy", 4) || !strcmp(#n, "clear1"))) && !(game != 3 && !strcmp(#n, "partner"))) { if (say) say(RETRO_LOG_ERROR, "the profile has no " #n "\n"); return false; }
    NUMBERS(X)
#undef X
    return deaths > 0;
}

bool retro_load_game(const struct retro_game_info *info)
{
    if (!info || !info->path || !complete()) return false;
    FILE *f = fopen(info->path, "rb");
    if (!f) return false;
    static uint8_t *file; // stays: mGBA reads the game from it
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    rewind(f);
    file = n > 0 && n <= 0x2000000 ? malloc(n) : NULL;
    bool read = file && fread(file, 1, n, f) == (size_t)n;
    fclose(f);
    if (!read) return false;
    core = GBACoreCreate();
    if (!core || !core->init(core)) return false;
    mCoreInitConfig(core, NULL);
    struct mCoreOptions o = {.skipBios = true, .volume = 256, .audioBuffers = 1024, .sampleRate = 32768};
    mCoreConfigLoadDefaults(&core->config, &o);
    mCoreLoadConfig(core);
    core->setVideoBuffer(core, screen, SCREEN_W);
    if (!core->loadROM(core, VFileMemChunk(file, n)) || !core->loadSave(core, VFileMemChunk(NULL, 0))) return false;
    core->reset(core);
    gba = core->board;
    cpu = core->cpu;
    cpu->irqh.bkpt16 = stopped;
    stop_at(mainLoop, MAIN_LOOP);
    for (int i = 0; i < deaths; i++) stop_at(death[i], DEATH);
    stop_at(killed, KILL);
    if (cleared) stop_at(cleared, CLEAR);
    stop_at(ringTask, RINGS);
    for (int i = 0; i < lefts; i++) stop_at(tooFarLeft[i], FAR_LEFT);
    for (int i = 0; i < rights; i++) stop_at(tooFarRight[i], FAR_RIGHT);
    for (int i = 0; i < blinks; i++) stop_at(blink[i], BLINK);
    seen = (struct picture_numbers){0, 0, hudFrom, hudTo, hudFrame, ringTile, 0, ones, one};
    hook_drawer();
    s = (struct state){.mode = MODE_BOOT};
    to_app();
    return true;
}
bool retro_load_game_special(unsigned t, const struct retro_game_info *i, size_t n) { (void)t; (void)i; (void)n; return false; }
void retro_unload_game(void) {}
void retro_reset(void) { core->reset(core); hook_drawer(); s = (struct state){.mode = MODE_BOOT}; picture_forget(); to_app(); }
unsigned retro_get_region(void) { return RETRO_REGION_NTSC; }

// The game sets how fast the console makes sound (SOUNDBIAS), and all three double it as they start, long after the app has asked.
// So the app always gets the same rate, and what comes faster goes there as the middle of 2, 4 or 8 samples.
#define SOUND_RATE 0x8000
static void pass_sound(struct mAudioBuffer *b)
{
    static int16_t in[2048 * 2], out[2048 * 2];
    static int sum[2], have, each = 1;
    int now = core->audioSampleRate(core) / SOUND_RATE;
    if (now < 1) now = 1;
    if (now != each) { each = now; sum[0] = sum[1] = have = 0; }
    for (size_t n; (n = mAudioBufferRead(b, in, 2048)); ) {
        size_t k = 0;
        for (size_t i = 0; i < n; i++) {
            sum[0] += in[i * 2]; sum[1] += in[i * 2 + 1];
            if (++have < each) continue;
            out[k * 2] = sum[0] / each; out[k * 2 + 1] = sum[1] / each;
            k++;
            sum[0] = sum[1] = have = 0;
        }
        if (k) give_sound(out, k);
    }
}

void retro_get_system_av_info(struct retro_system_av_info *i)
{
    *i = (struct retro_system_av_info){{SCREEN_W, SCREEN_H, ADV_W, SCREEN_H, 3.0f / 2}, {(double)GBA_ARM7TDMI_FREQUENCY / VIDEO_TOTAL_LENGTH, SOUND_RATE}};
}

void retro_run(void)
{
    // The lower button jumps, as in the other games, so A and B do not go to the buttons of that name. The upper and the left one do the same as these.
    static const uint8_t KEYS[10] = {RETRO_DEVICE_ID_JOYPAD_B, RETRO_DEVICE_ID_JOYPAD_A, RETRO_DEVICE_ID_JOYPAD_SELECT, RETRO_DEVICE_ID_JOYPAD_START, RETRO_DEVICE_ID_JOYPAD_RIGHT,
        RETRO_DEVICE_ID_JOYPAD_LEFT, RETRO_DEVICE_ID_JOYPAD_UP, RETRO_DEVICE_ID_JOYPAD_DOWN, RETRO_DEVICE_ID_JOYPAD_R, RETRO_DEVICE_ID_JOYPAD_L};
    uint32_t keys = 0;
    poll_input();
    for (int i = 0; i < 10; i++) if (ask_input(0, RETRO_DEVICE_JOYPAD, 0, KEYS[i])) keys |= 1 << i;
    if (ask_input(0, RETRO_DEVICE_JOYPAD, 0, RETRO_DEVICE_ID_JOYPAD_X)) keys |= 1;
    if (ask_input(0, RETRO_DEVICE_JOYPAD, 0, RETRO_DEVICE_ID_JOYPAD_Y)) keys |= 2;
    s.start = keys & 1 << 3 ? 20 : s.start ? s.start - 1 : 0;
    from_app();
    core->setKeys(core, keys);
    core->runFrame(core);
    to_app();
    if (hidden()) memset(real, 0, sizeof real);
    give_picture(real, SCREEN_W, SCREEN_H, SCREEN_W * 4);
    pass_sound(core->getAudioBuffer(core));
}

size_t retro_serialize_size(void) { return core->stateSize(core) + sizeof s; }
bool retro_serialize(void *to, size_t n)
{
    if (n < retro_serialize_size()) return false;
    memcpy(to, &s, sizeof s);
    return core->saveState(core, (uint8_t *)to + sizeof s);
}
bool retro_unserialize(const void *from, size_t n)
{
    if (n < retro_serialize_size() || !core->loadState(core, (const uint8_t *)from + sizeof s)) return false;
    memcpy(&s, from, sizeof s);
    picture_forget();
    palette_new = true;
    to_app();
    return true;
}
void *retro_get_memory_data(unsigned id) { return id == RETRO_MEMORY_SYSTEM_RAM ? ram : NULL; }
size_t retro_get_memory_size(unsigned id) { return id == RETRO_MEMORY_SYSTEM_RAM ? RAM : 0; }
void retro_cheat_reset(void) {}
void retro_cheat_set(unsigned i, bool on, const char *code) { (void)i; (void)on; (void)code; }
