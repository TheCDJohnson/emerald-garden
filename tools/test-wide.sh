#!/usr/bin/env bash
# Tests the drawing of the 16:9 picture and of the pictures in between for 120 fps on this computer. Needs no game.
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
echo "const void *drive_level(void) { return 0; }" > "$out/level.c"  # only Sonic CD has it
for t in smooth wide; do
  cc -O1 -g -fsanitize=address,undefined -w -DIS_LIB -DDISABLE_NUKLEAR -Ithird_party/blastem -Igenesis genesis/${t}_test.c "$out/level.c" -o "$out/$t"
  "$out/$t"
done
