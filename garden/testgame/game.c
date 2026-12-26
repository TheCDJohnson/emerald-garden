/* A stand-in for SA2B, to test the garden front end without a disc. Original code, no SEGA code or data. It copies only
 * the memory layout in profiles/sa2b-gamecube-usa.json and the order of the menu and stage steps. The picture is a flat
 * color per state with a moving bar: gray logos, blue title, purple files, yellow menu, black loading, green garden. */
typedef unsigned char u8;
typedef unsigned short u16;
typedef unsigned int u32;
typedef int s32;
#define U8(a) (*(volatile u8 *)(a))
#define U16(a) (*(volatile u16 *)(a))
#define U32(a) (*(volatile u32 *)(a))

#define ACTIVE 0x803AD804
#define BSS 0x803AD80C
#define MODE 0x801CC1E8
#define NEXT 0x801CC1EC
#define TRANSITION 0x801CC1C3
#define ENTRY_MODE 0x801CC1BF
#define STAGE 0x803AD820
#define CHARACTER 0x803AD828
#define STEP 0x803AD81A
#define CHANNEL 0x803AD420
#define STOCK 0x801E4C58

#define MENU_DATA 0x81240000u
#define MENU_BSS 0x81300000u
#define MENU (MENU_DATA + 0x560)
#define CONTROL (MENU_BSS + 0x62054)
#define PANEL (MENU_BSS + 0x9000)
#define CHAO (0x81260000u + 0x972D0)
#define CHAO_BSS 0x81400000u
#define XFB 0x80600000u

enum { START = 0x1000, A = 0x0100, LEFT = 0x0001 };
static u32 held, pressed, frame, color, timer, pause_quit;

static void name(u32 at, const char *s) { for (int i = 0; i < 8; i++) U8(at + i) = s[i]; }

static void pad(void)
{
    u32 now;
    U32(0xCC006400) = 0x00400300;
    U32(0xCC006430) = 0x00F70280;
    U32(0xCC006438) = 0x80000000;
    now = U32(0xCC006404) >> 16 & 0x1FFF;
    pressed = now & ~held;
    held = now;
}

/* The same shape as the real menu frame: 0 stays, 1 leaves for the mode in NEXT. */
static s32 menu_frame(void)
{
    if (U32(CONTROL) == 0) {
        color = 0x40D04060;
        if (pressed & START) { U32(CONTROL) = 9; U32(CONTROL + 4) = 2; }
    } else if (U32(CONTROL) == 9) {
        color = 0x60A060A0;
        switch (U32(CONTROL + 4)) {
        case 2: if (pressed & A) U32(CONTROL + 4) = 3; break;
        case 3: if (pressed & A) { U32(CONTROL + 4) = 5; U8(PANEL + 0x829) = 1; } break;
        case 5:
            if (pressed & LEFT) U8(PANEL + 0x829) = 0;
            else if ((pressed & A) && U8(PANEL + 0x829) == 0) { U32(CHANNEL) = 0; U32(STOCK) = 0; U32(CONTROL) = 1; }
            else if (pressed & A) U32(CONTROL + 4) = 3;
        }
    } else color = 0xB030B0A0;
    return 0;
}

static s32 chao_frame(void)
{
    if (timer && --timer == 0) { U32(CHAO + 0x1C) = U32(CHAO + 0x20); U16(STEP) = 16; }
    if (timer) { color = 0x10801080; return 0; }
    color = U32(CHAO + 0x1C) == 1 ? 0x90409040 : 0xB0C0B0C0;
    if ((s32)U32(STOCK) > 0 && frame % 16 == 0) U32(STOCK) -= 1;
    if (pressed & START) U32(CHAO_BSS + 0x3DD8) = 1; /* like the lobby exit, which saves without step 29 */
    if (U16(STEP) == 19 || U16(STEP) == 21) return -1;
    if (U16(STEP) == 8) U16(STEP) = 19;
    if (U16(STEP) == 29) { U32(CHAO_BSS + 0x3DD8) = 1; pause_quit = 1; }
    if (U32(CHAO_BSS + 0x3DD8) && frame % 64 == 0) {
        if (!U32(CHAO_BSS + 0x3DDC)) U32(CHAO_BSS + 0x3DDC) = 1;
        else { U32(CHAO_BSS + 0x3DD8) = 0; U16(STEP) = pause_quit ? 21 : 8; }
    }
    return 0;
}

