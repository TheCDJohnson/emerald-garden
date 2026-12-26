# Test app (phase 0)

A small Android app that plays your own Sonic 2 on one screen and shows measurements on the other. It answers two questions
from [the spec](../docs/SPEC.md): is the emulator fast enough on each handheld, and does the app notice every enemy you defeat?
It is a measuring tool, not the start of the real app's interface.

## Use it

1. Install the APK and open **Emerald Garden test**.
2. **Choose game file**: your own Sonic 2, revision 01, as `.md`, `.gen`, `.bin` or a ZIP. The app keeps a private copy.
3. Leave **BlastEm** selected and press **Play**.
4. Play Emerald Hill Act 1. Compare the rings, lives and time on the second screen with the game, and the enemy count with what you defeat.
5. Press **Speed test**. The game pauses for a few seconds, then carries on where it was.
6. Press **Share results** and send the text back. Repeat with **ClownMDEmu**.

The results hold your device model, timings, the game's name and its SHA-1 hash. They hold nothing else from the game file.

A gamepad is needed. On an emulator or with a keyboard: arrows, Z and X to jump, Enter for Start.

## Read the numbers

- **Work per frame** is emulation plus the memory check. It has to stay under 16.7 ms.
- **Late frames** went over that limit.
- **Sound gaps** are moments the sound ran out, which you would hear as crackles.
- **Speed test** runs 600 frames flat out and says how many times faster than the real console that was.
- **Repeats** are enemies that already counted, for example after losing a life.
- **Not on the list** are objects that exploded but are not on the profile's enemy list. Those help profile the next acts.

## Build it

Needs JDK 17 or later, the Android SDK with platform 35, NDK 28.2.13676358 and CMake 3.31.6.

```
git clone --recursive <this repository>
export ANDROID_HOME=/path/to/sdk
tools/build-cores.sh                  # several minutes, once
./gradlew :testapp:testReleaseUnitTest :testapp:assembleRelease
```

The release build is signed with your own debug key, so an APK built on another computer will not install over it. Uninstall first.
For the Android emulator: `tools/build-cores.sh x86_64`, then add `-Pabis=x86_64`.

## Licenses

The app is GPLv3. It includes [BlastEm](https://github.com/libretro/blastem) (GPLv3) and
[ClownMDEmu](https://github.com/clownacy/clownmdemu-libretro) (AGPLv3), both unmodified and pinned in `third_party/`.
