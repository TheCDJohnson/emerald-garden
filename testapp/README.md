# Test app (phase 0)

A small Android app with two tests for [the spec](../docs/SPEC.md):

- **Chao Garden:** can the app start your own SA2B in Dolphin and take Sonic straight to the garden, at full speed?
- **Sonic 2:** is BlastEm fast enough, and does the app notice every enemy you defeat?

It is a measuring tool, not the start of the real app's interface. A gamepad is needed.

## Chao Garden test

1. **Choose disc file**: your own USA GameCube copy. It is read where it is, not copied.
2. **Choose save files**: in the file picker open Dolphin Emulator, then GC, USA, Card A, and select every SONIC2B file. A `.raw` memory card also works.
   The app copies them and only ever writes to its copies.
3. Press **Open the garden**. A loading screen shows until Sonic is in the garden.
4. Look around for a minute. Check that it runs at normal speed.
5. Press **Save and quit** on the second screen. The app closes by itself once the game has saved.
6. Open it again and leave through the teleporter and the lobby instead. The app should close there too, without showing the game's menu.
7. Turn on **Bring a rabbit and a green drive** and open it again. Both should drop at Sonic's feet.
8. **Share last results** on the start screen.

If the picture is wrong or slow, try **OpenGL** under Graphics.

## Sonic 2 test

1. **Choose game file**: your own Sonic 2, revision 00 or 01, as `.md`, `.gen`, `.bin` or a ZIP. The app keeps a private copy.
2. Press **Play Sonic 2** and play Emerald Hill Act 1. Compare the rings, lives and time on the second screen with the game, and the enemy count with what you defeat.
3. Press **Speed test**. The game pauses for a few seconds, then carries on where it was.
4. **Share results**.

The results hold your device model, timings, the game's name and, for Sonic 2, its SHA-1 hash. They hold no game data.

## Read the Sonic 2 numbers

- **Work per frame** is emulation plus the memory check. It has to stay under 16.7 ms.
- **Late frames** went over that limit.
- **Sound gaps** are moments the sound ran out, which you would hear as crackles.
- **Speed test** runs 600 frames flat out and says how many times faster than the real console that was.
- **Repeats** are enemies that already counted, for example after losing a life.
- **Not on the list** are objects that exploded but are not on the profile's enemy list. Those help profile the next acts.

## Build it

Needs JDK 17 or later, the Android SDK with platform 35, NDK 28.2.13676358 and CMake 3.31.6.

```
git clone <this repository>
git submodule update --init
export ANDROID_HOME=/path/to/sdk
tools/build-blastem.sh                # about 20 minutes, once
tools/build-garden.sh                 # about 30 minutes, once
./gradlew :testapp:testReleaseUnitTest :testapp:assembleRelease
```

The release build is signed with your own debug key, so an APK built on another computer will not install over it. Uninstall first.
For the Android emulator: run both scripts with `x86_64`, then add `-Pabis=x86_64`.

`garden/testgame/build.sh out.iso` makes a small stand-in disc with SA2B's menu and memory layout and none of its code, to test the garden without the game.

## Licenses

The app is GPLv3. It includes [BlastEm](https://github.com/libretro/blastem) (GPLv3) and [Dolphin](https://github.com/dolphin-emu/dolphin)
(GPLv2 or later), pinned in `third_party/`. `garden/patches/dolphin.patch` holds the changes to Dolphin. The garden module is
based on PokeDaisy by Lidor Itzhari (GPLv3).
