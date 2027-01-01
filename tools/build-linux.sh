#!/usr/bin/env bash
# Builds Emerald Garden for Linux (x86-64), the Steam Deck included, into build/linux/Emerald Garden and a .tar.gz of it.
# The first build takes about half an hour on four cores and downloads a Java runtime (Temurin) and miniaudio. Later ones build only what changed.
# What comes out needs the glibc of this computer or a newer one. Made on Ubuntu 24.04 (2.39), which SteamOS 3.7 is past.
# Needs GCC 13, ANDROID_HOME and Java 21 (Gradle builds the menus beside the Android app), CMake, Ninja, make, Python 3, patch and curl.
#   tools/build-linux.sh [menus]    everything, or without Dolphin and the cores ("menus")
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD; b=$root/build/linux; out=$b/lib; native=$root/desktop/native; get=$b/get
mkdir -p "$b" "$out" "$get"; jobs=$(nproc)

fetch() { # address, SHA-256, file
  [ -f "$3" ] || { curl -fsSL --retry 3 -o "$3.part" "$1"; echo "$2  $3.part" | sha256sum -c --quiet; mv "$3.part" "$3"; }
}
fetch https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.12%2B8/OpenJDK21U-jdk_x64_linux_hotspot_21.0.12_8.tar.gz e4446ff06a276155697597cc0f1b15da004ff083f4964a35271ecee567177370 "$get/jdk.tar.gz"
fetch https://raw.githubusercontent.com/mackron/miniaudio/0.11.26/miniaudio.h 6b376c7fbb1352ba1e0e432ab66069b335ea9405e45cb6c30b97ef0f3c9c3e0e "$get/miniaudio.h"
fetch https://raw.githubusercontent.com/mackron/miniaudio/0.11.26/extras/stb_vorbis.c 4c7cb2ff1f7011e9d67950446b7eb9ca044f2e464d76bfbb0b84dd2e23e65636 "$get/stb_vorbis.c"
[ -d "$b/jdk" ] || { mkdir "$b/jdk.new"; tar -xf "$get/jdk.tar.gz" --strip-components=1 -C "$b/jdk.new"; mv "$b/jdk.new" "$b/jdk"; }
jni=("$b/jdk/include" "$b/jdk/include/linux")

