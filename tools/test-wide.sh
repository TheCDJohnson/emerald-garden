#!/usr/bin/env bash
# Tests the 16:9 picture's drawing on this computer. Needs no game.
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
cc -O1 -g -fsanitize=address,undefined -w -DIS_LIB -DDISABLE_NUKLEAR -Ithird_party/blastem -Igenesis genesis/wide_test.c -o "$out/t"
"$out/t"
