# Emerald Garden (working title)

An Android app for dual-screen handhelds. Play your own 2D Sonic games on the top screen, collect animals and crystals
on the bottom screen, then take them to Sonic Adventure 2: Battle's Chao Garden.

**Status: phase 3 has begun with [Sonic 1](docs/phase3/sonic1.md) and the original [Sonic 3](docs/phase3/sonic3.md), and an optional [2.5D look](docs/phase3/stage.md). They are built and being tested on the AYN Thor. Phase 2, the [home screen, animations and chao stats](docs/phase2/screens.md) with the [garden settings](docs/phase2/garden-settings.md), and phase 1, [one complete loop](app/README.md), are built, with some parts still waiting for their test. Phase 0, the risk tests, is [done](docs/phase0/summary.md).**

| Risk test | Status |
| --- | --- |
| [Genesis core on ARM64](docs/phase0/1-genesis-core.md) | Passed on the AYN Thor |
| [Open the garden as Sonic](docs/phase0/2-garden-entry.md) | Passed on the AYN Thor |
| [Add items to Sonic's inventory](docs/phase0/3-inventory.md) | Passed on the AYN Thor |

The full plan is in [docs/SPEC.md](docs/SPEC.md).

You supply every game file. This repository contains no ROMs, disc images, extracted art, saves or download links, and
none may be committed. Copy `local.properties.example` to `local.properties` and point it at your own files.

Unofficial fan project, not affiliated with SEGA. Licensed under GPLv3, see [LICENSE](LICENSE).

Based on [PokeDaisy](https://gitlab.com/pokedaisy/pokedaisy) by Lidor Itzhari: the Dolphin module and the second-screen handling.
