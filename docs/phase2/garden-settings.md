# Garden settings

**Status: built in 0.27, not yet seen in the real game.** All addresses come from the decompilation and are marked `UNVERIFIED` in
`profiles/sa2b-gamecube-usa.json`. The app checks what it finds before it writes, and notes in the report what it did.

## Chao settings

Each hatched chao's record has its needs from 0 to 10000 (`needs` in the profile).

- **Make all chao hungry** sets hunger (`0x138`) to 10000.
- **Wake all chao** sets sleepy (`0x134`), sleep depth (`0x136`) and tired (`0x140`) to 0. The game wakes a sleeping chao by itself when these are low.

They work while the player walks in the lobby or a garden. If one record holds something impossible, nothing is changed.

- **Growing up** (0.36, for testing, not yet seen in the real game) lets children evolve 5 or 20 times as fast. The app multiplies one number of the
  game's own rules, how much a child grows each time it gets older (`growthPerAge` under `life`), in memory only. Age, hunger and the life of adults stay
  as they are. **Normal** gives the game its own number back. The choice stays for later visits, and the report names it under "Chao time".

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
| Tails and Eggman in walkers, Chao Walker, Dark Chao Walker | Left out. The game puts Tails and Eggman on foot in Chao World, and has no way in for the other two |

- The app changes the function only when the code around the question is what the source says. Otherwise the replaced character goes, and the player is told.
- The character is made on the way into Chao World, so a new choice counts from the next visit. **Save and change** saves, closes and comes back.
- If the garden stops before Chao World with one of the four, Sonic goes the next time.

## Graphics

**Built in 0.29, not yet seen in the real game.**

| Preset | Resolution | Anti-aliasing | Shadows | Depth of field |
| --- | --- | --- | --- | --- |
| Low, the console's own picture | 1x | Off | 1x | Off |
| Medium | 2x | FXAA | 2x | Off |
| High | 3x | MSAA 4x | 4x | Soft |

- A change counts at once, and each preset remembers its own. Dolphin builds its shaders again after a change of MSAA or SSAA, so the picture can halt.
- Resolution and anti-aliasing are Dolphin's own settings. Shadows and depth of field are in `garden/patches/dolphin.patch`.
- **Shadows**: the game draws each shadow into a corner of the frame and copies it to a texture. Between the two marker copies in `DrawTaskShadowPass`
  the patch draws and copies them larger. 512 pixels times the resolution is the most that fits.
- **Depth of field**: a hook on `RunLevelTaskDelayedDisplay` ends the scene before the names and windows are drawn. The patch then blurs by the game's own
  depth. The distance from the game's eye to the player stays sharp. When that distance makes no sense, nothing is blurred.
- If the garden stops while it loads, or within 5 seconds of a change, it opens with Low the next time.
- "Graphics work" in the report counts the samples in use, the scenes, the blurred ones and the larger shadows. 0 scenes means the hook's address is wrong.

## To test on the Thor

- [ ] Each preset: the picture and the speed in a garden with many chao
- [ ] Shadows at 1x and 8x, depth of field soft and strong, with names and menus still sharp

- [ ] All chao hungry, all chao awake
- [ ] A song in the lobby and a garden, a race and back, the garden's own music again, and the same song at the next visit
- [ ] Each of the ten characters: arrive, walk, pick up and pet a chao, drop items, save
- [ ] Save and change
