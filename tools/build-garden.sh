#!/usr/bin/env bash
# Builds Dolphin and our front end to it into app/src/main/jniLibs/<ABI>/libgarden.so.
# The first build takes about half an hour on four cores. Needs ANDROID_HOME with NDK 28.2.13676358 and CMake 3.31.6.
#   tools/build-garden.sh [ABI]    arm64-v8a (default, the handhelds) or x86_64 (the Android emulator)
set -euo pipefail
abi=${1:-arm64-v8a}
root=$(cd "$(dirname "$0")/.." && pwd)
sdk=${ANDROID_HOME:?set ANDROID_HOME to your Android SDK}
ndk=$sdk/ndk/28.2.13676358
cmake=$sdk/cmake/3.31.6/bin
src=$root/build/garden/dolphin
out=$root/build/garden/$abi
jni=$root/app/src/main/jniLibs/$abi
assets=$root/app/src/main/assets/dolphin

[ -f "$root/third_party/dolphin/CMakeLists.txt" ] || { echo "Run: git submodule update --init third_party/dolphin"; exit 1; }
[ -f "$root/third_party/mgba/CMakeLists.txt" ] || { echo "Run: git submodule update --init third_party/mgba"; exit 1; }
if [ ! -d "$root/third_party/dolphin/Externals/fmt/fmt/include" ]; then
  git -C "$root/third_party/dolphin" submodule update --init --depth 1 --jobs 4 -- $(
    git config -f "$root/third_party/dolphin/.gitmodules" --get-regexp 'path$' | awk '{print $2}' |
    grep -vE 'Externals/(Qt|mGBA|FFmpeg-bin|gtest|wil|rcheevos|cubeb|SDL|libusb|miniupnp|cpp-ipc)')
  git -C "$root/third_party/dolphin/Externals/libadrenotools" submodule update --init --depth 1
fi

# Work on a patched copy, so the submodule stays clean. Made again only when Dolphin or the patch changes.
stamp=$(git -C "$root/third_party/dolphin" rev-parse HEAD)-$(git -C "$root/third_party/mgba" rev-parse --short=12 HEAD)-$(sha1sum < "$root/garden/patches/dolphin.patch" | cut -c1-12)
if [ "$(cat "$src/.eg-stamp" 2>/dev/null)" != "$stamp" ]; then
  rm -rf "$src"; mkdir -p "$src"
  tar -C "$root/third_party/dolphin" --exclude=.git -cf - . | tar -C "$src" -xf -
  # The same mGBA that plays the Sonic Advance games.
  rm -rf "$src/Externals/mGBA/mgba"; mkdir -p "$src/Externals/mGBA/mgba"
  tar -C "$root/third_party/mgba" --exclude=.git --exclude=./cinema --exclude=./doc -cf - . | tar -C "$src/Externals/mGBA/mgba" -xf -
  patch -s -p1 -d "$src" < "$root/garden/patches/dolphin.patch"
  echo "$stamp" > "$src/.eg-stamp"
fi

"$cmake/cmake" -G Ninja -DCMAKE_MAKE_PROGRAM="$cmake/ninja" -S "$src" -B "$out" \
  -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=$abi -DANDROID_PLATFORM=android-29 \
  -DANDROID_STL=c++_static -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_PROJECT_INCLUDE="$root/garden/hook.cmake" -DDOLPHIN_WC_REVISION=3a5b3743 \
  -DENABLE_TESTS=OFF -DUSE_MGBA=ON -DENABLE_AUTOUPDATE=OFF -DENABLE_ANALYTICS=OFF -DUSE_DISCORD_PRESENCE=OFF \
  -DUSE_UPNP=OFF -DUSE_RETRO_ACHIEVEMENTS=OFF -DENABLE_LLVM=OFF -DENCODE_FRAMEDUMPS=OFF -DENABLE_CUBEB=OFF
"$cmake/ninja" -C "$out" garden

mkdir -p "$jni" "$assets"
lib=$(find "$out" -name libgarden.so -print -quit)
"$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" -o "$jni/libgarden.so" "$lib"
rm -rf "$assets/Sys"
cp -r "$src/Data/Sys" "$assets/Sys"
rm -rf "$assets/Sys/Themes" "$assets"/Sys/wiitdb-*.txt "$assets/Sys/totaldb.dsy"
ls -l "$jni/libgarden.so"
