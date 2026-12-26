#!/usr/bin/env bash
# Builds the Genesis cores for Android into testapp/src/main/jniLibs (ignored by Git).
# Usage: ANDROID_HOME=/path/to/sdk tools/build-cores.sh [ABI] [blastem|clownmdemu]
#   ABI: arm64-v8a (default, the handhelds) or x86_64 (the Android emulator).
# Needs NDK 28.2.13676358, CMake, Python 3 and make. BlastEm takes several minutes.
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD; abi=${1:-arm64-v8a}; which=${2:-all}
ndk=${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}
llvm=$ndk/toolchains/llvm/prebuilt/linux-x86_64
case $abi in arm64-v8a) plat=android-arm64;; x86_64) plat=android-x86_64;; *) echo "unknown ABI $abi" >&2; exit 1;; esac
out=$root/testapp/src/main/jniLibs/$abi; mkdir -p "$out"

if [ "$which" != clownmdemu ]; then
  # BlastEm builds inside its own folder, so work on a copy and keep the submodule clean.
  b=$root/build/cores/blastem-$abi; mkdir -p "$b"
  cp -ru third_party/blastem/. "$b/"; rm -f "$b/.git"
  make -C "$b" -f Makefile.libretro platform=$plat NDK_LLVM="$llvm" AR="$llvm/bin/llvm-ar" \
    ANDROID_API=29 NOLTO=1 -j"$(nproc)"
  if [ "$abi" = x86_64 ]; then
    # BlastEm's makefile leaves two functions out of this mix of options, so the library would not load. Link them in.
    cc=$llvm/bin/x86_64-linux-android29-clang; mkdir -p "$b/obj/extra"
    for f in backend_x86 gen_x86; do
      "$cc" -O2 -std=gnu99 -w -DNEW_CORE -DNEW_Z80 -DIS_LIB -DDISABLE_NUKLEAR -fPIC -c "$b/$f.c" -o "$b/obj/extra/$f.o"
    done
    "$cc" -shared -o "$b/blastem_libretro_android.so" $(find "$b/obj" -name '*.o') -lm -Wl,-z,defs
  fi
  "$llvm/bin/llvm-strip" -o "$out/libblastem_core.so" "$b/blastem_libretro_android.so"
fi
if [ "$which" != blastem ]; then
  b=$root/build/cores/clownmdemu-$abi
  cmake -S third_party/clownmdemu -B "$b" -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=$abi -DANDROID_PLATFORM=android-29 -DCMAKE_BUILD_TYPE=Release
  cmake --build "$b" -j"$(nproc)"
  "$llvm/bin/llvm-strip" -o "$out/libclownmdemu_core.so" "$(find "$b" -name '*libretro*.so' | head -1)"
fi
ls -l "$out"
