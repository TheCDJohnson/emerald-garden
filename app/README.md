# The app

One loop of [the spec](../docs/SPEC.md): play a Sonic act, watch what drops on the second screen, take it to the Chao Garden, go on to
the next act. Tested on the AYN Thor, Retroid Pocket Duo and Anbernic RG DDS, and with one screen on the Retroid Pocket Nova and AYN Odin 3 Portal. Uses the handheld's own controls.

## Set up

1. **Game file**: your own Sonic 1 (revision 00), Sonic 2 (revision 00, 01 or 02, also the ones from Virtual Console, Sonic Classics and Sonic Classic Collection), the original Sonic 3, Sonic & Knuckles (also with Sonic 1, 2 or 3 on it, and the file with all of them from the Virtual Console), or several of them, as `.md`, `.gen`, `.bin` or a ZIP. Also Sonic CD (USA), as a `.chd`, without a BIOS, and Sonic Advance 1, 2 and 3 (USA, unchanged), as `.gba` or in a ZIP. The app keeps a private copy of each.
2. **Disc file**: your own USA GameCube copy of SA2B. It is read where it is, not copied.
3. **Save files** (optional, without them the app makes a new save): in the file picker open Dolphin Emulator, then GC, USA, Card A, and select every SONIC2B file. A `.raw` memory card also works.
   The app copies them and only ever writes to its copies.

## Play

- The home screen has **Random level**, **Level select**, **Chao Garden** and **Tiny Chao Garden** (with Sonic Advance). Your files are under **Settings**.
- The first level ever is Green Hill Act 1, or Emerald Hill Act 1 without Sonic 1. After that, random levels are a knockout: each one you clear is off the list,
  and none comes back until you have done them all. The level select marks them with a ✓.
- **Level select** shows a card for each game. Choose a gray one to add your copy, or a colored one to see its levels. **Play in order** goes through the whole game from where you left off. The levels you have cleared can be played again, the others are greyed out. Death Egg has only bosses, so it
  never comes up at random and opens once Wing Fortress is cleared.
- Acts with a boss end when you beat it.
- **Reroll** on the second screen swaps the level for another one. Once you have played for 10 seconds or hold new items, it asks for a second tap.
- Every enemy drops an item. 1 in 20 animals is a rare one, which sparkles. Tap one to lock it. When all 10 slots are full, a new drop replaces the last item that is not locked, marked in orange.
- Items with a solid outline are safe. Items with a dashed outline are lost if Sonic dies.
- With one screen, your items lie in a bar along the bottom of the level. **Options** in the bottom right corner of the game opens what the second screen would show, and so do Select and Back on the device. With two screens, Select turns the second one to the options. A level waits meanwhile; the garden goes on. The D-pad or the stick moves through the menu, A chooses and locks items, and B goes back. **Resume**, Select, or B on its first page closes it.
- On one screen, picking up a chao brings two cards over the game: its stats at the left, in place of the game's own box, and its life at the right.
- Tell the app which controller you have: Settings > Input > **Xbox or Nintendo buttons**. If the wrong button lights up there, tap **Learn buttons**. The setup guide has it too.
- **Drops for your chao** under Settings > General makes most enemies drop what raises one trait: swim, fly, run or power.
- With two screens, the D-pad moves through the bottom screen in the Chao Garden. A chooses and B goes back there. Move the left stick, and A and B are for Sonic again.
- **Touch controls** puts buttons on the game: a D-pad and Jump in a level, a stick, A, B, X, Y and the camera (drag on a free place) in the garden. It is off at first. Switch it in the setup guide, under Settings, or in the options of a level or the garden.
- **Cheats** on the second screen holds **Invincible Sonic**.
- After the score is counted, the app goes to the garden in 10 seconds. Press A to go at once or B for the next level.
- The **Special items** machine on that page gives one prize per cleared act: usually fruit, sometimes a seed, a hat or a chao egg. After a boss, eggs come up 5 times as often.
  It comes along on your next garden visit.
- Every cleared act gives an emblem. The top right corner counts them next to a chao head, up to 250, and your rings, up to 99,999.
- The rings you hold when you clear an act join your ring total in SA2B, to spend at the black market.
- The picture takes the shape that fits the screen it is on, 16:9 or 4:3. **Aspect ratio** under Settings can hold it to one of them. **Frame rate** is next to it: 120 from the start, or 60. The **2.5D graphics** are on too, and can be turned off there. **Menu music** is there too.
- You arrive in the Chao World lobby and pick a garden. Your items drop in the first one you enter. Your rings are there at once.
- In the garden the right stick turns and tilts the camera around Sonic. L and R still turn it too.
- The second screen shows the stats of the chao Sonic holds, and the arrows turn to the others. While he holds one, **Name** gives it a new name.
- In the garden, Settings has **Top screen** (or **Garden UI**): the app's own windows, the ones of the GameCube game, or none. **Chao settings** can take the animal parts off a chao without any change of its stats.
- In Chao World, **Save and quit** saves and goes to the home screen. The teleporter saves too.

The app looks for a new version on GitHub each time it starts, and asks before it downloads or installs anything. **Check for updates** is on the
About page of the settings. This is the only thing the app uses the internet for.

**Share level results** and **Share garden results** under Settings, Help give a text with your device model, timings, events and the game's
name and SHA-1 hash. It holds no game data.

How it works: [levels](../docs/phase1/levels.md), [16:9](../docs/phase1/wide.md), [screens and chao stats](../docs/phase2/screens.md), [garden items](../docs/phase0/3-inventory.md).

## Build it

Needs JDK 17 or later, the Android SDK with platform 35, NDK 28.2.13676358 and CMake 3.31.6.

```
git clone <this repository>
git submodule update --init
export ANDROID_HOME=/path/to/sdk
tools/build-blastem.sh                # about 20 minutes, once
tools/build-advance.sh                # the core for the Sonic Advance games
tools/build-garden.sh                 # about 30 minutes, once
./gradlew :haul:test :app:testReleaseUnitTest :app:assembleRelease
```

The app's id is `app.emeraldgarden`. The official build is signed with a key that is not in this repository: `signing.properties` with `file`, `password` and
`alias`, in `~/.emerald-garden` or wherever `EMERALD_GARDEN_SIGNING` points. Without it the build uses your own debug key, and an APK signed with another key
will not install over it. Make a backup under Settings, uninstall, and restore it.

Up to 0.36 the id was `app.emeraldgarden.phase0`. `-PoldId` builds the app with that id and the debug key, so that players can back up from it.
For the Android emulator: run both scripts with `x86_64`, then add `-Pabis=x86_64`.

`tools/test-wide.sh` tests the drawing of the 16:9 picture and of the pictures for 120 fps on made-up levels. `tools/check-apk.sh` checks a finished APK.

`garden/testgame/build.sh out.iso` makes a small stand-in disc with SA2B's menu and memory layout and none of its code, to test the garden without the game.

## Licenses

The app is GPLv3. It includes [BlastEm](https://github.com/libretro/blastem) (GPLv3), [mGBA](https://github.com/mgba-emu/mgba) (MPL 2.0) and [Dolphin](https://github.com/dolphin-emu/dolphin)
(GPLv2 or later), pinned in `third_party/`. `garden/patches/dolphin.patch` holds the changes to Dolphin, `genesis/` those to BlastEm, and `gba/` the core around mGBA, which itself is unchanged. The garden module is
based on PokeDaisy by Lidor Itzhari (GPLv3).
