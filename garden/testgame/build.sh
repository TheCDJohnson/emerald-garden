#!/usr/bin/env bash
# Builds the stand-in disc: garden/testgame/build.sh OUT. Needs gcc-powerpc-linux-gnu and Python 3.
set -euo pipefail
out=$(realpath -m "$1"); cd "$(dirname "$0")"; t=$(mktemp -d); trap 'rm -rf "$t"' EXIT
cc=powerpc-linux-gnu-gcc
$cc -c start.s -o "$t/start.o"
$cc -c -O1 -mcpu=750 -msoft-float -ffreestanding -fno-pic -fno-builtin -fno-toplevel-reorder -mno-relocatable -fno-stack-protector -fno-asynchronous-unwind-tables -G0 game.c -o "$t/game.o"
cat > "$t/link.ld" <<'L'
SECTIONS {
  .boot 0x81200000 : { *(.boot) }
  .entry 0x80004000 : { *(.entry) *(.text*) *(.rodata*) *(.data*) *(.sdata*) }
  .bss : { *(.bss*) *(.sbss*) *(COMMON) }
  /DISCARD/ : { *(.note*) *(.comment) *(.gnu*) *(.eh_frame*) }
}
L
powerpc-linux-gnu-ld -T "$t/link.ld" -o "$t/game.elf" "$t/start.o" "$t/game.o"
powerpc-linux-gnu-objcopy -O binary -j .boot "$t/game.elf" "$t/boot.bin"
powerpc-linux-gnu-objcopy -O binary -j .entry "$t/game.elf" "$t/game.bin"
python3 - "$t" "$out" <<'P'
import struct, sys
t, out = sys.argv[1:]
boot, game = open(t + "/boot.bin", "rb").read(), open(t + "/game.bin", "rb").read()
assert len(game) <= 0x10000
disc = bytearray(0x200000)
disc[0:6] = b"GSNE8P"
disc[0x1C:0x20] = bytes.fromhex("C2339F3D")
disc[0x20:0x34] = b"EMERALD GARDEN TEST\0"
struct.pack_into(">4I", disc, 0x420, 0x30000, 0x40000, 16, 16)
struct.pack_into(">I", disc, 0x458, 1)
struct.pack_into(">3I", disc, 0x2450, 0x81200000, len(boot), 0)
disc[0x2460:0x2460 + len(boot)] = boot
disc[0x10000:0x10000 + len(game)] = game
disc[0x40000:0x4000C] = bytes.fromhex("010000000000000000000001")
open(out, "wb").write(disc)
P
ls -l "$out"