if [ "${1:-}" != menus ]; then
  # ---- BlastEm. It builds inside its own folder, so work on a copy, made again when a source changes ----
  s=$b/blastem; stamp=$(cat genesis/*.{c,h,patch} | sha1sum)-$(git -C third_party/blastem rev-parse HEAD)
  if [ "$(cat "$s/.eg-stamp" 2>/dev/null)" != "$stamp" ]; then
    rm -rf "${s:?}"; mkdir "$s"; tar -C third_party/blastem --exclude=.git -cf - . | tar -C "$s" -xf -
    patch -s -p1 -d "$s" < genesis/blastem.patch; cp genesis/{wide,smooth,drive}.{c,h} "$s/"
    echo '{ global: retro_*; wide_*; smooth_*; layers_*; drive_*; local: *; };' > "$s/eg.map"
    # Its makefile leaves two files out of this mix of options, so its own linking can fail. We link it below.
    make -C "$s" -j"$jobs" -f Makefile.libretro platform=unix ABI=x86_64 NEW_CORE=1 NOLTO=1 > "$b/blastem.log" 2>&1 || true
    for f in gen_x86 backend_x86; do gcc -O2 -fPIC -std=gnu99 -w -DX86_64 -m64 -DNEW_CORE -DNEW_Z80 -DIS_LIB -DDISABLE_NUKLEAR -c -o "$s/obj/release/lib/$f.o" "$s/$f.c"; done
    gcc -shared -s -o "$out/libblastem_core.so" $(find "$s/obj/release/lib" -name '*.o') -lm -Wl,-z,defs,--version-script="$s/eg.map" || { tail -20 "$b/blastem.log" >&2; exit 1; }
    echo "$stamp" > "$s/.eg-stamp"
  fi

  # ---- mGBA with the files in gba/ ----
  off=(ENABLE_SCRIPTING ENABLE_DEBUGGERS ENABLE_GDB_STUB USE_FFMPEG USE_ZLIB USE_MINIZIP USE_PNG USE_LIBZIP USE_SQLITE3 USE_ELF USE_LUA USE_JSON_C USE_FREETYPE USE_LZMA USE_EDITLINE USE_EPOXY USE_DISCORD_RPC BUILD_GL BUILD_GLES2 BUILD_GLES3 BUILD_SHARED M_CORE_GB)
  off=("${off[@]/#/-D}"); off=("${off[@]/%/=OFF}")
  cmake -G Ninja -S third_party/mgba -B "$b/mgba" -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DLIBMGBA_ONLY=ON -DBUILD_STATIC=ON -DBUILD_LTO=OFF -DM_CORE_GBA=ON "${off[@]}" > "$b/mgba.log" 2>&1 || { tail -30 "$b/mgba.log" >&2; exit 1; }
  ninja -C "$b/mgba" >> "$b/mgba.log" 2>&1 || { tail -30 "$b/mgba.log" >&2; exit 1; }
  read -ra with <<<"$(grep -m1 'DEFINES = .*M_CORE_GBA' "$b/mgba/build.ninja" | sed 's/.*DEFINES = //')"
  gba=(-O3 -Wall -Wextra -Wno-unused-parameter -Wno-sign-compare "${with[@]}" -fPIC -shared -s -Ithird_party/mgba/include -I"$b/mgba/include" -Ithird_party/mgba/src -Ithird_party/blastem)
  gcc "${gba[@]}" gba/advance.c gba/picture.c "$b/mgba/libmgba.a" -lm -lpthread -Wl,-z,defs,--version-script=gba/exports.txt -o "$out/libadvance_core.so"

  # ---- Our own libraries ----
  own=(-O2 -Wall -Wextra -Wno-unused-parameter -Wno-missing-field-initializers -DEG_DESKTOP "-I$native/include" "-I$get" "${jni[@]/#/-I}" -Ithird_party/blastem -fPIC -shared -s -fvisibility=hidden -Wl,-z,defs,--exclude-libs,ALL)
  gcc "${own[@]}" -o "$out/libfrontend.so" app/src/main/cpp/{frontend,stage}.c "$native"/{gl,aaudio}.c -ldl -lpthread -lm
  gcc "${own[@]}" -w -o "$out/libsound.so" "$native/sound.c" -ldl -lpthread -lm
  gcc "${own[@]}" "${gba[@]}" -o "$out/libtiny.so" gba/tiny.c gba/tiny_garden.c gba/tiny_view.c "$b/mgba/libmgba.a" -lm -lpthread

  # ---- Dolphin ----
  [ -f third_party/dolphin/Externals/fmt/fmt/CMakeLists.txt ] || { echo "Run tools/build-garden.sh first, or fetch the submodules of Dolphin." >&2; exit 1; }
  s=$b/dolphin; stamp=$(git -C third_party/dolphin rev-parse HEAD)-$(git -C third_party/mgba rev-parse HEAD)-$(cat garden/patches/*.patch | sha1sum)
  if [ "$(cat "$s/.eg-stamp" 2>/dev/null)" != "$stamp" ]; then
    rm -rf "${s:?}"; mkdir "$s"; tar -C third_party/dolphin --exclude=.git -cf - . | tar -C "$s" -xf -
    rm -rf "$s/Externals/mGBA/mgba"; mkdir -p "$s/Externals/mGBA/mgba"
    tar -C third_party/mgba --exclude=.git --exclude=./cinema --exclude=./doc -cf - . | tar -C "$s/Externals/mGBA/mgba" -xf -
    for p in dolphin windows linux; do patch -s --binary -p1 -d "$s" < garden/patches/$p.patch; done # "windows" is for any computer
    echo "$stamp" > "$s/.eg-stamp"
  fi
  PKG_CONFIG_LIBDIR=/nonexistent cmake -G Ninja -S "$s" -B "$b/garden" -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
    -DCMAKE_PROJECT_INCLUDE="$root/garden/hook.cmake" -DEG_NATIVE="$get" "-DEG_JNI=${jni[0]};${jni[1]}" -DDOLPHIN_WC_REVISION=3a5b3743 \
    -DENABLE_TESTS=OFF -DUSE_MGBA=ON -DENABLE_AUTOUPDATE=OFF -DENABLE_ANALYTICS=OFF -DUSE_DISCORD_PRESENCE=OFF -DUSE_UPNP=OFF -DUSE_RETRO_ACHIEVEMENTS=OFF \
    -DENABLE_X11=OFF -DENABLE_EGL=OFF -DENABLE_ALSA=OFF -DENABLE_PULSEAUDIO=OFF -DENABLE_EVDEV=OFF -DENABLE_HWDB=OFF -DENABLE_BLUEZ=OFF -DENABLE_LTO=OFF \
    -DENABLE_LLVM=OFF -DENCODE_FRAMEDUMPS=OFF -DENABLE_CUBEB=OFF -DENABLE_SDL=OFF -DENABLE_QT=OFF -DENABLE_NOGUI=OFF -DENABLE_CLI_TOOL=OFF -DENABLE_VULKAN=OFF -DUSE_SYSTEM_LIBS=OFF > "$b/garden.log" 2>&1 || { tail -30 "$b/garden.log" >&2; exit 1; }
  ninja -C "$b/garden" garden
  strip -o "$out/libgarden.so" "$(find "$b/garden" -name libgarden.so | head -1)"
fi

# ---- The menus, the runtime and the program that starts them ----
./gradlew ${GRADLE_ARGS:-} --console=plain -q :desktop:jars :desktop:data
[ -d "$b/runtime" ] || "$b/jdk/bin/jlink" --add-modules java.base,java.xml,jdk.unsupported,jdk.crypto.ec --strip-java-debug-attributes --no-man-pages --no-header-files --compress zip-6 --output "$b/runtime"
version=$(cat desktop/build/data/version.txt)
d="$b/Emerald Garden"; rm -rf "${d:?}"; mkdir -p "$d/app" "$d/lib"
gcc -O2 -Wall -D_GNU_SOURCE -s -o "$d/emerald-garden" "$native/linux/start.c"
cp -r desktop/build/data "$d/data"; cp -r "$b/runtime" "$d/runtime"; cp "$out"/* "$d/lib/"
for j in desktop/build/jars/*.jar; do case $j in
  *linux*) unzip -qoj "$j" '*.so' -x '*lwjgl_nfd.so' -d "$d/lib" 2>/dev/null || [ $? = 11 ];;
  *windows*) ;;
  *) cp "$j" "$d/app/";;
esac; done
cp LICENSE NOTICE.md "$d/"; cp desktop/READ-ME-FIRST-LINUX.txt "$d/Read me first.txt"; cp desktop/native/linux/{icon.png,add-to-menu.sh} "$d/"
python3 - "$d/data/assets/licenses/index.json" <<'E' # what only the Windows version has
import json, sys
l = [o for o in json.load(open(sys.argv[1])) if o["name"] not in ("MinGW-w64", "WIL")]
json.dump(l, open(sys.argv[1], "w"))
E
want=(libfrontend.so libsound.so libtiny.so libgarden.so libblastem_core.so libadvance_core.so libskija.so libglfw.so liblwjgl.so liblwjgl_nfd_portal.so liblwjgl_opengl.so)
for f in "${want[@]}"; do [ -f "$d/lib/$f" ] || { echo "missing: $f" >&2; exit 1; }; done
tar=$root/emerald-garden-$version-linux.tar.gz; rm -f "$tar"; tar -C "$b" --owner=0 --group=0 -czf "$tar" "Emerald Garden"; ls -l "$tar"
