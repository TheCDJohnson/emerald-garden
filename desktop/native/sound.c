// The menu's music and signals, and the tiny garden's sound: desktop.Sound. Also the two things desktop.Alone asks of the system.
#include <jni.h>
#include <stdbool.h>
#define MA_NO_ENCODING
#define MA_NO_GENERATION
#define MA_NO_MP3
#define MA_NO_FLAC
#define STB_VORBIS_HEADER_ONLY
#include "stb_vorbis.c"
#define MINIAUDIO_IMPLEMENTATION
#include "miniaudio.h"
#undef STB_VORBIS_HEADER_ONLY
#include "stb_vorbis.c"
#include <stdlib.h>
#include <string.h>

#define JNI(ret, name) JNIEXPORT ret JNICALL Java_desktop_##name
enum { MOST = 16 };
static ma_engine engine;
static struct channel {
    bool used, stream, stopped;
    ma_sound sound;
    ma_audio_buffer buffer;
    short *samples;
    ma_pcm_rb ring;
} all[MOST];

JNI(jboolean, Sound_open)(JNIEnv *e, jclass c) { (void)e; (void)c; return ma_engine_init(NULL, &engine) == MA_SUCCESS; }

static int place(void) {
    for (int i = 0; i < MOST; i++) if (!all[i].used) { memset(&all[i], 0, sizeof all[i]); return i; }
    return -1;
}

JNI(jint, Sound_load0)(JNIEnv *e, jclass c, jbyteArray ogg) {
    (void)c;
    int id = place();
    if (id < 0) return -1;
    struct channel *s = &all[id];
    jbyte *in = (*e)->GetByteArrayElements(e, ogg, NULL);
    int channels, rate;
    int n = stb_vorbis_decode_memory((const unsigned char *)in, (*e)->GetArrayLength(e, ogg), &channels, &rate, &s->samples);
    (*e)->ReleaseByteArrayElements(e, ogg, in, JNI_ABORT);
    if (n <= 0) return -1;
    ma_audio_buffer_config b = ma_audio_buffer_config_init(ma_format_s16, (ma_uint32)channels, (ma_uint64)n, s->samples, NULL);
    b.sampleRate = (ma_uint32)rate;
    if (ma_audio_buffer_init(&b, &s->buffer) != MA_SUCCESS) { free(s->samples); return -1; }
    if (ma_sound_init_from_data_source(&engine, &s->buffer, MA_SOUND_FLAG_NO_SPATIALIZATION, NULL, &s->sound) != MA_SUCCESS) { ma_audio_buffer_uninit(&s->buffer); free(s->samples); return -1; }
    s->used = true;
    return id;
}

JNI(jint, Sound_stream0)(JNIEnv *e, jclass c, jint rate, jint frames) {
    (void)e; (void)c;
    int id = place();
    if (id < 0) return -1;
    struct channel *s = &all[id];
    // What Android calls the size of the buffer is how far the writer may run ahead. Below a moment of 30 ms it would crackle here.
    int least = rate * 3 / 100;
    if (ma_pcm_rb_init(ma_format_s16, 2, (ma_uint32)(frames < least ? least : frames), NULL, NULL, &s->ring) != MA_SUCCESS) return -1;
    ma_pcm_rb_set_sample_rate(&s->ring, (ma_uint32)rate);
    if (ma_sound_init_from_data_source(&engine, &s->ring, MA_SOUND_FLAG_NO_SPATIALIZATION, NULL, &s->sound) != MA_SUCCESS) { ma_pcm_rb_uninit(&s->ring); return -1; }
    s->used = s->stream = true;
    return id;
}

// Waits for room, like Android. A sound that is stopped or an output that takes nothing ends the wait.
JNI(jint, Sound_write0)(JNIEnv *e, jclass c, jint id, jshortArray from, jint at, jint count) {
    (void)c;
    struct channel *s = &all[id];
    int done = 0;
    for (int waited = 0; done < count && waited < 200;) {
        if (!s->used || s->stopped) break;
        ma_uint32 n = (ma_uint32)(count - done) / 2;
        void *to;
        if (!n || ma_pcm_rb_acquire_write(&s->ring, &n, &to) != MA_SUCCESS) break;
        if (n) { (*e)->GetShortArrayRegion(e, from, at + done, (jsize)n * 2, to); ma_pcm_rb_commit_write(&s->ring, n); done += (int)n * 2; }
        else { ma_sleep(2); waited += 2; }
    }
    return done;
}

JNI(void, Sound_set0)(JNIEnv *e, jclass c, jint id, jint what, jfloat v) {
    (void)e; (void)c;
    if (id < 0 || id >= MOST || !all[id].used) return;
    struct channel *s = &all[id];
    switch (what) {
    case 0: s->stopped = v == 0; if (v) ma_sound_start(&s->sound); else ma_sound_stop(&s->sound); break;
    case 1: ma_sound_set_volume(&s->sound, v); break;
    case 2: ma_sound_set_pitch(&s->sound, v); break;
    case 3: ma_sound_set_looping(&s->sound, v != 0); break;
    case 4:
        ma_sound_uninit(&s->sound);
        if (s->stream) ma_pcm_rb_uninit(&s->ring); else { ma_audio_buffer_uninit(&s->buffer); free(s->samples); }
        s->used = false;
    }
}

#ifdef _WIN32
JNI(void, Alone_allow)(JNIEnv *e, jclass c, jint pid) { (void)e; (void)c; AllowSetForegroundWindow((DWORD)pid); }
JNI(void, Alone_tell0)(JNIEnv *e, jclass c, jstring text) {
    (void)c;
    const jchar *t = (*e)->GetStringChars(e, text, NULL);
    wchar_t s[500] = {0};
    for (int i = 0, n = (*e)->GetStringLength(e, text); i < n && i < 499; i++) s[i] = t[i];
    (*e)->ReleaseStringChars(e, text, t);
    MessageBoxW(NULL, s, L"Emerald Garden", MB_ICONERROR);
}
#endif
