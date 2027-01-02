// A stand-in for the BIOS of the Sega CD, so that the player needs only the disc. Built into BlastEm (genesis/blastem.patch).
//
// Written from public descriptions of what the BIOS offers to games. It holds no code or data of the console's maker:
//  - Two tiny programs, assembled below, start both processors and pass on interrupts.
//  - The calls a game makes to the BIOS end up in drive_call, which answers them from the disc image. Reading is instant.
//  - Music tracks are played here too, with the volume and fades that games ask for.
// It skips the start-up screen and knows only the calls that Sonic CD makes while it runs a level.
#include <stdlib.h>
#include <string.h>
#include "genesis.h"
#include "segacd.h"
#include "cdimage.h"
#include "drive.h"

#define SECTOR 2048
#define ROM_SIZE 0x20000
#define PROGRAM 0x6000      // where the disc's program for the second processor goes
#define JUMPS 0x5F0A        // its table of jumps into the BIOS, 6 bytes each

#define CODE 0x1000         // where the app's own code goes, up to
#define CODE_END 0x2000
#define FILE_SECTORS 160    // the longest file the app changes has 128

static uint8_t *patches;    // see drive.h
static size_t patches_size;
// The file the game reads, changed already.
static struct { uint32_t first, count; uint8_t data[FILE_SECTORS * SECTOR]; } file;

static struct {
    segacd_context *cd;
    uint32_t next, left;    // sectors still to read
    uint32_t held;          // the sector the game is at
    int track, repeat, playing;
    uint32_t place;         // of the music, in bytes
    int volume, target, step, wait;  // 0 to 1024
} drive, saved;

__attribute__((visibility("default"))) void drive_setup(const uint8_t *list, size_t size)
{
    free(patches);
    patches = malloc(size ? size : 1);
    memcpy(patches, list, size);
    patches_size = size;
}

__attribute__((visibility("default"))) const uint16_t *drive_level(void) { return drive.cd ? drive.cd->word_ram : NULL; }

// Puts 16-bit numbers in memory, one after the other.
static void words(uint16_t *memory, uint32_t at, const uint16_t *from, size_t count) { memcpy(memory + at / 2, from, count * 2); }
#define WORDS(memory, at, ...) words(memory, at, (const uint16_t[]){__VA_ARGS__}, sizeof((const uint16_t[]){__VA_ARGS__}) / 2)
static void longword(uint16_t *memory, uint32_t at, uint32_t value) { memory[at / 2] = value >> 16; memory[at / 2 + 1] = value; }
static void jump(uint16_t *memory, uint32_t at, uint32_t to) { memory[at / 2] = 0x4EF9; longword(memory, at + 2, to); }

static void read_sector(system_media *disc, uint32_t sector, uint8_t *out)
{
    // The time in the sector's header starts at 00:02:00, which is where the data track starts too.
    disc->seek(disc, sector + 150);
    // BlastEm gives data scrambled, as it is on a real disc. Doing it twice undoes it.
    uint16_t scramble = 1;
    for (int i = 12; i < 16; i++) cdrom_scramble(&scramble, disc->read(disc, i));
    for (int i = 0; i < SECTOR; i++) out[i] = cdrom_scramble(&scramble, disc->read(disc, 16 + i));
}

static int two(const uint8_t *b) { return b[0] << 8 | b[1]; }

static void change_file(uint8_t *data, size_t size)
{
    for (const uint8_t *p = patches, *end = p + patches_size; p && p + 6 <= end;) {
        int n = two(p), offset = two(p + 2), m = two(p + 4);
        const uint8_t *find = p + 6, *mask = find + n, *put = mask + n;
        p = put + m;
        if (!n || p > end || offset + m > n) continue;
        // The code of these games is always at even places.
        for (size_t at = 0; at + n <= size; at += 2) {
            int i = 0;
            while (i < n && (data[at + i] & mask[i]) == find[i]) i++;
            if (i == n) memcpy(data + at + offset, put, m);
        }
    }
}

