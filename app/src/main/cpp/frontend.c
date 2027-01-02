// Smallest libretro frontend that can run a Genesis core and time it, on Android and, with EG_DESKTOP, in the window of
// desktop/ (what it includes from android/ is then a small stand-in from desktop/native/include).
// One core per process: neither core promises to start twice, so the game has its own process.
#include <aaudio/AAudio.h>
#include <android/log.h>
#ifndef EG_DESKTOP
#include <EGL/egl.h>
#include <android/choreographer.h>
#include <android/looper.h>
#endif
#include <android/native_window_jni.h>
#include <dlfcn.h>
#include <jni.h>
#include <math.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "libretro.h"
#include "stage.h"
#include "../../../../genesis/smooth.h"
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
    void (*drive_keep)(uint8_t *);
    void (*drive_back)(const uint8_t *);
    const uint32_t *(*wide_frame)(void); // NULL when the picture is 4:3
    const uint32_t *(*smooth_frame)(int *); // NULL at 60 fps
    const struct smooth_stats *(*smooth_counts)(void);
    void (*layers_setup)(const struct wide_config *);
    const struct layers *(*layers_frame)(int);
    int wide_w, wide_h; // of wide_frame
} core;

static char dir[1024];
// A picture on its way to the screen. The layers are for the 2.5D look, see stage.c.
struct picture {
    uint32_t flat[MAX_W * MAX_H];
    uint32_t layer[3][WIDE_W * WIDE_H];
    unsigned w, h;
    int layers; // their width, or 0 without them
};
static struct picture frame, between; // between is the picture halfway to frame, with the same size
static struct wide_config numbers;
static struct stage_look looks;       // under window_lock
static volatile bool staged;          // the player wants the 2.5D look
static bool frame_new, between_new, silent, fast, chip_failed;
static volatile int shown; // pictures that went to the screen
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
    case RETRO_ENVIRONMENT_GET_VARIABLE: {
        // A processor 1.75 times as fast as the console's. The game still makes one step for each picture, so it is not faster,
        // but it no longer falls behind when much is going on.
        struct retro_variable *v = data;
        if (!fast || strcmp(v->key, "blastem_m68k_divider")) return false;
        v->value = "4";
        return true;
    }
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

// Copies a picture into one of full pixels a line, black at the sides.
static void put(uint32_t *to, unsigned full, const void *data, unsigned w, unsigned h, size_t pitch) {
    unsigned left = (full - w) / 2;
    for (unsigned y = 0; y < h; y++) {
        uint32_t *out = to + y * full;
        for (unsigned x = 0; full != w && x < full; x++) out[x] = 0xFF000000u;
        copy_line(out + left, (const uint32_t *)((const uint8_t *)data + y * pitch), w);
    }
}

static void layers(struct picture *p, int which) {
    const struct layers *l = staged && core.layers_frame ? core.layers_frame(which) : NULL;
    p->layers = l && (unsigned)l->width == p->w ? l->width : 0;
    if (!p->layers) return;
    const uint32_t *from[3] = {l->back, l->front, l->sprites};
    for (int i = 0; i < 3; i++) memcpy(p->layer[i], from[i], (size_t)l->width * p->h * 4);
}