static void open_menu(void)
{
    U32(CONTROL) = 0; U32(CONTROL + 4) = 2;
    name(MENU, "ADVERTIZ");
    U32(MENU + 0x14) = (u32)menu_frame;
    U32(MENU_DATA + 0x9E048) = PANEL;
    U32(PANEL + 0x80C) = 1; U8(PANEL + 0x816) = 0;
    U32(BSS) = MENU_BSS; U32(ACTIVE) = MENU;
    U32(MODE) = 14;
}

static s32 active(void) { return ((s32(*)(void))U32(U32(ACTIVE) + 0x14))(); }

static void draw(void)
{
    u32 bar = frame * 4 % 320;
    static u32 drawn;
    /* The whole picture on a new color, otherwise only a strip, so a slow test computer keeps up. */
    u32 lines = color != drawn ? 480 : 16;
    drawn = color;
    for (u32 y = 0; y < lines; y += 1)
        for (u32 x = 0; x < 320; x += 1)
            U32(XFB + (y * 320 + x) * 4) = x - bar < 8 ? 0xEB80EB80 : color;
}

void game(void)
{
    pause_quit = 0;
    U32(MODE) = 22; U32(CHANNEL) = -1; U32(ACTIVE) = 0; U32(STOCK) = 0; U8(TRANSITION) = 0; U8(ENTRY_MODE) = 0; U16(STAGE) = 0;
    /* 640x480 interlaced NTSC, which the console's own start-up would leave set. */
    U16(0xCC002000) = 240 << 4 | 6;
    U32(0xCC00200C) = 3 << 16 | 24;
    U32(0xCC002010) = 2 << 16 | 25;
    U16(0xCC002048) = 40 << 8 | 80;
    U32(0xCC00201C) = XFB & 0x01FFFFFF;
    U32(0xCC002024) = (XFB + 1280) & 0x01FFFFFF;
    for (;;) {
        s32 r;
        while (U16(0xCC00202C) > 200) {}
        while (U16(0xCC00202C) <= 200) {}
        frame++;
        pad();
        switch (U32(MODE)) {
        case 22: color = 0x80808080; if (pressed & START) U32(MODE) = 8; break;
        case 8: color = 0x20F02040; if (pressed & START) open_menu(); break; /* the opening movie */
        case 14:
            r = active();
            if (r == 1) { U32(MODE) = U8(TRANSITION) ? 13 : U32(NEXT); for (int i = 0; i < 8; i++) U8(MENU + i) = 0; }
            break;
        case 4:
            if (U16(STAGE) != 0x5A || U32(CHARACTER) != 0) { color = 0x50F05050; break; } /* red: wrong stage */
            name(CHAO, "ALMAIN  ");
            U32(CHAO + 0x14) = (u32)chao_frame;
            U32(CHAO + 0x18) = -1; U32(CHAO + 0x1C) = -1; U32(CHAO + 0x20) = 7;
            U32(CHAO_BSS + 0x3DD8) = 0; U32(CHAO_BSS + 0x3DDC) = 0;
            U32(BSS) = CHAO_BSS; U32(ACTIVE) = CHAO; U16(STEP) = 7; timer = 90;
            U32(MODE) = 5;
            break;
        case 5: if (active() == -1) open_menu(); break;
        }
        draw();
    }
}

/* Any real game has plenty of these. */
int returns_one(void) { return 1; }
