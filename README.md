# Emerald Garden

An Android app for dual-screen handhelds. Play your own 2D Sonic games on the top screen, collect animals and crystals
on the bottom screen, then take them to Sonic Adventure 2: Battle's Chao Garden.

**Beta.** Made for and tested on the AYN Thor. Other devices with two screens may work, but are not tested yet.

## What you need

- An Android handheld with two screens and Android 10 or later
- Your own copy of at least one of these Mega Drive / Genesis games: Sonic 1, Sonic 2, or the original Sonic 3 (not Sonic 3 & Knuckles)
- Your own USA GameCube copy of Sonic Adventure 2: Battle, for the Chao Garden

## Get started

1. Install the APK. Get it only from the places CD's Retro Corner links to.
2. Open the app and add your game files. The app tells you if a file is not the right version.
3. Press **Random level**. Every enemy drops something, and everything you keep goes to your Chao Garden after the level.

The app makes the garden's save by itself, and never writes to your own save files. More in [how to play](app/README.md).

Something wrong? Use **Report a bug** under Files and settings, or ask on [Discord](https://discord.gg/64fM2rACRE).

## For developers

[How to build it](app/README.md#build-it), and the [full plan](docs/SPEC.md) with notes on how each part works in [docs](docs).

You supply every game file. This repository contains no ROMs, disc images, extracted art, saves or download links, and
none may be committed. Copy `local.properties.example` to `local.properties` and point it at your own files.

Unofficial fan project, not affiliated with SEGA. Licensed under GPLv3, see [LICENSE](LICENSE).

**Making your own version?** You are welcome to, under its own name and logo and with credit. [NOTICE.md](NOTICE.md) has the terms.

Based on [PokeDaisy](https://gitlab.com/pokedaisy/pokedaisy) by Lidor Itzhari: the Dolphin module and the second-screen handling.
