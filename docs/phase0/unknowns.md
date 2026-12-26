# Phase 0 unknowns

| Question | Answer | Confidence |
| --- | --- | --- |
| How many items can Sonic carry? | 10 in total, not 10 of each | Read from matching source |
| Where are carried items stored, and when saved? | RAM at `0x801E4BB8`; never saved. Once dropped in a garden they are in the Chao save, written on leaving Chao World | Read from matching source |
| Safest way into Chao World as Sonic? | Load the save through the menus, then end the main menu as if Chao World was picked | Works on the Thor |
| What happens to unused items on leaving? | They stay on the garden floor and are saved, then are wiped if Sonic next arrives carrying anything | Read from matching source |
| Which Genesis core? | **BlastEm**, chosen by the user on 2026-12-26 | Decided. 16 times full speed on the Thor, RG DDS to do |
| Can Dolphin be embedded? | Yes. It builds into the test app as one 12 MB library | Built. The user reports the garden runs well in the regular Dolphin app |
| Official PokeDaisy upstream? | https://gitlab.com/pokedaisy/pokedaisy, named in its NOTICE file | Confirmed |

## PokeDaisy: fork or start fresh?

Start fresh and reuse parts. About 503,000 of its Kotlin/C++ lines are the shared companion, most of it Pokemon code, and the game activity alone is 8,405 lines.
Worth taking: `DualScreenPresentation`, `Screens`, `SecondScreenHolder` and `ComposeHostOwner` (521 lines together), the mGBA glue, and the `wii/` Dolphin module.
The GPLv3 licence and the "Based on PokeDaisy by Lidor Itzhari" credit still apply. Rebranding does not remove them.