// The game asked for a file. It is ready as a whole before the first part goes to the game.
static void read_file(system_media *disc, uint32_t first, uint32_t count)
{
    file.first = first;
    file.count = count <= FILE_SECTORS ? count : 0;
    for (uint32_t i = 0; i < file.count; i++) read_sector(disc, first + i, file.data + i * SECTOR);
    change_file(file.data, file.count * SECTOR);
}

// The main processor's side: 128 KB where the BIOS would be.
uint16_t *drive_rom(uint32_t *size)
{
    uint16_t *rom = calloc(ROM_SIZE, 1);
    // Every interrupt and error goes to the table in RAM that games change.
    static const uint16_t to[64] = {
        [2] = 0xFD7E, 0xFD7E, 0xFD7E, 0xFD84, 0xFD78, 0xFD8A, 0xFD9C, 0xFDA2, 0xFD90, 0xFD96,
        [24] = 0xFD00, 0xFD00, 0xFD12, 0xFD00, 0xFD0C, 0xFD00, 0xFD06, 0xFD00,
    };
    for (int i = 2; i < 64; i++) longword(rom, i * 4, 0xFFFF0000 | (i >= 32 && i < 48 ? 0xFD18 + (i - 32) * 6 : to[i] ? to[i] : 0xFD00));
    longword(rom, 0, 0xFFFFFD00);
    longword(rom, 4, 0x200);
    WORDS(rom, 0x200,
        0x46FC, 0x2700,                                 // move #$2700,sr
        0x1039, 0x00A1, 0x0001, 0x0200, 0x000F, 0x670A, // on a console that asks for it, say the name
        0x23FC, 0x5345, 0x4741, 0x00A1, 0x4000,
        0x41F8, 0x0280,                                 // lea screen,a0
        0x303C, 0x8000, 0x7212,                         // move.w #$8000,d0 / moveq #18,d1
        0x1018, 0x33C0, 0x00C0, 0x0004,                 // move.b (a0)+,d0 / move.w d0,$C00004
        0x0640, 0x0100, 0x51C9, 0xFFF2,                 // add.w #$100,d0 / dbf
        0x41F8, 0x02A0, 0x43F8, 0xFD00, 0x701E,         // lea jump,a0 / lea $FFFFFD00,a1 / moveq #30,d0
        0x32D8, 0x32D8, 0x32D8, 0x5D48, 0x51C8, 0xFFF6, // copy it to every place in the table
        0x33FC, 0xFD0C, 0x00A1, 0x2006,                 // move.w #$FD0C,$A12006
        0x33FC, 0x0100, 0x00A1, 0x1100,                 // stop the sound processor and set it up
        0x33FC, 0x0100, 0x00A1, 0x1200,
        0x13FC, 0x0001, 0x00A1, 0x2001,                 // start the second processor
        0x46FC, 0x2000,                                 // move #$2000,sr
        0x4EF9, 0x00FF, 0x0000);                        // jmp $FF0000, moved past the start-up screen below
    // The table of screen settings, then the jump that does nothing.
    static const uint8_t screen[20] = {0x04, 0x64, 0x30, 0x2C, 0x07, 0x54, 0, 0, 0, 0, 0xFF, 0, 0x81, 0x2B, 0, 2, 1, 0, 0};
    for (int i = 0; i < 20; i += 2) rom[(0x280 + i) / 2] = screen[i] << 8 | screen[i + 1];
    jump(rom, 0x2A0, 0x2C0);
    rom[0x2C0 / 2] = 0x4E73;  // rte
    for (const uint8_t *p = patches, *end = p + patches_size; p && p + 6 <= end;) {
        int n = two(p), at = two(p + 2), m = two(p + 4);
        const uint8_t *put = p + 6 + n * 2;
        p = put + m;
        if (n || p > end || at < CODE || at + m > CODE_END) continue;
        for (int i = 0; i + 1 < m; i += 2) rom[(at + i) / 2] = two(put + i);
    }
    *size = ROM_SIZE;
    // These words are in the host's order, and BlastEm swaps what it loads.
    for (int i = 0; i < ROM_SIZE / 2; i++) rom[i] = rom[i] << 8 | rom[i] >> 8;
    return rom;
}

