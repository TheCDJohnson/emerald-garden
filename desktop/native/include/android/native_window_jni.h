// There is one window, which belongs to desktop.Desktop. Here it only counts whether the place for the picture is there.
#pragma once
#include <jni.h>
typedef struct ANativeWindow ANativeWindow;
static inline ANativeWindow *ANativeWindow_fromSurface(JNIEnv *e, jobject s) { (void)e; return (ANativeWindow *)(s ? (void *)1 : (void *)0); }
static inline void ANativeWindow_release(ANativeWindow *w) { (void)w; }
