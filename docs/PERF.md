# Render speed and safety

**Every number in this file comes from the Android emulator, which draws with software graphics.** It has no GPU timer, its frames take 350 to 700 ms, and the time of the shader passes is the time a CPU spent pretending to be a GPU. Those times are only good for comparing one version with another on the same machine, and even then they drift with whatever else the PC is doing (the same build gave p50 365 to 700 ms on different runs). What does carry over to a real phone is the counted work: draw calls, texture binds, uploads, allocations, rays cast, pixels filled, megabytes of textures. Nothing here says what a Pixel 10 does. The aim (8 ms GPU, 4 ms CPU) is not shown to be met or missed. The owner has to read the log on the phone (see "Measuring").

## Measuring

Launch any raid scene with `--ez perf true`. Every 30 frames `BlarkovPerf` logs: frame p50/p90/max, the CPU time of each pass (and GPU time too where the driver has EXT_disjoint_timer_query), draws, programs, texture binds, instances, uploads, fill in screens (1.0 is one full screen of pixels), and allocated KB per frame (process, game thread, and the renderer's draw alone).

Extra debug flags (debuggable builds only): `--ez baseline true` does the work that is normally kept (see below) every frame, `--ez dyn true|false` forces dynamic resolution on or off (off by default on the emulator), `--ef dynscale 0.7` draws at that scale always.

`build/shots/perf.sh` runs one scene and prints the last lines (not in git, it lives next to the screenshots).

## Before and after (emulator, `raid` scene, 60 s in)

"Before" is the same build with `--ez baseline true`: sight rays, lamp rays and the light-target clear are done each frame as they used to be. It does not undo the chunk-texture changes (those are counted in the memory table).

| Per frame | Standing still, before | Standing still, after | Walking (`auto`), before | Walking, after |
|---|---|---|---|---|
| Sight + lamp ray casting, CPU ms | 4.4 | 0.6 | 5.0 | 3.8 |
| Texture uploads | 4.0 (11.6 KB) | 0 | 3.9 (284 KB) | 1.2 (278 KB) |
| Draw calls | 36 | 36 | 36 | 36 |
| Programs set / texture binds | 22 / 77 | 22 / 77 | 24 / 74 | 24 / 74 |
| Instances (KB sent) | 374 (29) | 372 (29) | 514 (40) | 514 (40) |
| Fill: ground+roof / sprites / lamps (screens) | 2.9 / 0.8 / 0.6 | same | 2.0 / 2.2 / 0.5 | same |
| Allocated by the renderer's draw | 0 | 0 | 2.6 KB | 2.6 KB |
| Allocated by the game thread (sim, interface) | 58 KB | 58 KB | 64 KB | 64 KB |
| Frame p50 (emulator, noisy) | 411 ms | 366 ms | 430 ms | 464 ms |

Reading it: the ray work that used to run every frame (720 sight rays and up to 12 lamps of 256 rays each, about 3,800 casts) now runs only when the player moved or a door changed. Standing still it is gone. While walking, the sight rays are needed each frame; the lamp rows of the map's fixed lamps are cast again only when a door changes, so what remains is the torch, flashes and the sight fan. The frame times on the emulator do not show a gain, because software rasterisation of the surface pass (140 to 200 ms) swamps everything else; they are in the table so nobody thinks they were hidden.

Overdraw: ground and roof pictures cover 2.0 to 2.9 screens (ground plus the roof layer where there is a roof, so about 2 is the floor of the design); sprites 0.8 to 2.2; lamps 0.5 to 0.6 of a screen. The compose pass reads about a dozen textures per pixel and is the one that matters on a phone GPU; dynamic resolution is aimed at it.

Draw calls are about 36 a frame (30 chunks and passes, the rest sprites in batches of one atlas page). That is small enough that I did not batch the chunk draws into one with a texture array. Not done on purpose.

## What changed

- **Counters** (`GlStats`, logged by `PassTimer`) for draws, programs, binds, uploads, fill and allocations. The one thing I measured and found nothing to fix: the renderer's own draw allocates nothing per frame standing still.
- **Cached rays.** `RayGrid.version` counts door changes. Sight rays are not cast or uploaded when the player has not moved (to 0.002 tile) and the version is the same. A lamp of the map keeps its 256 rays; only a row that holds something else than last frame is uploaded, one row at a time instead of the whole texture.
- **No light-target clear** when nothing is lit and it is already black.
- **Dynamic resolution, 0.7 to 1.0** (`DynamicScale`, covered by tests). The targets stay full size and only the lower-left part is used; compose goes to a small target and is stretched to the window with a linear blit, then the overlay (reticle, tracers, rain) draws sharp at full size. A window of 20 frames with 30 % over 19.5 ms drops one 0.05 step; 180 calm frames (up to 2 % may be late) raise one; if a rise was undone within 400 frames the wait doubles (to 2,400), and a rise that held that long halves it again. Hitches over 250 ms (loading, a swap of windows) are ignored. 45 frames of warm-up. Off on the emulator unless asked for. **Checked by eye on the emulator at 0.7 in all five moods (lowtide, rain, fret, lastlight, deadwater): the picture stays the same apart from a little softness; no seams or offset at the edge of the used area. Whether the controller settles well on a real phone is not checked.**
- **Half precision.** The sprite and compose fragment shaders use `mediump` for colours, light and mask maths, and `highp` for every coordinate, time and map position. The emulator treats mediump as highp, so this is **unverified on hardware**. If a real GPU shows banding or wobble in the water or wind, flip `half = true` off for the compose program in `WorldRenderer` first.
- **Chunk streaming.** No mip levels for the baked chunk pictures (never drawn smaller than 64 px/tile baked against 50 to 83 on screen); texture ids are reused instead of deleted and made again; one picture is uploaded per frame (albedo one frame, surface the next) so crossing a chunk border is never a bigger frame than any other; in-view chunks are requested before the margin; the margin reaches further the way the camera is going (speed x 1.2 s, at most 12 tiles). Ceiling: 64 pairs = 128 MB of chunk textures, the oldest not in view goes first. The widest view (21:9 while sprinting) touches about 50 pairs, so there is room; a test checks that number. Whole map for reference: 14 x 10 chunks x 4 pictures x 1 MB, over 500 MB at 512 x 512 RGBA, which is why it cannot all stay.
- **Survival.** A size change (split screen, rotation, 16:9 to 21:9) now resizes the render targets and keeps the loaded chunks instead of rebuilding everything. `onTrimMemory` from BACKGROUND upward (and low memory) drops the chunk pictures on the game thread, once the raid is off the screen; they load again on return. Lost GL context was already handled (the renderer is rebuilt on `EGL_CONTEXT_LOST`).

## Memory

| Item | Size |
|---|---|
| Atlas, 5 pages of 2048 x 2048 and one of 2048 x 1024, two textures each, 2 levels (was 2 pages, 84 MB) | about 220 MB |
| Chunk pictures, 128 MB ceiling | 64 pairs (was up to 2.8 MB a pair with mips and a different delete/make cycle) |
| Render targets, 1440p at 21:9 (3440 x 1440) | surface about 59 MB, plus the half-size mask and light targets, plus the compose target at 4 B/px when scaled |
| Total at the worst view | about 220 + 128 + 80 = 430 MB of GPU memory; chunk textures alone stay under the 220 MB asked for |

The atlas grew with the people and the props and is now the largest item. The trim in the background lets go of the chunks only. The way down is the one under ETC2, for the atlas pages first.

## ETC2

Not done, on purpose. Android has no ETC2 encoder; the platform only compresses to ETC1 from RGB565, which would band the dark gradients that carry the mood and ruin the normals in the surface texture. Writing an ETC2 encoder in Kotlin to run at load is its own job and slow on a phone. The right place is the art pipeline: bake the chunks as ETC2 (RGBA8 for albedo, RG for normals) files offline, upload them with `glCompressedTexImage2D`. That would cut the chunk textures to a quarter (about 32 MB for the same 64 pairs) and the load to a memcpy. The streaming code already keeps one texture per picture so that change would only touch `MapChunks.put`.

## Survive, checked on the emulator

| Case | Result |
|---|---|
| Home and back | Comes back, same process, renders. (One "isn't responding" dialog was seen once during a trim test when the emulator was starved of CPU; it did not come back in two repeats. Not explained.) |
| Memory trim while in the background | Chunk textures dropped, reloaded on return ("ready" again after 136 frames), same process |
| Rotation to the other landscape (`user_rotation` 1 and 3) | Window size changes are followed; renders |
| Window sizes 3440 x 1440 (21:9, 1440p), 1280 x 720, 1000 x 800 | Each logged "window is now ...", renders and fills the window; HUD reflows. The emulator screenshot is cropped to the physical screen for the biggest size |
| Lost GL context | Not testable here (the emulator does not lose it). Code path exists and was not touched by me beyond tidying |
| Pixel 10 and a real GPU | Not tested |

## Needs from other lanes

- `AndroidManifest.xml` (not mine): `screenOrientation="sensorLandscape"` (both landscape directions) and `screenLayout|smallestScreenSize|density` added to `configChanges`, so split screen and docking resize the view and do not restart the activity. I made that change; it is a one-line diff outside `render/`.