static uint32_t header(const uint8_t *b) { return b[0] << 24 | b[1] << 16 | b[2] << 8 | b[3]; }

// Loads the disc's first programs, as the BIOS does.
void drive_start(segacd_context *cd, system_media *disc)
{
    memset(&drive, 0, sizeof(drive));
    memset(&saved, 0, sizeof(saved));
    file.count = 0;
    drive.volume = drive.target = 1024;
    if (!disc || disc->type != MEDIA_CDROM || !disc->num_tracks) return;
    drive.cd = cd;
    uint8_t first[SECTOR], data[SECTOR];
    read_sector(disc, 0, first);
    uint16_t *ram = cd->genesis->work_ram, *sub = cd->prog_ram;
    for (int i = 0x200; i < SECTOR; i += 2) ram[(i - 0x200) / 2] = first[i] << 8 | first[i + 1];
    uint32_t from = header(first + 0x30), size = header(first + 0x34);
    if (from >= SECTOR) for (uint32_t n = 0; n < size && 0x600 + n < 0xFD00; n += SECTOR) {
        read_sector(disc, (from + n) / SECTOR, data);
        for (uint32_t i = 0; i < SECTOR && 0x600 + n + i < 0xFD00; i += 2) ram[(0x600 + n + i) / 2] = data[i] << 8 | data[i + 1];
    }
    from = header(first + 0x40), size = header(first + 0x44);
    for (uint32_t n = 0; n < size && PROGRAM + n + SECTOR <= 0x80000; n += SECTOR) {
        read_sector(disc, (from + n) / SECTOR, data);
        for (int i = 0; i < SECTOR; i += 2) sub[(PROGRAM + n + i) / 2] = data[i] << 8 | data[i + 1];
    }
    // The disc starts with the code for the start-up screen, a different one for each region. The game follows it.
    uint32_t skip = first[0x20B] == 0x7A ? 0x584 : first[0x20B] == 0x64 ? 0x56E : 0x156;
    for (int i = 0x200 / 2; i < 0x280 / 2; i++) {
        if (cd->rom[i] == 0x4EF9 && cd->rom[i + 1] == 0x00FF && cd->rom[i + 2] == 0) cd->rom[i + 2] = cd->rom_mut[i + 2] = skip;
    }

    // The second processor: errors and interrupts go through the table of jumps that games change.
    for (int i = 2; i < 64; i++) longword(sub, i * 4, 0x5F40);
    for (int i = 0; i < 7; i++) longword(sub, (25 + i) * 4, 0x5F76 + i * 6);
    for (int i = 0; i < 16; i++) longword(sub, (32 + i) * 4, 0x5FA0 + i * 6);
    longword(sub, 0, 0x5E00);
    longword(sub, 4, 0x400);
    sub[0x300 / 2] = 0x4E73;                             // rte
    sub[0x302 / 2] = 0x4E75;                             // rts
    for (uint32_t at = JUMPS; at < PROGRAM - 5; at += 6) jump(sub, at, 0x300);
    WORDS(sub, 0x310, 0x51F8, 0x5EA4, 0x4A38, 0x5EA4, 0x67FA, 0x4E75);  // wait for the picture: sf flag / tst.b flag / beq / rts
    jump(sub, 0x5F10, 0x310);
    WORDS(sub, 0x330, 0x31C0, 0x8070, 0x44F8, 0x8070, 0x4E75);  // a call: move.w d0,$8070 / move.w $8070,ccr / rts
    WORDS(sub, 0x340, 0x31C0, 0x8072, 0x44F8, 0x8072, 0x4E75);
    jump(sub, 0x5F22, 0x330);
    jump(sub, 0x5F16, 0x340);
    WORDS(sub, 0x350, 0x48E7, 0xFFFE, 0x4EB8, 0x5F34, 0x50F8, 0x5EA4, 0x4CDF, 0x7FFF, 0x4E73);  // each picture: movem / jsr / st flag / movem / rte
    jump(sub, 0x5F7C, 0x350);
    // The program says where its four parts start.
    uint32_t list = PROGRAM + sub[(PROGRAM + 0x1A) / 2];
    for (int i = 0; i < 4; i++) {
        uint16_t part = sub[list / 2 + i];
        jump(sub, 0x5F28 + i * 6, part ? list + part : 0x302);
    }
    WORDS(sub, 0x400, 0x46FC, 0x2700, 0x4EB8, 0x5F28, 0x11FC, 0x0004, 0x8033, 0x46FC, 0x2000, 0x4EB8, 0x5F2E, 0x60FE);
}

