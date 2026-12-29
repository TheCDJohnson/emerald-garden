#!/usr/bin/env bash
# Builds BlastEm for Android into app/src/main/jniLibs (ignored by Git).
# Usage: ANDROID_HOME=/path/to/sdk tools/build-blastem.sh [ABI]
#   ABI: arm64-v8a (default, the handhelds) or x86_64 (the Android emulator).
# Needs NDK 28.2.13676358, Python 3 and make. Takes about 20 minutes.
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD; abi=${1:-arm64-v8a}
ndk=${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}
llvm=$ndk/toolchains/llvm/prebuilt/linux-x86_64
case $abi in arm64-v8a) plat=android-arm64;; x86_64) plat=android-x86_64;; *) echo "unknown ABI $abi" >&2; exit 1;; esac
out=$root/app/src/main/jniLibs/$abi; mkdir -p "$out"

# BlastEm builds inside its own folder, so work on a copy and keep the submodule clean.
b=$root/build/cores/blastem-$abi; mkdir -p "$b"
cp -ru third_party/blastem/. "$b/"; rm -f "$b/.git"
# Our 16:9 picture, the clock fix, going on after a bad address, and Sega CD games without a BIOS. Only touches the files when something changed, so make does not start over.
n=$b.new; rm -rf "$n"; mkdir "$n"; cp third_party/blastem/{vdp,genesis,config,segacd,cdd_mcu,libblastem}.c third_party/blastem/Makefile "$n/"; patch -s -p1 -d "$n" < genesis/blastem.patch
for f in vdp.c genesis.c config.c segacd.c cdd_mcu.c libblastem.c Makefile; do cmp -s "$n/$f" "$b/$f" || cp "$n/$f" "$b/$f"; done; rm -r "$n"
for f in wide.c wide.h smooth.c smooth.h drive.c drive.h; do cmp -s genesis/$f "$b/$f" || { cp genesis/$f "$b/$f"; touch "$b/vdp.c"; }; done
# The linker script hides everything but libretro's functions.
if ! grep -q 'drive_' "$b/link.T"; then sed -i 's/global: retro_\*;\( wide_\*;\)\?\( smooth_\*;\)\?\( layers_\*;\)\?/global: retro_*; wide_*; smooth_*; layers_*; drive_*;/' "$b/link.T"; rm -f "$b"/*libretro_android.so "$b/libblastem.so"; fi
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
[ "$("$llvm/bin/llvm-nm" -D "$out/libblastem_core.so" | grep -cE ' T (wide_(setup|frame)|smooth_(setup|frame|counts)|layers_(setup|frame)|drive_(setup|level))$')" = 9 ] || { echo "The core does not offer the 16:9 picture, the 120 fps picture or the Sega CD" >&2; exit 1; }
ls -l "$out"
