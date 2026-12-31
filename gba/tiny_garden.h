// The Tiny Chao Garden on the Sonic Advance cartridge: straight into it, and out of it with everything saved.
// Both the app's own player (tiny.c) and the Game Boy Advance on Dolphin's controller port (garden_jni.cpp) use this.
#pragma once
#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

struct mCore;

// Addresses in the game, from "tiny" in the profile, in the order of TinyGame.kt.
struct tiny_numbers {
    uint32_t mainLoop;   // the start of a turn of the cartridge's own main loop
    uint32_t enter;      // the function that unpacks the garden and starts it
    uint32_t language;   // one byte in the cartridge's saved data
    uint32_t gardenLoop; // the start of a turn of the garden's main loop
    uint32_t save;       // the garden's function that writes everything to the save
    uint32_t screen;     // which function runs the screen, which one is next, and a counter of turns, 4 bytes each
    uint32_t first;      // the function of "screen" before the save is read
    uint32_t garden;     // the one with the garden itself, not one of its games
    uint32_t leaving;    // the one that fades out. With no next one the player chose "Save & Exit"
    uint32_t parts;      // the list of small functions that run each turn, with the numbers of each
    uint32_t hand;       // the one that moves the hand
    uint32_t menu;       // the one with "Continue" and "Save & Exit"
    uint32_t icons;      // the one of each of the two icons at the top, which open the games
    uint32_t linked;     // one byte, not 0 while the Chao Garden talks to it
    uint32_t cable;      // the function that shows "Connected!" and "Communication error!"
    uint32_t talk;       // one byte, 1 in each turn while a chao says something or the hand is busy
    uint32_t rings;      // how many rings the player has, as the page shows it and the shop and the games change it
};
#define TINY_NUMBERS 17
enum { TINY_WIDTH = 240, TINY_HEIGHT = 160 };

// After a reset, on the thread that runs the core. False when the game does not do what the numbers say.
bool tiny_enter(struct mCore *core, const struct tiny_numbers *n);
// Whether the garden is there and has read its save.
bool tiny_there(struct mCore *core, const struct tiny_numbers *n);
// Whether the player left through the garden's own menu, which has saved then.
bool tiny_left(struct mCore *core, const struct tiny_numbers *n);
bool tiny_linked(struct mCore *core, const struct tiny_numbers *n);
// Lets the garden save now, whatever it shows. It goes on from there.
bool tiny_save(struct mCore *core, const struct tiny_numbers *n);

// A finger on the picture: the hand goes there, and then takes hold. In the menu it chooses a line. In the games it presses A.
struct tiny_finger { int frame, held; bool beside; };
#define TINY_NO_TOUCH (-1)
#define TINY_TOUCH(x, y) ((x) << 8 | (y))
// Call it at least once for each picture. Gives the buttons that the finger holds.
unsigned tiny_touch(struct mCore *core, const struct tiny_numbers *n, struct tiny_finger *finger, int touch);

// The garden takes no new connection while its chao says "Take a break!", which it does after a minute and a half without a button,
// while its "Communication error!" waits for A, while its menu is open or in a small game.
// Nobody looks at a Game Boy Advance here, so this answers for the player. Call it at least once for each picture.
// Gives the buttons to press, or TINY_AGAIN when the garden has saved and has to start again.
struct tiny_wait { int frame, message, game; bool talk, talked; };
#define TINY_AGAIN 0x10000u
unsigned tiny_answer(struct mCore *core, const struct tiny_numbers *n, struct tiny_wait *wait, bool playing);

// The player's rings are the same everywhere in the app, so the garden's own count only follows the total. What its save says
// counts once, when "join" is set: these are the rings from before the app shared them.
struct tiny_purse { bool on, join, there; int32_t total, change, add; };
enum { TINY_RINGS = 99999 };
// Call it once for each picture. It puts "total" into the garden after each start and after each talk with the Chao Garden,
// which sends rings along with a chao. It moves "add" there, and collects in "change" what the player won and spent here.
void tiny_rings(struct mCore *core, const struct tiny_numbers *n, struct tiny_purse *purse);

// Puts the middle between the two icons at "x". They open their games from there.
void tiny_icons(struct mCore *core, const struct tiny_numbers *n, int x);

// Keeps the save for this process until tiny_release, so that a level and the Chao Garden never write it at the same time.
// Waits up to "ms" for another one to finish. A number for tiny_release, or -1.
int tiny_hold(const char *save, int ms);
void tiny_release(int hold);

#ifdef __cplusplus
}
#endif
