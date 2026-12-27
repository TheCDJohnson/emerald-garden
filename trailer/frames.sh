#!/bin/bash
# Draws the app's screens for the trailer into app/build/trailer. Extra words go to gradle.
cd "$(dirname "$0")/.." || exit 1
T=app/src/test/kotlin/app/emeraldgarden/TrailerFrames.kt
cp trailer/TrailerFrames.kt $T; trap 'rm -f $T' EXIT
./gradlew "$@" --console=plain :app:testReleaseUnitTest --tests '*TrailerFrames*' -i
