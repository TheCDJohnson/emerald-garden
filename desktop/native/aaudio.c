// Sound output for frontend.c and garden_jni.cpp, through miniaudio, which knows the systems of Windows and Linux.
#include "include/aaudio/AAudio.h"
#define MA_NO_DECODING
#define MA_NO_ENCODING
#define MA_NO_GENERATION
#define MA_NO_RESOURCE_MANAGER
#define MA_NO_NODE_GRAPH
#define MA_NO_ENGINE
#define MINIAUDIO_IMPLEMENTATION
#include "miniaudio.h"
#include <stdbool.h>
#include <stdlib.h>
#include <string.h>

struct AAudioStreamBuilder { int32_t rate, capacity; AAudioStream_dataCallback ask; void *with; };
struct AAudioStream {
    ma_device device;
    ma_event room;
    AAudioStream_dataCallback ask;
    void *with;
    // Pairs of samples on their way. head and tail only grow. The device takes, the game puts.
    int16_t *ring;
    uint32_t capacity;
    ma_atomic_uint32 head, tail, most, short_of;
    bool going;
};

static void feed(ma_device *d, void *out, const void *in, ma_uint32 n) {
    (void)in;
    AAudioStream *s = d->pUserData;
    if (s->ask) { s->ask(s, s->with, out, (int32_t)n); return; }
    uint32_t head = ma_atomic_uint32_get(&s->head), tail = ma_atomic_uint32_get(&s->tail), there = tail - head, take = there < n ? there : n;
    for (uint32_t i = 0; i < take; i++) memcpy((int16_t *)out + i * 2, s->ring + (head + i) % s->capacity * 2, 4);
    memset((int16_t *)out + take * 2, 0, (size_t)(n - take) * 4);
    if (take < n && s->going) ma_atomic_uint32_set(&s->short_of, ma_atomic_uint32_get(&s->short_of) + 1);
    s->going = there > 0;
    ma_atomic_uint32_set(&s->head, head + take);
    ma_event_signal(&s->room);
}

aaudio_result_t AAudio_createStreamBuilder(AAudioStreamBuilder **b) { *b = calloc(1, sizeof **b); if (!*b) return AAUDIO_ERROR_UNAVAILABLE; (*b)->rate = 48000; return AAUDIO_OK; }
void AAudioStreamBuilder_setFormat(AAudioStreamBuilder *b, int32_t f) { (void)b; (void)f; }
void AAudioStreamBuilder_setChannelCount(AAudioStreamBuilder *b, int32_t n) { (void)b; (void)n; }
void AAudioStreamBuilder_setSampleRate(AAudioStreamBuilder *b, int32_t r) { b->rate = r; }
void AAudioStreamBuilder_setPerformanceMode(AAudioStreamBuilder *b, int32_t m) { (void)b; (void)m; }
void AAudioStreamBuilder_setBufferCapacityInFrames(AAudioStreamBuilder *b, int32_t n) { b->capacity = n; }
void AAudioStreamBuilder_setDataCallback(AAudioStreamBuilder *b, AAudioStream_dataCallback f, void *with) { b->ask = f; b->with = with; }
aaudio_result_t AAudioStreamBuilder_delete(AAudioStreamBuilder *b) { free(b); return AAUDIO_OK; }

aaudio_result_t AAudioStreamBuilder_openStream(AAudioStreamBuilder *b, AAudioStream **out) {
    AAudioStream *s = calloc(1, sizeof *s);
    *out = NULL;
    if (!s) return AAUDIO_ERROR_UNAVAILABLE;
    s->ask = b->ask; s->with = b->with;
    s->capacity = b->capacity > 0 ? (uint32_t)b->capacity : (uint32_t)b->rate / 5;
    ma_atomic_uint32_set(&s->most, s->capacity);
    s->ring = calloc(s->capacity, 4);
    ma_device_config c = ma_device_config_init(ma_device_type_playback);
    c.playback.format = ma_format_s16;
    c.playback.channels = 2;
    c.sampleRate = (ma_uint32)b->rate;
    c.periodSizeInMilliseconds = 10;
    c.performanceProfile = ma_performance_profile_low_latency;
    c.dataCallback = feed;
    c.pUserData = s;
    if (!s->ring || ma_event_init(&s->room) != MA_SUCCESS) { free(s->ring); free(s); return AAUDIO_ERROR_UNAVAILABLE; }
    if (ma_device_init(NULL, &c, &s->device) != MA_SUCCESS) { ma_event_uninit(&s->room); free(s->ring); free(s); return AAUDIO_ERROR_UNAVAILABLE; }
    *out = s;
    return AAUDIO_OK;
}
aaudio_result_t AAudioStream_requestStart(AAudioStream *s) { return ma_device_start(&s->device) == MA_SUCCESS ? AAUDIO_OK : AAUDIO_ERROR_UNAVAILABLE; }
aaudio_result_t AAudioStream_requestStop(AAudioStream *s) { ma_device_stop(&s->device); return AAUDIO_OK; }
aaudio_result_t AAudioStream_close(AAudioStream *s) { ma_device_uninit(&s->device); ma_event_uninit(&s->room); free(s->ring); free(s); return AAUDIO_OK; }
aaudio_result_t AAudioStream_setBufferSizeInFrames(AAudioStream *s, int32_t n) { ma_atomic_uint32_set(&s->most, n < 64 ? 64 : (uint32_t)n < s->capacity ? (uint32_t)n : s->capacity); return n; }
int32_t AAudioStream_getFramesPerBurst(AAudioStream *s) { return (int32_t)s->device.playback.internalPeriodSizeInFrames; }
int32_t AAudioStream_getXRunCount(AAudioStream *s) { return (int32_t)ma_atomic_uint32_get(&s->short_of); }

aaudio_result_t AAudioStream_write(AAudioStream *s, const void *from, int32_t frames, int64_t nanos) {
    int32_t done = 0;
    int left = (int)(nanos / 1000000);
    while (done < frames) {
        uint32_t tail = ma_atomic_uint32_get(&s->tail), most = ma_atomic_uint32_get(&s->most), full = tail - ma_atomic_uint32_get(&s->head);
        if (full >= most) {
            // The system's own thread says when it took some. It asks for a new device by itself when headphones are plugged in.
            if (left <= 0) break;
#ifdef _WIN32
            WaitForSingleObject((HANDLE)s->room, 5);
#else
            ma_sleep(2);
#endif
            left -= 5;
            continue;
        }
        uint32_t n = most - full < (uint32_t)(frames - done) ? most - full : (uint32_t)(frames - done);
        for (uint32_t i = 0; i < n; i++) memcpy(s->ring + (tail + i) % s->capacity * 2, (const int16_t *)from + (done + (int32_t)i) * 2, 4);
        ma_atomic_uint32_set(&s->tail, tail + n);
        done += (int32_t)n;
    }
    return done;
}
