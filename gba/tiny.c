// The Tiny Chao Garden by itself, for app.emeraldgarden.Tiny: a console of its own, so it runs beside a level.
// One at a time in a process. All of it on one thread.
#include "tiny_view.h"

#include <android/bitmap.h>
#include <jni.h>

#include <mgba/core/config.h>
#include <mgba/core/core.h>
#include <mgba/core/log.h>
#include <mgba/gba/core.h>
#include <mgba/internal/gba/gba.h>
#include <mgba-util/audio-buffer.h>
#include <mgba-util/vfs.h>

#include <fcntl.h>
#include <string.h>

static struct mCore *core;
static struct tiny_numbers numbers;
static struct tiny_finger finger;
static struct tiny_purse purse;
static int hold = -1;
static uint32_t picture[TINY_WIDTH * TINY_HEIGHT];

static void quiet(struct mLogger *l, int category, enum mLogLevel level, const char *format, va_list args)
{
    (void)l; (void)category; (void)level; (void)format; (void)args;
}
static struct mLogger logger = {.log = quiet};

#define FN(name) Java_app_emeraldgarden_Tiny_##name

static void end(void)
{
    if (core) { mCoreConfigDeinit(&core->config); core->deinit(core); core = NULL; }
    tiny_release(hold);
    hold = -1;
}

enum { OPEN, NO_GAME, NO_SAVE, NO_GARDEN };
static jint begin(const char *rom, const char *save)
{
    mLogSetDefaultLogger(&logger);
    // The Chao Garden may still be closing it.
    if ((hold = tiny_hold(save, 5000)) < 0) return NO_SAVE;
    core = GBACoreCreate();
    if (!core || !core->init(core)) { core = NULL; return NO_GAME; }
    mCoreInitConfig(core, NULL);
    struct mCoreOptions o = {.skipBios = true, .volume = 256, .audioBuffers = 1024, .sampleRate = 32768};
    mCoreConfigLoadDefaults(&core->config, &o);
    mCoreConfigSetDefaultValue(&core->config, "idleOptimization", "detect");
    mCoreLoadConfig(core);
    core->setVideoBuffer(core, (mColor *)picture, TINY_WIDTH);
    core->setAudioBufferSize(core, 2048);
    struct VFile *f = VFileOpen(rom, O_RDONLY);
    if (!f || !core->loadROM(core, f)) return NO_GAME;
    f = VFileOpen(save, O_CREAT | O_RDWR);
    if (!f || !core->loadSave(core, f)) return NO_SAVE;
    core->reset(core);
    return tiny_enter(core, &numbers) ? OPEN : NO_GARDEN;
}

JNIEXPORT jint JNICALL FN(open)(JNIEnv *env, jclass c, jstring rom, jstring save, jintArray n)
{
    (void)c;
    _Static_assert(sizeof numbers == TINY_NUMBERS * sizeof(jint), "TinyGame.kt");
    if (core || (*env)->GetArrayLength(env, n) != TINY_NUMBERS) return NO_GARDEN;
    (*env)->GetIntArrayRegion(env, n, 0, TINY_NUMBERS, (jint *)&numbers);
    finger = (struct tiny_finger){0};
    purse = (struct tiny_purse){0};
    const char *r = (*env)->GetStringUTFChars(env, rom, NULL), *s = (*env)->GetStringUTFChars(env, save, NULL);
    jint how = r && s ? begin(r, s) : NO_GAME;
    if (r) (*env)->ReleaseStringUTFChars(env, rom, r);
    if (s) (*env)->ReleaseStringUTFChars(env, save, s);
    if (how != OPEN) end();
    return how;
}

// One picture on. keys are the console's bits, touch is x * 256 + y on the picture or -1. Fills the picture, and the
// sound in pairs of samples if there is an array for it, and gives how many pairs, or -1 once the player left the garden.
JNIEXPORT jint JNICALL FN(frame)(JNIEnv *env, jclass c, jint keys, jint touch, jobject bitmap, jshortArray sound)
{
    (void)c;
    if (!core) return -1;
    core->setKeys(core, keys | tiny_touch(core, &numbers, &finger, touch));
    core->runFrame(core);
    tiny_rings(core, &numbers, &purse);
    AndroidBitmapInfo info;
    void *pixels;
    if (bitmap && AndroidBitmap_getInfo(env, bitmap, &info) >= 0 && info.width == TINY_WIDTH && info.height == TINY_HEIGHT &&
        AndroidBitmap_lockPixels(env, bitmap, &pixels) >= 0) {
        for (int y = 0; y < TINY_HEIGHT; y++) {
            uint32_t *to = (uint32_t *)((char *)pixels + y * info.stride);
            for (int x = 0; x < TINY_WIDTH; x++) to[x] = picture[y * TINY_WIDTH + x] | 0xFF000000;
        }
        AndroidBitmap_unlockPixels(env, bitmap);
    }
    struct mAudioBuffer *b = core->getAudioBuffer(core);
    int16_t some[2048];
    int all = 0, room = sound ? (*env)->GetArrayLength(env, sound) / 2 : 0;
    for (size_t n; (n = mAudioBufferRead(b, some, 1024)); ) {
        if ((int)n > room - all) n = room - all;
        if (n) (*env)->SetShortArrayRegion(env, sound, all * 2, n * 2, some);
        all += n;
    }
    return tiny_left(core, &numbers) ? -1 : all;
}

JNIEXPORT jboolean JNICALL FN(inGarden)(JNIEnv *env, jclass c) { (void)env; (void)c; return core && tiny_in_garden(core, &numbers); }

// The same moment as wide and as high as the bitmap: tiny_view.h.
JNIEXPORT jint JNICALL FN(look)(JNIEnv *env, jclass c, jint part, jobject bitmap)
{
    (void)c;
    AndroidBitmapInfo info;
    void *pixels;
    if (!core || AndroidBitmap_getInfo(env, bitmap, &info) < 0 || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) return 0;
    jint how = tiny_look(core, &numbers, picture, part, pixels, info.stride / 4, info.width, info.height);
    AndroidBitmap_unlockPixels(env, bitmap);
    return how;
}

// The player's rings: tiny_rings in tiny_garden.h.
JNIEXPORT void JNICALL FN(purse)(JNIEnv *env, jclass c, jint total, jboolean join)
{
    (void)env; (void)c;
    purse = (struct tiny_purse){.on = true, .join = join, .total = total};
}

// What the player won and spent here since the last call, or the smallest number while the garden has not got its rings yet.
JNIEXPORT jint JNICALL FN(rings)(JNIEnv *env, jclass c)
{
    (void)env; (void)c;
    if (!purse.there) return INT32_MIN;
    jint change = purse.change;
    purse.change = 0;
    return change;
}

JNIEXPORT jint JNICALL FN(rate)(JNIEnv *env, jclass c) { (void)env; (void)c; return core ? (jint)core->audioSampleRate(core) : 0; }

// Whether all of it is in the save now.
JNIEXPORT jboolean JNICALL FN(save)(JNIEnv *env, jclass c) { (void)env; (void)c; return core && (tiny_left(core, &numbers) || tiny_save(core, &numbers)); }

JNIEXPORT void JNICALL FN(close)(JNIEnv *env, jclass c) { (void)env; (void)c; end(); }
