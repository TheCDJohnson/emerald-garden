#!/usr/bin/env bash
# Fails when a class in a finished APK lacks a method it should have, which crashes only on a device. Usage: tools/check-apk.sh app.apk
set -euo pipefail
: "${ANDROID_HOME:?set ANDROID_HOME}"
dexdump=$(ls "$ANDROID_HOME"/build-tools/*/dexdump | tail -1)
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
unzip -q "$1" 'classes*.dex' -d "$out"
python3 -I "$(dirname "$0")/missing_methods.py" "$dexdump" "$out"
