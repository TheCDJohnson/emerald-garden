// Smallest libretro frontend that can run a Genesis core on Android and time it.
// One core per process: neither core promises to start twice, so the game has its own process.
#include <aaudio/AAudio.h>
#include <android/log.h>
#include <android/native_window_jni.h>
#include <dlfcn.h>
#include <jni.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "libretro.h"
#include "../../../../genesis/wide.h"

#define TAG "eg-frontend"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)
#define RAM_SIZE 0x10000
#define MAX_W 1024
#define MAX_H 512
#define AUDIO_FRAMES 8192

static struct {
    void (*run)(void);
    void *(*memory)(unsigned);
    size_t (*memory_size)(unsigned);
    size_t (*state_size)(void);
    bool (*save)(void *, size_t);
    bool (*load)(const void *, size_t);
    const uint32_t *(*wide_frame)(void); // NULL when the picture is 4:3
} core;

static char dir[1024];
static uint32_t frame[MAX_W * MAX_H];
static unsigned frame_w, frame_h, win_w, win_h;
static bool frame_new, silent;
static int16_t audio[AUDIO_FRAMES * 2];
static size_t audio_n;
static int pad;
static uint8_t *ram_out;
static int64_t *times;
static double fps, rate;
static AAudioStream *stream;
static void *state;
static size_t state_n;
static ANativeWindow *window;
static pthread_mutex_t window_lock = PTHREAD_MUTEX_INITIALIZER;

static int64_t now(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return t.tv_sec * 1000000000LL + t.tv_nsec;
}

// ---- libretro callbacks ----

// What the core complains about also goes to a file, which outlives the process (Report.kt).
static void core_log(enum retro_log_level level, const char *fmt, ...) {
    if (level < RETRO_LOG_WARN) return;
    va_list a;
    static int said;
    char path[1100];
    snprintf(path, sizeof path, "%s/said.txt", dir);
    FILE *f = said++ < 30 ? fopen(path, "a") : NULL;
    if (f) {
        va_start(a, fmt);
        vfprintf(f, fmt, a);
        va_end(a);
        fclose(f);
    }
    va_start(a, fmt);
    __android_log_vprint(ANDROID_LOG_WARN, "eg-core", fmt, a);
    va_end(a);
}

static bool environment(unsigned cmd, void *data) {
    switch (cmd) {
    case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
        return *(enum retro_pixel_format *)data == RETRO_PIXEL_FORMAT_XRGB8888;
    case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
    case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
        *(const char **)data = dir;
        return true;
    case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
        ((struct retro_log_callback *)data)->log = core_log;
        return true;
    case RETRO_ENVIRONMENT_GET_CAN_DUPE:
        *(bool *)data = true;
        return true;
    case RETRO_ENVIRONMENT_SET_GEOMETRY:
        return true;
    }
    return false;
}

// The cores draw BGRX in memory order and the window wants RGBX.
static void copy_line(uint32_t *out, const uint32_t *in, unsigned w) {
    for (unsigned x = 0; x < w; x++) {
        uint32_t p = in[x];
        out[x] = 0xFF000000u | (p & 0xFF00) | ((p >> 16) & 0xFF) | ((p & 0xFF) << 16);
    }
}

static void video(const void *data, unsigned w, unsigned h, size_t pitch) {
    if (!data || silent) return;
    if (w > MAX_W || h > MAX_H) return;
    const uint32_t *wide = core.wide_frame ? core.wide_frame() : NULL;
    unsigned full = w, left = 0;
    if (wide) { data = wide; full = w = WIDE_W; h = WIDE_H; pitch = WIDE_W * 4; }
    else if (core.wide_frame && w < WIDE_W) { full = WIDE_W; left = (WIDE_W - w) / 2; } // not a level: black at the sides
    for (unsigned y = 0; y < h; y++) {
        uint32_t *out = frame + y * full;
        for (unsigned x = 0; full != w && x < full; x++) out[x] = 0xFF000000u;
        copy_line(out + left, (const uint32_t *)((const uint8_t *)data + y * pitch), w);
    }
    frame_w = full;
    frame_h = h;
    frame_new = true;
}

static size_t audio_batch(const int16_t *data, size_t n) {
    if (silent) return n;
    size_t take = n < AUDIO_FRAMES - audio_n ? n : AUDIO_FRAMES - audio_n;
    memcpy(audio + audio_n * 2, data, take * 4);
    audio_n += take;
    return n;
}

static void audio_one(int16_t l, int16_t r) {
    int16_t s[2] = {l, r};
    audio_batch(s, 1);
}

static void input_poll(void) {}

static int16_t input_state(unsigned port, unsigned device, unsigned index, unsigned id) {
    if (port || device != RETRO_DEVICE_JOYPAD) return 0;
    if (id == RETRO_DEVICE_ID_JOYPAD_MASK) return (int16_t)pad;
    return id < 16 ? (pad >> id) & 1 : 0;
}

// ---- output ----

