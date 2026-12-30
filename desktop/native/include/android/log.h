#pragma once
#include <stdarg.h>
#include <stdio.h>
enum { ANDROID_LOG_INFO = 4, ANDROID_LOG_WARN, ANDROID_LOG_ERROR };
static inline int __android_log_vprint(int how, const char *tag, const char *text, va_list a) { (void)how; fprintf(stderr, "%s: ", tag); int n = vfprintf(stderr, text, a); fputc('\n', stderr); return n; }
static inline int __android_log_print(int how, const char *tag, const char *text, ...) { va_list a; va_start(a, text); int n = __android_log_vprint(how, tag, text, a); va_end(a); return n; }
