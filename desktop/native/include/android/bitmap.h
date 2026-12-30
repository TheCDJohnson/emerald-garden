// The pixels of the desktop's android.graphics.Bitmap.
#pragma once
#include <jni.h>
#include <stdint.h>
typedef struct { uint32_t width, height, stride; int32_t format; uint32_t flags; } AndroidBitmapInfo;
enum { ANDROID_BITMAP_FORMAT_RGBA_8888 = 1 };
#ifdef __cplusplus
#define EG_CALL(e, name, ...) (e)->name(__VA_ARGS__)
#else
#define EG_CALL(e, name, ...) (*(e))->name(e, __VA_ARGS__)
#endif
static inline int AndroidBitmap_getInfo(JNIEnv *e, jobject b, AndroidBitmapInfo *i) {
    jclass c = EG_CALL(e, GetObjectClass, b);
    i->width = (uint32_t)EG_CALL(e, GetIntField, b, EG_CALL(e, GetFieldID, c, "width", "I"));
    i->height = (uint32_t)EG_CALL(e, GetIntField, b, EG_CALL(e, GetFieldID, c, "height", "I"));
    i->stride = i->width * 4; i->format = ANDROID_BITMAP_FORMAT_RGBA_8888; i->flags = 0;
    EG_CALL(e, DeleteLocalRef, c);
    return 0;
}
static inline int AndroidBitmap_lockPixels(JNIEnv *e, jobject b, void **to) {
    jclass c = EG_CALL(e, GetObjectClass, b);
    jobject p = EG_CALL(e, GetObjectField, b, EG_CALL(e, GetFieldID, c, "pixels", "Ljava/nio/ByteBuffer;"));
    *to = EG_CALL(e, GetDirectBufferAddress, p);
    EG_CALL(e, DeleteLocalRef, p); EG_CALL(e, DeleteLocalRef, c);
    return *to ? 0 : -1;
}
static inline int AndroidBitmap_unlockPixels(JNIEnv *e, jobject b) {
    jclass c = EG_CALL(e, GetObjectClass, b);
    EG_CALL(e, SetBooleanField, b, EG_CALL(e, GetFieldID, c, "changed", "Z"), JNI_TRUE);
    EG_CALL(e, DeleteLocalRef, c);
    return 0;
}