static int decimal(int n) { return n / 10 << 4 | n % 10; }

static void put(segacd_context *cd, uint32_t at, uint16_t value)
{
    at &= 0xFFFFF;
    if (at < 0x80000) cd->prog_ram[at / 2] = value;
    else if (at < 0xC0000) cd->word_ram[(at - 0x80000) / 2] = value;
    else if (at < 0xE0000 && cd->m68k->mem_pointers[1]) cd->m68k->mem_pointers[1][(at - 0xC0000) / 2 * 2] = value;
}

static void play(int track, int repeat)
{
    drive.playing = track >= 1 && track <= (int)drive.cd->cdd.media->num_tracks;
    drive.track = track - 1;
    drive.repeat = repeat;
    drive.place = 0;
}

// Answers a call of the game. The registers are the second processor's. Gives back the carry flag, which says "no" or "not yet".
static int call_disc(segacd_context *cd, uint32_t *d, uint32_t *a)
{
    switch (d[0] & 0xFFFF) {
    case 0x02: drive.playing = 0; break;
    case 0x03: if (drive.playing) drive.playing = -1; break;
    case 0x04: if (drive.playing) drive.playing = 1; break;
    case 0x11: case 0x12: play(cd->prog_ram[(a[0] & 0x7FFFF) / 2], 0); break;
    case 0x13: play(cd->prog_ram[(a[0] & 0x7FFFF) / 2], 1); break;
    case 0x20: {
        uint16_t *p = cd->prog_ram + (a[0] & 0x7FFFF) / 2;
        drive.next = p[0] << 16 | p[1];
        drive.left = p[2] << 16 | p[3];
        read_file(cd->cdd.media, drive.next, drive.left);
        break;
    }
    case 0x81: a[0] = 0x5E80; break;  // all zero: ready
    case 0x85: if (!(d[1] & 0x8000)) { drive.volume = drive.target = d[1] & 0x7FF; } break;
    case 0x86: drive.target = d[1] >> 16 & 0x7FF; drive.step = d[1] & 0x7FF; break;
    case 0x89: drive.left = 0; cd->gate_array[2] &= ~0x4000; break;
    case 0x8A: return !drive.left;
    case 0x8B: {
        if (!drive.left) return 1;
        uint32_t time = drive.next + 150;
        d[0] = decimal(time / 4500) << 24 | decimal(time / 75 % 60) << 16 | decimal(time % 75) << 8 | 1;
        drive.held = drive.next;
        cd->gate_array[2] |= 0x4000;
        break;
    }
    case 0x8C: {
        uint8_t data[SECTOR];
        if (drive.held - file.first < file.count) memcpy(data, file.data + (drive.held - file.first) * SECTOR, SECTOR);
        else read_sector(cd->cdd.media, drive.held, data);
        for (int i = 0; i < SECTOR; i += 2) put(cd, a[0] + i, data[i] << 8 | data[i + 1]);
        uint32_t time = drive.held + 150;
        put(cd, a[1], decimal(time / 4500) << 8 | decimal(time / 75 % 60));
        put(cd, a[1] + 2, decimal(time % 75) << 8 | 1);
        a[0] += SECTOR;
        a[1] += 4;
        break;
    }
    case 0x8D:
        cd->gate_array[2] &= ~0x4000;
        if (drive.left) { drive.left--; drive.next++; }
        break;
    }
    return 0;
}

