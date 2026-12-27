# Garden settings

**Status: built in 0.27, not yet seen in the real game.** All addresses come from the decompilation and are marked `UNVERIFIED` in
`profiles/sa2b-gamecube-usa.json`. The app checks what it finds before it writes, and notes in the report what it did.

## Chao settings

Each hatched chao's record has its needs from 0 to 10000 (`needs` in the profile).

- **Make all chao hungry** sets hunger (`0x138`) to 10000.
- **Wake all chao** sets sleepy (`0x134`), sleep depth (`0x136`) and tired (`0x140`) to 0. The game wakes a sleeping chao by itself when these are low.

They work while the player walks in the lobby or a garden. If one record holds something impossible, nothing is changed.

## Jukebox

The game keeps the name of the wanted song in its heap, in a piece with room for 31 letters, and starts it a few frames after "mode" becomes 0. The app
writes the name of another song there and sets mode 0. Names come from the game's own list of 156.

- Songs play in the lobby and the gardens. Races, karate and the kindergarten keep their own music.
- Short tunes, such as the one for a new chao, play first. A song that ends starts again.
- "Song state" in the report: 3 is playing, 0 means the disc has no such file.
- Titles are the app's own, by stage, boss or moment. The numbered ones (themes, scenes, menus) only follow the file names.

## Character

| Who | How |
| --- | --- |
| Sonic, Shadow, Tails, Eggman, Knuckles, Rouge | The number the game's own Stage Map sends to Chao World |
| Amy, Metal Sonic, Tikal, Chaos | The game makes them in place of Sonic, Shadow, Knuckles and Rouge, only when two play. The app takes that one question out of the function that makes the player, in memory only |
| Tails and Eggman in walkers, Chao Walker, Dark Chao Walker | Not possible. The game puts Tails and Eggman on foot in Chao World, and has no way in for the other two |

- The app changes the function only when the code around the question is what the source says. Otherwise the replaced character goes, and the player is told.
- The character is made on the way into Chao World, so a new choice counts from the next visit. **Save and change** saves, closes and comes back.
- If the garden stops before Chao World with one of the four, Sonic goes the next time.

## To test on the Thor

- [ ] All chao hungry, all chao awake
- [ ] A song in the lobby and a garden, a race and back, the garden's own music again, and the same song at the next visit
- [ ] Each of the ten characters: arrive, walk, pick up and pet a chao, drop items, save
- [ ] Save and change
