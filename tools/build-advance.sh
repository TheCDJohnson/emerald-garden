#!/usr/bin/env bash
# Builds the core for the Sonic Advance games and the player for the Tiny Chao Garden, both mGBA with the files in gba/, for Android into app/src/main/jniLibs (ignored by Git).
# Usage: ANDROID_HOME=/path/to/sdk tools/build-advance.sh [ABI]
#   ABI: arm64-v8a (default, the handhelds) or x86_64 (the Android emulator).
# Needs NDK 28.2.13676358, CMake and Ninja. Takes about a minute.
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD; abi=${1:-arm64-v8a}
ndk=${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}
llvm=$ndk/toolchains/llvm/prebuilt/linux-x86_64
case $abi in arm64-v8a) cc=$llvm/bin/aarch64-linux-android29-clang;; x86_64) cc=$llvm/bin/x86_64-linux-android29-clang;; *) echo "unknown ABI $abi" >&2; exit 1;; esac
out=$root/app/src/main/jniLibs/$abi; mkdir -p "$out"
b=$root/build/cores/advance-$abi; mkdir -p "$b"
# Only the console itself: no files but the game, no debugger, no window.
off=(ENABLE_SCRIPTING ENABLE_DEBUGGERS ENABLE_GDB_STUB USE_FFMPEG USE_ZLIB USE_MINIZIP USE_PNG USE_LIBZIP USE_SQLITE3 USE_ELF USE_LUA USE_JSON_C USE_FREETYPE USE_LZMA USE_EDITLINE USE_EPOXY USE_DISCORD_RPC BUILD_GL BUILD_GLES2 BUILD_GLES3 BUILD_SHARED M_CORE_GB)
off=("${off[@]/#/-D}"); off=("${off[@]/%/=OFF}")
cmake -G Ninja -S third_party/mgba -B "$b" -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-29 \
  -DCMAKE_BUILD_TYPE=Release -DLIBMGBA_ONLY=ON -DBUILD_STATIC=ON -DM_CORE_GBA=ON -DCMAKE_POSITION_INDEPENDENT_CODE=ON "${off[@]}" >"$b.log" 2>&1 || { tail -30 "$b.log" >&2; exit 1; }
ninja -C "$b" >>"$b.log" 2>&1 || { tail -30 "$b.log" >&2; exit 1; }
# The console's structures depend on what it was built with, so our files get the same settings.
read -ra with <<<"$(grep -m1 'DEFINES = .*M_CORE_GBA' "$b/build.ninja" | sed 's/.*DEFINES = //')"
lib=$b/libmgba.a; [ -f "$lib" ] || { echo "mGBA did not build" >&2; exit 1; }
"$cc" -O3 -Wall -Wextra -Wno-unused-parameter -Wno-sign-compare "${with[@]}" -fPIC -shared -fvisibility=default \
  -Ithird_party/mgba/include -I"$b/include" -Ithird_party/mgba/src -Ithird_party/blastem \
  gba/advance.c gba/picture.c "$lib" -lm -Wl,-z,defs,--version-script=gba/exports.txt -o "$b/advance_core.so"
"$llvm/bin/llvm-strip" -o "$out/libadvance_core.so" "$b/advance_core.so"
[ "$("$llvm/bin/llvm-nm" -D "$out/libadvance_core.so" | grep -cE ' T (wide_(setup|frame|size)|smooth_(setup|frame|counts)|layers_(setup|frame)|drive_setup)$')" = 9 ] || { echo "The core does not offer all it should" >&2; exit 1; }
# The Tiny Chao Garden runs beside a level, so it is a library with a console of its own.
"$cc" -O3 -Wall -Wextra -Wno-unused-parameter -Wno-sign-compare "${with[@]}" -fPIC -shared -fvisibility=hidden \
  -Ithird_party/mgba/include -I"$b/include" -Ithird_party/mgba/src \
  gba/tiny.c gba/tiny_garden.c gba/tiny_view.c "$lib" -lm -ljnigraphics -Wl,-z,defs,--exclude-libs,ALL -o "$b/tiny.so"
"$llvm/bin/llvm-strip" -o "$out/libtiny.so" "$b/tiny.so"
[ "$("$llvm/bin/llvm-nm" -D "$out/libtiny.so" | grep -c ' T ')" = 9 ] || { echo "The tiny garden does not offer what it should" >&2; exit 1; }
ls -l "$out"
