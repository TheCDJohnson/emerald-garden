#!/usr/bin/env bash
# Builds the homebrew test ROM and the harness.
# Needs binutils-m68k-linux-gnu, gcc, and LIBRETRO_INC = a folder holding libretro.h.
# For ARM64: CC=aarch64-linux-gnu-gcc (or the NDK clang) and run on the device.
set -euo pipefail
cd "$(dirname "$0")"; mkdir -p build
m68k-linux-gnu-as -m68000 rom.s -o build/rom.o
m68k-linux-gnu-ld -Ttext=0 --oformat binary -e 0x200 build/rom.o -o build/bench.bin
${CC:-gcc} -O2 -I"$LIBRETRO_INC" bench.c -o build/bench -Wl,--no-as-needed -lm -ldl
echo "run: build/bench CORE.so build/bench.bin FRAMES 1"
