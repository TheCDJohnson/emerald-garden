#!/usr/bin/env bash
# Builds Emerald Garden for Windows (x86-64) on Linux, into build/windows/Emerald Garden and a ZIP of it.
# The first build takes about half an hour on four cores and downloads about 300 MB: a compiler for Windows (llvm-mingw), a
# Java runtime for Windows (Temurin), and miniaudio. Later ones build only what changed.
# Needs Java 21 with jlink, ANDROID_HOME (Gradle builds the menus beside the Android app), CMake, Ninja, make, Python 3, patch, zip, unzip and curl.
#   tools/build-windows.sh [core|menus]    everything, or without Dolphin and the cores ("menus")
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD; b=$root/build/windows; out=$b/lib; native=$root/desktop/native; get=$b/get
mkdir -p "$b" "$out" "$get"; jobs=$(nproc)

fetch() { # address, SHA-256, file
  [ -f "$3" ] || { curl -fsSL --retry 3 -o "$3.part" "$1"; echo "$2  $3.part" | sha256sum -c --quiet; mv "$3.part" "$3"; }
}
fetch https://github.com/mstorsjo/llvm-mingw/releases/download/20261215/llvm-mingw-20261215-ucrt-ubuntu-22.04-x86_64.tar.xz 7f4e94c4c3a22644d55d161c15c3c0cb4aae2373a83af87e460bb8c0af7058be "$get/mingw.tar.xz"
fetch https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.12%2B8/OpenJDK21U-jdk_x64_windows_hotspot_21.0.12_8.zip 9ba963ee2371874a74185d18bc7bb2ab9407df7683300855ed7606e0662321d0 "$get/jdk.zip"
fetch https://raw.githubusercontent.com/mackron/miniaudio/0.11.26/miniaudio.h 6b376c7fbb1352ba1e0e432ab66069b335ea9405e45cb6c30b97ef0f3c9c3e0e "$get/miniaudio.h"
fetch https://raw.githubusercontent.com/mackron/miniaudio/0.11.26/extras/stb_vorbis.c 4c7cb2ff1f7011e9d67950446b7eb9ca044f2e464d76bfbb0b84dd2e23e65636 "$get/stb_vorbis.c"
[ -d "$b/mingw" ] || { mkdir "$b/mingw.new"; tar -xf "$get/mingw.tar.xz" --strip-components=1 -C "$b/mingw.new"; mv "$b/mingw.new" "$b/mingw"; }
[ -d "$b/jdk" ] || { mkdir "$b/jdk.new"; unzip -q "$get/jdk.zip" -d "$b/jdk.new"; mv "$b"/jdk.new/* "$b/jdk"; rmdir "$b/jdk.new"; }
export PATH=$b/mingw/bin:$PATH EG_MINGW=$b/mingw
cc=x86_64-w64-mingw32-clang; jni=("$b/jdk/include" "$b/jdk/include/win32")

if [ "${1:-}" != menus ]; then
  # ---- BlastEm. It builds inside its own folder, so work on a copy, made again when a source changes ----
  s=$b/blastem; stamp=$(cat genesis/*.{c,h,patch} | sha1sum)-$(git -C third_party/blastem rev-parse HEAD)
  if [ "$(cat "$s/.eg-stamp" 2>/dev/null)" != "$stamp" ]; then
    rm -rf "${s:?}"; mkdir "$s"; tar -C third_party/blastem --exclude=.git -cf - . | tar -C "$s" -xf -
    patch -s -p1 -d "$s" < genesis/blastem.patch; cp genesis/{wide,smooth,drive}.{c,h} "$s/"
    # Its makefile leaves two files out of this mix of options, so its own linking fails. We link it below.
    make -C "$s" -j"$jobs" -f Makefile.libretro MSYSTEM=MINGW64 CC=$cc AR=llvm-ar ABI=x86_64 NEW_CORE=1 NOLTO=1 > "$b/blastem.log" 2>&1 || true
    for f in gen_x86 backend_x86; do $cc -O2 -std=gnu99 -w -DX86_64 -m64 -DNEW_CORE -DNEW_Z80 -DIS_LIB -DDISABLE_NUKLEAR -c -o "$s/obj/release/lib/$f.o" "$s/$f.c"; done
    { echo EXPORTS; llvm-nm $(find "$s/obj/release/lib" -name '*.o') 2>/dev/null | awk '$2=="T" && $3 ~ /^(retro|wide|smooth|layers|drive)_/ {print $3}' | sort -u; } > "$s/core.def"
    $cc -shared -static -o "$b/blastem.dll" $(find "$s/obj/release/lib" -name '*.o') "$s/core.def" -lm -lws2_32 -lole32 -lshell32 -luuid || { tail -20 "$b/blastem.log" >&2; exit 1; }
    llvm-strip -o "$out/libblastem_core.so" "$b/blastem.dll"; echo "$stamp" > "$s/.eg-stamp"
  fi

  # ---- mGBA with the files in gba/ ----
  off=(ENABLE_SCRIPTING ENABLE_DEBUGGERS ENABLE_GDB_STUB USE_FFMPEG USE_ZLIB USE_MINIZIP USE_PNG USE_LIBZIP USE_SQLITE3 USE_ELF USE_LUA USE_JSON_C USE_FREETYPE USE_LZMA USE_EDITLINE USE_EPOXY USE_DISCORD_RPC BUILD_GL BUILD_GLES2 BUILD_GLES3 BUILD_SHARED M_CORE_GB)
  off=("${off[@]/#/-D}"); off=("${off[@]/%/=OFF}")
  cmake -G Ninja -S third_party/mgba -B "$b/mgba" -DCMAKE_TOOLCHAIN_FILE="$native/windows/toolchain.cmake" -DCMAKE_BUILD_TYPE=Release -DLIBMGBA_ONLY=ON -DBUILD_STATIC=ON -DM_CORE_GBA=ON "${off[@]}" > "$b/mgba.log" 2>&1 || { tail -30 "$b/mgba.log" >&2; exit 1; }
  ninja -C "$b/mgba" >> "$b/mgba.log" 2>&1 || { tail -30 "$b/mgba.log" >&2; exit 1; }
  read -ra with <<<"$(grep -m1 'DEFINES = .*M_CORE_GBA' "$b/mgba/build.ninja" | sed 's/.*DEFINES = //')"
  gba=(-O3 -Wall -Wextra -Wno-unused-parameter -Wno-sign-compare "${with[@]}" -shared -static -Ithird_party/mgba/include -I"$b/mgba/include" -Ithird_party/mgba/src -Ithird_party/blastem)
  libs=("$b/mgba/libmgba.a" -lws2_32 -lshlwapi -lole32 -lshell32 -luuid -lpthread)
  $cc "${gba[@]}" -Wl,--export-all-symbols gba/advance.c gba/picture.c "${libs[@]}" -o "$b/advance.dll"
  llvm-strip -o "$out/libadvance_core.so" "$b/advance.dll"

  # ---- Our own libraries ----
  own=(-O2 -Wall -Wextra -Wno-unused-parameter -Wno-missing-field-initializers -DEG_DESKTOP -D_WIN32_WINNT=0x0A00 "-I$native/include" "-I$native/windows" "-I$get" "${jni[@]/#/-I}" -Ithird_party/blastem -shared -static -Wl,--exclude-all-symbols)
  $cc "${own[@]}" -o "$out/frontend.dll" app/src/main/cpp/{frontend,stage}.c "$native"/{gl,aaudio}.c -lole32 -lpthread
  $cc "${own[@]}" -w -o "$out/sound.dll" "$native/sound.c" -lole32 -luser32
  $cc "${own[@]}" "${gba[@]}" -o "$out/tiny.dll" gba/tiny.c gba/tiny_garden.c gba/tiny_view.c "${libs[@]}"

  # ---- Dolphin ----
  [ -f third_party/dolphin/Externals/fmt/fmt/CMakeLists.txt ] || { echo "Run tools/build-garden.sh first, or fetch the submodules of Dolphin." >&2; exit 1; }
  for m in wil cpp-ipc; do git -C third_party/dolphin submodule update --init --depth 1 -- $(git config -f third_party/dolphin/.gitmodules --get-regexp 'path$' | awk '{print $2}' | grep "/$m"); done
  s=$b/dolphin; stamp=$(git -C third_party/dolphin rev-parse HEAD)-$(git -C third_party/mgba rev-parse HEAD)-$(cat garden/patches/{dolphin,windows}.patch | sha1sum)
  if [ "$(cat "$s/.eg-stamp" 2>/dev/null)" != "$stamp" ]; then
    rm -rf "${s:?}"; mkdir "$s"; tar -C third_party/dolphin --exclude=.git -cf - . | tar -C "$s" -xf -
    rm -rf "$s/Externals/mGBA/mgba"; mkdir -p "$s/Externals/mGBA/mgba"
    tar -C third_party/mgba --exclude=.git --exclude=./cinema --exclude=./doc -cf - . | tar -C "$s/Externals/mGBA/mgba" -xf -
    for p in dolphin windows; do patch -s --binary -p1 -d "$s" < garden/patches/$p.patch; done
    echo "$stamp" > "$s/.eg-stamp"
  fi
  PKG_CONFIG_LIBDIR=/nonexistent cmake -G Ninja -S "$s" -B "$b/garden" -DCMAKE_TOOLCHAIN_FILE="$native/windows/toolchain.cmake" -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_PROJECT_INCLUDE="$root/garden/hook.cmake" -DEG_NATIVE="$get" "-DEG_JNI=${jni[0]};${jni[1]}" -DDOLPHIN_WC_REVISION=3a5b3743 \
    -DENABLE_TESTS=OFF -DUSE_MGBA=ON -DENABLE_AUTOUPDATE=OFF -DENABLE_ANALYTICS=OFF -DUSE_DISCORD_PRESENCE=OFF -DUSE_UPNP=OFF -DUSE_RETRO_ACHIEVEMENTS=OFF \
    -DENABLE_LLVM=OFF -DENCODE_FRAMEDUMPS=OFF -DENABLE_CUBEB=OFF -DENABLE_SDL=OFF -DENABLE_QT=OFF -DENABLE_NOGUI=OFF -DENABLE_CLI_TOOL=OFF -DENABLE_VULKAN=OFF -DUSE_SYSTEM_LIBS=OFF > "$b/garden.log" 2>&1 || { tail -30 "$b/garden.log" >&2; exit 1; }
  ninja -C "$b/garden" garden
  llvm-strip -o "$out/garden.dll" "$b/garden/Binaries/libgarden.dll"
fi

# ---- The menus, the runtime and the program that starts them ----
./gradlew ${GRADLE_ARGS:-} --console=plain -q :desktop:jars :desktop:data
[ -d "$b/runtime" ] || jlink --module-path "$b/jdk/jmods" --add-modules java.base,java.xml,jdk.unsupported,jdk.crypto.ec --strip-debug --no-man-pages --no-header-files --compress zip-6 --output "$b/runtime"
version=$(cat desktop/build/data/version.txt); numbers=$(echo "$version.0.0.0" | cut -d. -f1-4 | tr . ,)
x86_64-w64-mingw32-windres -I "$native" -DEG_NUMBERS="$numbers" "-DEG_VERSION=\\\"$version\\\"" "$native/start.rc" "$b/start.o"
$cc -O2 -Wall -mwindows -static "${jni[@]/#/-I}" -Wl,--stack,8388608 -o "$b/start.exe" "$native/start.c" "$b/start.o" -lole32 -luuid -lshell32

d="$b/Emerald Garden"; rm -rf "${d:?}"; mkdir -p "$d/app" "$d/lib"
cp "$b/start.exe" "$d/Emerald Garden.exe"
cp -r desktop/build/data "$d/data"; cp -r "$b/runtime" "$d/runtime"; cp "$out"/* "$d/lib/"
for j in desktop/build/jars/*.jar; do case $j in
  *windows*) unzip -qojn "$j" '*.dll' '*.dat' -d "$d/lib" 2>/dev/null || [ $? = 11 ];; # libraries, some without a .dat
  *linux*) ;;
  *) cp "$j" "$d/app/";;
esac; done
cp LICENSE NOTICE.md "$d/"; cp desktop/READ-ME-FIRST.txt "$d/Read me first.txt"; sed -i 's/$/\r/' "$d/Read me first.txt"
want=(frontend.dll sound.dll tiny.dll garden.dll libblastem_core.so libadvance_core.so skija.dll icudtl.dat glfw.dll lwjgl.dll lwjgl_nfd.dll lwjgl_opengl.dll)
for f in "${want[@]}"; do [ -f "$d/lib/$f" ] || { echo "missing: $f" >&2; exit 1; }; done
zip=$root/emerald-garden-$version-windows.zip; rm -f "$zip"; (cd "$b" && zip -qr9 "$zip" "Emerald Garden"); ls -l "$zip"