static void audio_open(void) {
    AAudioStreamBuilder *b;
    if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return;
    AAudioStreamBuilder_setFormat(b, AAUDIO_FORMAT_PCM_I16);
    AAudioStreamBuilder_setChannelCount(b, 2);
    AAudioStreamBuilder_setSampleRate(b, (int32_t)(rate + 0.5));
    AAudioStreamBuilder_setBufferCapacityInFrames(b, (int32_t)(rate / fps * 8));
    if (AAudioStreamBuilder_openStream(b, &stream) != AAUDIO_OK) stream = NULL;
    AAudioStreamBuilder_delete(b);
    if (!stream) return;
    AAudioStream_setBufferSizeInFrames(stream, (int32_t)(rate / fps * 4));
    if (AAudioStream_requestStart(stream) != AAUDIO_OK) {
        AAudioStream_close(stream);
        stream = NULL;
    }
}

static void audio_close(void) {
    if (!stream) return;
    AAudioStream_requestStop(stream);
    AAudioStream_close(stream);
    stream = NULL;
}

// Returns false when nothing holds the loop to real time, so the caller must wait itself.
static bool audio_flush(void) {
    static int stalls;
    bool paced = false;
    if (stream && audio_n) {
        aaudio_result_t r = AAudioStream_write(stream, audio, (int32_t)audio_n, 100000000LL);
        paced = r == (aaudio_result_t)audio_n;
        stalls = paced ? 0 : stalls + 1;
        if (r < 0) { // the output changed, for example headphones were unplugged
            audio_close();
            audio_open();
        }
        if (stalls >= 5) { // an output that takes no sound would slow the game down: go on without it
            LOGE("audio output stalled, playing without sound");
            audio_close();
        }
    }
    audio_n = 0;
    return paced;
}

static void present(void) {
    if (!frame_new) return;
    frame_new = false;
    pthread_mutex_lock(&window_lock);
    if (window) {
        if (win_w != frame_w || win_h != frame_h) {
            ANativeWindow_setBuffersGeometry(window, (int)frame_w, (int)frame_h, WINDOW_FORMAT_RGBX_8888);
            win_w = frame_w;
            win_h = frame_h;
        }
        ANativeWindow_Buffer b;
        if (ANativeWindow_lock(window, &b, NULL) == 0) {
            unsigned h = (unsigned)b.height < frame_h ? (unsigned)b.height : frame_h;
            unsigned w = (unsigned)b.width < frame_w ? (unsigned)b.width : frame_w;
            for (unsigned y = 0; y < h; y++)
                memcpy((uint32_t *)b.bits + y * (size_t)b.stride, frame + y * frame_w, w * 4);
            ANativeWindow_unlockAndPost(window);
        }
    }
    pthread_mutex_unlock(&window_lock);
}

// ---- JNI (app.emeraldgarden.Core) ----

#define JNI(ret, name) JNIEXPORT ret JNICALL Java_app_emeraldgarden_Core_##name

