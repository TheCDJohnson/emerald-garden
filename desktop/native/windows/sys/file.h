// flock for Windows. The lock is on a byte far behind the end, for one on the file's own bytes would keep out the reader too.
#pragma once
#include <fcntl.h>
#include <stdint.h>
#include <windows.h>
// The emulator has an io.h too, whose name for "seen" is that of the system's.
intptr_t _get_osfhandle(int);
int open(const char *, int, ...);
int close(int);
#define LOCK_EX 2
#define LOCK_NB 4
#define O_CLOEXEC _O_NOINHERIT
#define usleep(n) Sleep((n) / 1000)
static inline int flock(int file, int how) {
    OVERLAPPED at = {0};
    at.OffsetHigh = 0x10;
    return LockFileEx((HANDLE)_get_osfhandle(file), (how & LOCK_EX ? LOCKFILE_EXCLUSIVE_LOCK : 0) | (how & LOCK_NB ? LOCKFILE_FAIL_IMMEDIATELY : 0), 0, 1, 0, &at) ? 0 : -1;
}
