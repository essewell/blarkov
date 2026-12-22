# Where the game started

Played from the released APK built from `main` at 6596999, on an Android 16 emulator with a Pixel 10 sized screen (1080 x 2424, 420 dpi, software graphics). Screenshots are in `docs/before/`.

What happened in the first raid: spawned beside a building, walked for about 30 seconds, was hit in the leg and started bleeding. The shooter was never on screen.

## What is weak

1. **You die without knowing why.** The only clue to a shooter off screen is a thin red arc. There is no sound direction, no muzzle flash through the fog, no warning.
2. **Nobody is a person.** People are 40 px discs. You cannot tell what someone wears or carries, or which way they are about to move.
3. **The fog hides the place.** Trees cut hard black wedges out of the view, so most of the screen is near black and the map cannot be learned.
4. **Nowhere is anywhere.** Every building is a black-edged rectangle with a plank or concrete fill. Dirt is single brown squares.
5. **The HUD covers the game and itself.** FIRE sits on top of the leg health bars and the bleeding warning. The exits list hides the top right. Seven full health bars are shown while nothing is wrong.
6. **Text everywhere.** Items are colored boxes with clipped names ("Band age", "545 FMJ" under its own count).
7. **No weight.** Nothing about movement, sound or picture changes as the bag fills.
8. **Sound says nothing.** One gunshot for seven guns, no footsteps, no place, no music.
9. **No first raid.** Nothing explains exits, searching, or that death costs the gear.
10. **Borrowed words.** Some names and layout ideas are too close to other games in the genre. They are replaced (see the art bible).

## What is good and stays

The simulation: per-part health, armor and penetration, grid inventory, search reveal, bots that see, hear, path and fight, trader economy, save checkpointing during a raid, and 39 tests.

## Numbers

On this emulator the old Canvas renderer had a 50th percentile frame of 61 ms and a 90th of 150 ms (`dumpsys gfxinfo`). Software graphics make these useless as a phone estimate; they are only a like-for-like reference.