// The console's own memory for saved games. The app starts every act itself, so nothing is kept: it is always empty.
static int call_saves(uint32_t *d)
{
    switch (d[0] & 0xFFFF) {
    case 0: d[0] = 0x7D; d[1] = 0; break;
    case 1: d[0] = 0x7D; d[1] = 0; break;
    case 2: return 1;
    case 7: return 1;
    }
    return 0;
}

// The second processor wrote to one of our two places. 1 when it was one of them.
int drive_call(segacd_context *cd, uint32_t address)
{
    if (drive.cd != cd || (address != 0x70 && address != 0x72)) return 0;
    int carry = address == 0x70 ? call_disc(cd, cd->m68k->dregs, cd->m68k->aregs) : call_saves(cd->m68k->dregs);
    cd->gate_array[address / 2] = carry;
    return 1;
}

// A saved state of the console comes with what the music does. The app keeps one state at a time.
void drive_save(void) { saved = drive; }
void drive_load(void) { if (saved.cd) drive = saved; }

// The same without the console in it, to keep on a disk.
__attribute__((visibility("default"))) void drive_keep(uint8_t *to)
{
    const int32_t n[drive_state_size / 4] = {saved.cd != NULL, saved.next, saved.left, saved.held, saved.track, saved.repeat, saved.playing, saved.place,
        saved.volume, saved.target, saved.step, saved.wait, file.first, file.count};
    memcpy(to, n, sizeof(n));
}

__attribute__((visibility("default"))) void drive_back(const uint8_t *from)
{
    int32_t n[drive_state_size / 4];
    memcpy(n, from, sizeof(n));
    if (!drive.cd || !n[0]) return;
    system_media *disc = drive.cd->cdd.media;
    saved.cd = drive.cd;
    saved.next = n[1]; saved.left = n[2]; saved.held = n[3];
    saved.track = n[4]; saved.repeat = n[5]; saved.playing = n[4] >= 0 && n[4] < (int)disc->num_tracks ? n[6] : 0; saved.place = n[7];
    saved.volume = n[8]; saved.target = n[9]; saved.step = n[10]; saved.wait = n[11];
    // The game may be in the middle of this file.
    if (n[13] > 0) read_file(disc, n[12], n[13]);
}

// The next byte of music. The console asks for 4 of them 44100 times a second.
uint8_t drive_music(void)
{
    static uint8_t sample[4];
    static int at;
    if (at == 0) {
        memset(sample, 0, 4);
        if (++drive.wait >= 735) {  // 60 times a second
            drive.wait = 0;
            if (drive.volume < drive.target) { drive.volume += drive.step; if (drive.volume > drive.target) drive.volume = drive.target; }
            else if (drive.volume > drive.target) { drive.volume -= drive.step; if (drive.volume < drive.target) drive.volume = drive.target; }
        }
        if (drive.cd && drive.playing > 0) {
            system_media *disc = drive.cd->cdd.media;
            track_info *track = disc->tracks + drive.track;
            uint32_t length = (track->end_lba - track->start_lba) * 2352;
            if (drive.place >= length) { drive.place = 0; if (!drive.repeat) drive.playing = 0; }
            if (drive.playing) {
                disc->seek(disc, track->start_lba + drive.place / 2352);
                for (int i = 0; i < 4; i++) sample[i] = disc->read(disc, drive.place % 2352 + i);
                for (int i = 0; i < 4; i += 2) {
                    int v = (int16_t)(sample[i] | sample[i + 1] << 8) * drive.volume / 1024;
                    sample[i] = v;
                    sample[i + 1] = v >> 8;
                }
                drive.place += 4;
            }
        }
    }
    uint8_t out = sample[at];
    at = (at + 1) & 3;
    return out;
}
