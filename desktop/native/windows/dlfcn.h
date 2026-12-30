#pragma once
#include <windows.h>
#define RTLD_NOW 0
#define RTLD_LOCAL 0
static inline void *dlopen(const char *path, int how) { (void)how; return (void *)LoadLibraryA(path); }
static inline void *dlsym(void *lib, const char *name) { return (void *)GetProcAddress((HMODULE)lib, name); }
static inline const char *dlerror(void) { static char s[60]; snprintf(s, sizeof s, "The core does not load (%lu)", GetLastError()); return s; }