// Returns null when the game is running, or the reason it is not. jwide has the numbers of wide_config, in its order,
// or is null for 4:3.
JNI(jstring, open)(JNIEnv *e, jobject o, jstring jcore, jstring jrom, jstring jdir, jobject ram, jobject timing, jintArray jwide) {
    ram_out = (*e)->GetDirectBufferAddress(e, ram);
    times = (*e)->GetDirectBufferAddress(e, timing);
    const char *s = (*e)->GetStringUTFChars(e, jdir, 0);
    strncpy(dir, s, sizeof dir - 1);
    (*e)->ReleaseStringUTFChars(e, jdir, s);
    s = (*e)->GetStringUTFChars(e, jcore, 0);
    void *h = dlopen(s, RTLD_NOW | RTLD_LOCAL);
    (*e)->ReleaseStringUTFChars(e, jcore, s);
    if (!h) return (*e)->NewStringUTF(e, dlerror());

#define SYM(type, var, name) \
    __typeof__(type) var = (__typeof__(type))dlsym(h, name); \
    if (!var) return (*e)->NewStringUTF(e, "The core has no " name)
    SYM(void (*)(retro_environment_t), set_env, "retro_set_environment");
    SYM(void (*)(retro_video_refresh_t), set_video, "retro_set_video_refresh");
    SYM(void (*)(retro_audio_sample_t), set_audio, "retro_set_audio_sample");
    SYM(void (*)(retro_audio_sample_batch_t), set_batch, "retro_set_audio_sample_batch");
    SYM(void (*)(retro_input_poll_t), set_poll, "retro_set_input_poll");
    SYM(void (*)(retro_input_state_t), set_state, "retro_set_input_state");
    SYM(void (*)(void), init, "retro_init");
    SYM(bool (*)(const struct retro_game_info *), load_game, "retro_load_game");
    SYM(void (*)(struct retro_system_info *), sys_info, "retro_get_system_info");
    SYM(void (*)(struct retro_system_av_info *), av_info, "retro_get_system_av_info");
    *(void **)&core.run = dlsym(h, "retro_run");
    *(void **)&core.memory = dlsym(h, "retro_get_memory_data");
    *(void **)&core.memory_size = dlsym(h, "retro_get_memory_size");
    *(void **)&core.state_size = dlsym(h, "retro_serialize_size");
    *(void **)&core.save = dlsym(h, "retro_serialize");
    *(void **)&core.load = dlsym(h, "retro_unserialize");
    if (!core.run || !core.memory || !core.memory_size || !core.state_size || !core.save || !core.load)
        return (*e)->NewStringUTF(e, "The core is missing a function");

    set_env(environment);
    set_video(video);
    set_audio(audio_one);
    set_batch(audio_batch);
    set_poll(input_poll);
    set_state(input_state);
    init();
    struct retro_system_info si = {0};
    sys_info(&si);
    if (!si.need_fullpath) return (*e)->NewStringUTF(e, "The core wants the game in memory");
    s = (*e)->GetStringUTFChars(e, jrom, 0);
    struct retro_game_info game = {.path = s};
    bool ok = load_game(&game);
    (*e)->ReleaseStringUTFChars(e, jrom, s);
    if (!ok) return (*e)->NewStringUTF(e, "The core refused this game file");
    if (jwide) {
        SYM(void (*)(const struct wide_config *), wide_setup, "wide_setup");
        *(void **)&core.wide_frame = dlsym(h, "wide_frame");
        jint n[11];
        (*e)->GetIntArrayRegion(e, jwide, 0, 11, n);
        if ((*e)->ExceptionCheck(e)) return NULL;
        struct wide_config k = {core.memory(RETRO_MEMORY_SYSTEM_RAM), n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8], n[9], n[10]};
        if (!core.wide_frame || !k.ram) return (*e)->NewStringUTF(e, "The core cannot draw 16:9");
        wide_setup(&k);
    }
    struct retro_system_av_info av = {0};
    av_info(&av);
    fps = av.timing.fps;
    rate = av.timing.sample_rate;
    if (fps < 40 || fps > 70 || rate < 8000) return (*e)->NewStringUTF(e, "The core gave no usable timing");
    return NULL;
}

JNI(jdouble, fps)(JNIEnv *e, jobject o) { return fps; }

// times: 0 emulation, 1 memory copy, 2 drawing, 3 waiting on audio (ns). Returns 1 if audio paced the frame.
JNI(jint, frame)(JNIEnv *e, jobject o, jint buttons, jboolean quiet) {
    silent = quiet;
    pad = buttons;
    int64_t a = now();
    core.run();
    int64_t b = now();
    const uint8_t *m = core.memory(RETRO_MEMORY_SYSTEM_RAM);
    if (m && core.memory_size(RETRO_MEMORY_SYSTEM_RAM) == RAM_SIZE) {
        // Both cores keep each 16-bit word in the host's order. Put it back in the console's.
        for (int i = 0; i < RAM_SIZE; i += 8) {
            uint64_t v;
            memcpy(&v, m + i, 8);
            v = ((v & 0x00FF00FF00FF00FFULL) << 8) | ((v >> 8) & 0x00FF00FF00FF00FFULL);
            memcpy(ram_out + i, &v, 8);
        }
    }
    int64_t c = now();
    if (!quiet) present();
    int64_t d = now();
    bool paced = !quiet && audio_flush();
    times[0] = b - a;
    times[1] = c - b;
    times[2] = d - c;
    times[3] = now() - d;
    return paced;
}

// Writes 1 or 2 bytes of work RAM, big-endian like the console. Each 16-bit word is kept in the host's order.
JNI(void, poke)(JNIEnv *e, jobject o, jint address, jint value, jint size) {
    uint8_t *m = core.memory(RETRO_MEMORY_SYSTEM_RAM);
    if (!m) return;
    for (int i = 0; i < size; i++) m[((address + i) & (RAM_SIZE - 1)) ^ 1] = (uint8_t)(value >> 8 * (size - 1 - i));
}

JNI(void, surface)(JNIEnv *e, jobject o, jobject surface) {
    pthread_mutex_lock(&window_lock);
    if (window) ANativeWindow_release(window);
    window = surface ? ANativeWindow_fromSurface(e, surface) : NULL;
    win_w = win_h = 0;
    pthread_mutex_unlock(&window_lock);
}

JNI(void, audio)(JNIEnv *e, jobject o, jboolean on) {
    if (on && !stream) audio_open();
    if (!on) audio_close();
}

JNI(jint, underruns)(JNIEnv *e, jobject o) { return stream ? AAudioStream_getXRunCount(stream) : -1; }

JNI(jint, save)(JNIEnv *e, jobject o) {
    size_t n = core.state_size();
    if (n > state_n) {
        void *p = realloc(state, n);
        if (!p) return 0;
        state = p;
    }
    state_n = n;
    return core.save(state, n) ? (jint)n : 0;
}

JNI(jboolean, load)(JNIEnv *e, jobject o) { return state && core.load(state, state_n); }
