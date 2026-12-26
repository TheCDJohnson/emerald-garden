# Emerald Garden (working title)

An Android app for dual-screen handhelds. Play your own 2D Sonic games on the top screen, collect animals and crystals
on the bottom screen, then take them to Sonic Adventure 2: Battle's Chao Garden.

**Status: phase 0, risk tests. There is a [test app](testapp/README.md) for measuring handhelds, not the real app yet.**

| Risk test | Status |
| --- | --- |
| [Genesis core on ARM64](docs/phase0/1-genesis-core.md) | Passed on a homebrew test ROM. Test app ready, not timed on a handheld |
| [Open the garden as Sonic](docs/phase0/2-garden-entry.md) | Test app ready, not run with the real game |
| [Add items to Sonic's inventory](docs/phase0/3-inventory.md) | Test app ready, not run with the real game |

The full plan is in [docs/SPEC.md](docs/SPEC.md).

You supply every game file. This repository contains no ROMs, disc images, extracted art, saves or download links, and
none may be committed. Copy `local.properties.example` to `local.properties` and point it at your own files.

Unofficial fan project, not affiliated with SEGA. Licensed under GPLv3, see [LICENSE](LICENSE).

Based on [PokeDaisy](https://gitlab.com/pokedaisy/pokedaisy) by Lidor Itzhari: the Dolphin module and the second-screen handling.