static void video(const void *data, unsigned w, unsigned h, size_t pitch) {
    if (!data || silent) return;
    if (w > MAX_W || h > MAX_H) return;
    const uint32_t *wide = core.wide_frame ? core.wide_frame() : NULL;
    unsigned full = w;
    if (wide) { data = wide; full = w = core.wide_w; h = core.wide_h; pitch = w * 4; }
    else if (core.wide_frame && w < (unsigned)core.wide_w) full = core.wide_w; // not a level: black at the sides
    put(frame.flat, full, data, w, h, pitch);
    int mid_w;
    const uint32_t *mid = core.smooth_frame ? core.smooth_frame(&mid_w) : NULL;
    between_new = mid && (unsigned)mid_w == w && h == (unsigned)core.wide_h;
    if (between_new) put(between.flat, full, mid, w, h, w * 4);
    frame.w = between.w = full;
    frame.h = between.h = h;
    layers(&frame, 0);
    if (between_new) layers(&between, 1);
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

// ---- the graphics chip, for the 2.5D look and for sharp pixels ----

#ifndef EG_DESKTOP
static unsigned win_w, win_h;
static enum { FRESH, BY_HAND, BY_CHIP } window_use; // a window belongs to whoever draws in it first, until there is a new one
static EGLDisplay chip = EGL_NO_DISPLAY;
static EGLContext context = EGL_NO_CONTEXT;
static EGLSurface chip_window = EGL_NO_SURFACE;
static EGLConfig chip_config;
static char chip_said[200] = "";

static bool chip_no(const char *what) {
    if (!chip_said[0]) snprintf(chip_said, sizeof chip_said, "%s (%x)", what, eglGetError());
    LOGE("2.5D: %s", chip_said);
    chip_failed = true;
    // Gives the window back, for drawing by hand.
    if (chip != EGL_NO_DISPLAY) eglMakeCurrent(chip, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    if (chip_window != EGL_NO_SURFACE) eglDestroySurface(chip, chip_window);
    chip_window = EGL_NO_SURFACE;
    win_w = win_h = 0;
    return false;
}

// Everything here happens on the one thread that shows pictures.
static bool chip_start(void) {
    if (chip_window != EGL_NO_SURFACE) { // of the window before
        eglMakeCurrent(chip, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        eglDestroySurface(chip, chip_window);
        chip_window = EGL_NO_SURFACE;
    }
    bool first = context == EGL_NO_CONTEXT;
    if (first) {
        chip = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        if (!eglInitialize(chip, NULL, NULL)) return chip_no("no display");
        const EGLint want[] = {EGL_SURFACE_TYPE, EGL_WINDOW_BIT, EGL_RENDERABLE_TYPE, 0x40 /* ES 3 */, EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_NONE};
        EGLint n = 0;
        if (!eglChooseConfig(chip, want, &chip_config, 1, &n) || n < 1) return chip_no("no config");
        context = eglCreateContext(chip, chip_config, EGL_NO_CONTEXT, (const EGLint[]){EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE});
        if (context == EGL_NO_CONTEXT) return chip_no("no context");
    }
    EGLint format = 0;
    eglGetConfigAttrib(chip, chip_config, EGL_NATIVE_VISUAL_ID, &format);
    ANativeWindow_setBuffersGeometry(window, 0, 0, format); // as large as on the screen
    chip_window = eglCreateWindowSurface(chip, chip_config, window, NULL);
    if (chip_window == EGL_NO_SURFACE) return chip_no("no window");
    if (!eglMakeCurrent(chip, chip_window, chip_window, context)) return chip_no("not current");
    const char *problem = first ? stage_open() : NULL;
    return problem ? chip_no(problem) : true;
}

#else
static char chip_said[200] = "";
#endif

// Draws it into w x h pixels of the current framebuffer.
static void chip_draw(const struct picture *p, int w, int h, int x, int y) {
    // The stage builds up as a level begins, over half a second.
    static float much;
    static int64_t last;
    const int64_t t = now();
    const float step = last ? (float)(t - last) / 5e8f : 0;
    last = t;
    const bool on = p->layers && staged;
    much = on ? fminf(1, much + step) : fmaxf(0, much - step);
    looks.much = much;
    struct stage_picture s = {.flat = p->flat, .w = (int)p->w, .h = (int)p->h};
    if (on) { s.back = p->layer[0]; s.front = p->layer[1]; s.sprites = p->layer[2]; }
    stage_draw(&s, &looks, w, h, x, y);
}

#ifndef EG_DESKTOP
static bool chip_show(const struct picture *p) {
    EGLint w = 0, h = 0;
    eglQuerySurface(chip, chip_window, EGL_WIDTH, &w);
    eglQuerySurface(chip, chip_window, EGL_HEIGHT, &h);
    chip_draw(p, w, h, 0, 0);
    return eglSwapBuffers(chip, chip_window);
}

static void show(const struct picture *p) {
    const uint32_t *picture = p->flat;
    const unsigned frame_w = p->w, frame_h = p->h;
    pthread_mutex_lock(&window_lock);
    if (window && window_use == FRESH) {
        window_use = (staged || looks.sharp) && !chip_failed && chip_start() ? BY_CHIP : BY_HAND;
    }
    if (window && window_use == BY_CHIP) {
        if (chip_show(p)) shown++;
    } else if (window) {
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
                memcpy((uint32_t *)b.bits + y * (size_t)b.stride, picture + y * frame_w, w * 4);
            ANativeWindow_unlockAndPost(window);
            shown++;
        }
    }
    pthread_mutex_unlock(&window_lock);
}
#endif

// ---- 120 fps ----
//
// The game makes a picture every 16.7 ms, in time with the sound and so not evenly. The screen takes one every 8.3 ms. So the
// pictures go into a short line, and a thread that wakes with the screen takes one out each time.

#define LINE 8       // places in the line
#define LINE_MOST 5  // more waiting than this only makes the controls slow: drop the oldest
static struct { struct picture *picture; unsigned times; } waiting[LINE]; // times: how many turns of the screen it stays
static unsigned line_first, line_n, showing_shown, showing_late, showing_dropped;
static float screen_hz;
static pthread_mutex_t line_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t line_more = PTHREAD_COND_INITIALIZER;
static int quiet_turns;

static unsigned line_length(void) {
    unsigned n = 0;
    for (unsigned i = 0; i < line_n; i++) n += waiting[(line_first + i) % LINE].times;
    return n;
}

static void copy_picture(struct picture *to, const struct picture *from) {
    memcpy(to->flat, from->flat, (size_t)from->w * from->h * 4);
    for (int i = 0; from->layers && i < 3; i++) memcpy(to->layer[i], from->layer[i], (size_t)from->layers * from->h * 4);
    to->w = from->w;
    to->h = from->h;
    to->layers = from->layers;
}

static void line_add(const struct picture *picture, unsigned times) {
    pthread_mutex_lock(&line_lock);
    while (line_n && (line_n == LINE || line_length() + times > LINE_MOST)) { line_first = (line_first + 1) % LINE; line_n--; showing_dropped++; }
    unsigned at = (line_first + line_n) % LINE;
    copy_picture(waiting[at].picture, picture);
    waiting[at].times = times;
    line_n++;
    pthread_cond_signal(&line_more);
    pthread_mutex_unlock(&line_lock);
}

// Takes what is due after so many places in the line. False when nothing new is.
static bool line_take(struct picture *out, int turns) {
    static bool holding;
    bool some = false;
    pthread_mutex_lock(&line_lock);
    if (!line_n) { if (!quiet_turns++ && holding) showing_late++; }
    else quiet_turns = 0;
    for (; turns && line_n; turns--) {
        unsigned at = line_first;
        if (!some || turns == 1) { // the newest that is due
            some = true;
            copy_picture(out, waiting[at].picture);
        }
        if (!--waiting[at].times) { line_first = (line_first + 1) % LINE; line_n--; }
    }
    pthread_mutex_unlock(&line_lock);
    holding = some;
    if (some) showing_shown++;
    return some;
}

#ifdef EG_DESKTOP
// The window draws a picture for every turn of the screen, whatever its speed, and asks for the game's while it does.
static bool screen_ready, stage_ready;
static struct picture *on_screen;

JNIEXPORT void JNICALL Java_desktop_Screen_gameOpen(JNIEnv *e, jclass c, jlong find) {
    bool eg_gl_open(void *(*)(const char *));
    const char *problem = eg_gl_open((void *(*)(const char *))(intptr_t)find) ? stage_open() : "not all of OpenGL 3.3";
    if (problem) { snprintf(chip_said, sizeof chip_said, "%s", problem); LOGE("%s", problem); chip_failed = true; }
    stage_ready = !problem;
}

JNIEXPORT jboolean JNICALL Java_desktop_Screen_game(JNIEnv *e, jclass c, jint x, jint y, jint w, jint h, jlong time) {
    static int64_t last;
    static double owed; // places in the line
    if (!stage_ready || (!on_screen && !(on_screen = calloc(1, sizeof *on_screen)))) return false;
    const int64_t since = time - last;
    last = time;
    if (since > 2000000 && since < 50000000) screen_hz = screen_hz ? screen_hz * 0.97f + 1e9f / since * 0.03f : 1e9f / since;
    // Counted by the screen's own even beat, which the clock only measures. One of 60, 120 or 240 Hz takes the same each time.
    double step = 120 / (screen_hz > 20 ? screen_hz : 60), even = step >= 0.95 ? round(step) : 1 / round(1 / step);
    if (fabs(step - even) < 0.04 * even) step = even;
    if (since > 50000000) step = since / 1e9 * 120;
    owed += step;
    int turns = (int)(owed + 1e-6);
    owed -= turns;
    if (turns) line_take(on_screen, turns > LINE_MOST ? LINE_MOST : turns);
    if (!on_screen->w) return false;
    pthread_mutex_lock(&window_lock);
    chip_draw(on_screen, w, h, x, y);
    shown++;
    pthread_mutex_unlock(&window_lock);
    return true;
}
#else
static AChoreographer *screen;

static void screen_turn(int64_t time, void *data) {
    static int64_t last;
    static struct picture *out; // the picture on its way to the window, which must not hold up the game
    if (!out && !(out = malloc(sizeof *out))) return;
    int64_t since = time - last;
    last = time;
    if (since > 4000000 && since < 40000000) screen_hz = screen_hz ? screen_hz * 0.95f + 1e9f / since * 0.05f : 1e9f / since;
    // A 60 Hz screen has no time for the pictures in between: it passes over every other place in the line.
    if (line_take(out, since > 12500000 && since < 40000000 ? 2 : 1)) show(out);
    if (quiet_turns < 30) AChoreographer_postFrameCallback64(screen, screen_turn, NULL);
}

static void *screen_loop(void *arg) {
    ALooper_prepare(0);
    screen = AChoreographer_getInstance();
    while (true) {
        pthread_mutex_lock(&line_lock);
        while (!line_n) pthread_cond_wait(&line_more, &line_lock);
        quiet_turns = 0;
        pthread_mutex_unlock(&line_lock);
        AChoreographer_postFrameCallback64(screen, screen_turn, NULL);
        while (quiet_turns < 30) ALooper_pollOnce(1000, NULL, NULL, NULL);
    }
    return NULL;
}
#endif

static bool screen_start(void) {
    for (int i = 0; i < LINE; i++) if (!(waiting[i].picture = malloc(sizeof(struct picture)))) return false;
#ifdef EG_DESKTOP
    return screen_ready = true;
#else
    pthread_t t;
    return pthread_create(&t, NULL, screen_loop, NULL) == 0;
#endif
}

static void present(void) {
    if (!frame_new) return;
    frame_new = false;
#ifdef EG_DESKTOP
    if (!screen_ready && !screen_start()) return;
#else
    if (!core.smooth_frame) { show(&frame); return; }
#endif
    if (between_new) line_add(&between, 1);
    line_add(&frame, between_new ? 1 : 2);
}

// ---- JNI (app.emeraldgarden.Core) ----

#define JNI(ret, name) JNIEXPORT ret JNICALL Java_app_emeraldgarden_Core_##name

// Returns null when the game is running, or the reason it is not. jnumbers are those of wide_config, in its order,
// or null for a game without them, which then is 4:3 and flat.
JNI(jstring, open)(JNIEnv *e, jobject o, jstring jcore, jstring jrom, jstring jdir, jobject ram, jobject timing, jintArray jnumbers, jboolean jwide, jboolean smooth, jboolean jfast, jbyteArray jdisc) {
    fast = jfast;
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
    *(void **)&core.drive_keep = dlsym(h, "drive_keep"); // only for CD games
    *(void **)&core.drive_back = dlsym(h, "drive_back");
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
    if (jdisc) {
        SYM(void (*)(const uint8_t *, size_t), drive_setup, "drive_setup");
        jbyte *list = (*e)->GetByteArrayElements(e, jdisc, NULL);
        if (!list) return NULL;
        drive_setup((const uint8_t *)list, (*e)->GetArrayLength(e, jdisc));
        (*e)->ReleaseByteArrayElements(e, jdisc, list, JNI_ABORT);
    }
    s = (*e)->GetStringUTFChars(e, jrom, 0);
    struct retro_game_info game = {.path = s};
    bool ok = load_game(&game);
    (*e)->ReleaseStringUTFChars(e, jrom, s);
    if (!ok) return (*e)->NewStringUTF(e, "The core refused this game file");
    core.wide_w = WIDE_W;
    core.wide_h = WIDE_H;
    void (*wide_size)(int *, int *);
    *(void **)&wide_size = dlsym(h, "wide_size"); // only a core for another console has it
    if (wide_size) wide_size(&core.wide_w, &core.wide_h);
    if (core.wide_w * core.wide_h > WIDE_W * WIDE_H) return (*e)->NewStringUTF(e, "The core draws too much");
    if (jnumbers) {
        jint n[18];
        (*e)->GetIntArrayRegion(e, jnumbers, 0, 18, n);
        if ((*e)->ExceptionCheck(e)) return NULL;
        numbers = (struct wide_config){core.memory(RETRO_MEMORY_SYSTEM_RAM), n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8], n[9], n[10], n[11], n[12], n[13], n[14], n[15], n[16], n[17]};
        *(void **)&core.layers_setup = dlsym(h, "layers_setup");
        *(void **)&core.layers_frame = dlsym(h, "layers_frame");
    }
    if (jnumbers && jwide) {
        SYM(void (*)(const struct wide_config *), wide_setup, "wide_setup");
        *(void **)&core.wide_frame = dlsym(h, "wide_frame");
        if (!core.wide_frame || !numbers.ram) return (*e)->NewStringUTF(e, "The core cannot draw 16:9");
        wide_setup(&numbers);
    }
    if (smooth) {
        SYM(void (*)(int), smooth_setup, "smooth_setup");
        *(void **)&core.smooth_counts = dlsym(h, "smooth_counts");
        const uint32_t *(*pictures)(int *);
        *(void **)&pictures = dlsym(h, "smooth_frame");
        if (!pictures || !core.smooth_counts || !screen_start()) return (*e)->NewStringUTF(e, "The core cannot draw 120 fps");
        core.smooth_frame = pictures;
        smooth_setup(1);
    }
    struct retro_system_av_info av = {0};
    av_info(&av);
    fps = av.timing.fps;
    rate = av.timing.sample_rate;
    if (fps < 40 || fps > 70 || rate < 8000) return (*e)->NewStringUTF(e, "The core gave no usable timing");
    return NULL;
}

JNI(jint, shown)(JNIEnv *e, jobject o) { return shown; }

JNI(jdouble, fps)(JNIEnv *e, jobject o) { return fps; }

// times: 0 emulation, 1 memory copy, 2 drawing, 3 waiting on audio (ns). Returns 1 if audio paced the frame.
JNI(jint, frame)(JNIEnv *e, jobject o, jint buttons, jboolean quiet) {
    silent = quiet;
    pad = buttons;
    static bool apart;
    if (apart != staged && core.layers_setup && core.layers_frame) core.layers_setup((apart = staged) ? &numbers : NULL);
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
#ifndef EG_DESKTOP
    win_w = win_h = 0;
    window_use = FRESH;
#endif
    pthread_mutex_unlock(&window_lock);
}

// How the picture is drawn: sharp pixels, then the 2.5D look: on, blur, depth, shadows, light. Counts at once, but when the answer is true, only in a new window.
JNI(jboolean, effects)(JNIEnv *e, jobject o, jboolean sharp, jboolean on, jint blur, jint depth, jboolean shadows, jboolean light) {
    pthread_mutex_lock(&window_lock);
    looks = (struct stage_look){blur, depth, shadows, light, sharp};
    staged = on && !chip_failed;
#ifdef EG_DESKTOP
    bool wrong = false;
#else
    bool wrong = window && (staged || sharp) && !chip_failed && window_use == BY_HAND;
#endif
    pthread_mutex_unlock(&window_lock);
    return wrong;
}

// For the report: why neither the 2.5D look nor sharp pixels work here, or NULL.
JNI(jstring, effectsProblem)(JNIEnv *e, jobject o) { return chip_failed ? (*e)->NewStringUTF(e, chip_said) : NULL; }

JNI(void, audio)(JNIEnv *e, jobject o, jboolean on) {
    if (on && !stream) audio_open();
    if (!on) audio_close();
}

// How 120 fps went: made, not understood, not a level, cuts, then shown, late and dropped, and the screen's speed. NULL at 60 fps.
JNI(jintArray, smoothness)(JNIEnv *e, jobject o) {
    if (!core.smooth_frame) return NULL;
    const struct smooth_stats *s = core.smooth_counts();
    jint n[8] = {(jint)s->made, (jint)s->unlike, (jint)s->other, (jint)s->cut, (jint)showing_shown, (jint)showing_late, (jint)showing_dropped, (jint)(screen_hz + 0.5f)};
    jintArray a = (*e)->NewIntArray(e, 8);
    if (a) (*e)->SetIntArrayRegion(e, a, 0, 8, n);
    return a;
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

// A state for another process: the game as it is now, and the state of save above if there is one.
// Four numbers, then for each of the two the drive of a CD game and the core's own state.
#define KEPT_MAGIC 0x31544745
#define DRIVE 64
JNI(jbyteArray, keep)(JNIEnv *e, jobject o) {
    uint32_t n = core.state_size(), head[4] = {KEPT_MAGIC, state ? state_n : 0, n, 0};
    size_t all = sizeof head + 2 * DRIVE + head[1] + n;
    uint8_t *to = calloc(all, 1);
    if (!to) return NULL;
    uint8_t *first = to + sizeof head, *second = first + DRIVE + head[1];
    memcpy(to, head, sizeof head);
    if (core.drive_keep) core.drive_keep(first);
    memcpy(first + DRIVE, state, head[1]);
    bool ok = core.save(second + DRIVE, n);
    if (core.drive_keep) core.drive_keep(second);
    // Saving made the drive forget what goes with the first one.
    if (core.drive_back) core.drive_back(first);
    jbyteArray a = ok ? (*e)->NewByteArray(e, all) : NULL;
    if (a) (*e)->SetByteArrayRegion(e, a, 0, all, (const jbyte *)to);
    free(to);
    return a;
}

// Goes on from there. 0 when it did not work, 1 when it did, and 2 when load works too now.
JNI(jint, back)(JNIEnv *e, jobject o, jbyteArray kept) {
    uint32_t head[4], all = (*e)->GetArrayLength(e, kept);
    if (all < sizeof head) return 0;
    uint8_t *from = (uint8_t *)(*e)->GetByteArrayElements(e, kept, NULL);
    if (!from) return 0;
    memcpy(head, from, sizeof head);
    jint how = 0;
    if (head[0] == KEPT_MAGIC && head[1] <= all && head[2] <= all && sizeof head + 2 * DRIVE + (size_t)head[1] + head[2] == all) {
        const uint8_t *first = from + sizeof head, *second = first + DRIVE + head[1];
        if (core.drive_back) core.drive_back(second);
        how = core.load(second + DRIVE, head[2]);
        void *p = how && head[1] ? realloc(state, head[1]) : NULL;
        if (p) {
            state = p;
            state_n = head[1];
            memcpy(state, first + DRIVE, state_n);
            if (core.drive_back) core.drive_back(first);
            how = 2;
        }
    }
    (*e)->ReleaseByteArrayElements(e, kept, (jbyte *)from, JNI_ABORT);
    return how;
}
