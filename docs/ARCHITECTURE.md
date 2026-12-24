# Architecture contract

Binding for everyone working on the rebuild. Look is decided in `ART_BIBLE.md`, content in `CONTENT.md`; this decides how the parts meet.

## Why OpenGL ES 3.0

The look needs per-pixel lighting from normals, many shadow-casting lights, soft sight and weather, at 60 fps. Canvas cannot do that. AGSL shaders need Android 13 and cannot do several targets in one pass. Vulkan costs far more code for no visible gain in 2D. OpenGL ES 3.0 runs on every phone we support (API 26 and up), and the test emulator offers exactly 3.0, so **3.0 is the ceiling**: no compute, no ES 3.1 features. No game engine or graphics library is added.

## Packages

| Path | Owns | May use |
|---|---|---|
| `core/` | simulation, map logic, saves, tasks, economy | Kotlin only, no Android |
| `render/` | GL thread, assets, passes, particles, character drawing | `core` (read only) |
| `audio/` | mixing, voices, ambience, music, haptics | `core` (read only) |
| `raid/` | `RaidSession` (commands in, snapshots out), HUD, loot panel | all above |
| `ui/` | enamel design kit, title, hideout, stash, traders, results | `core` |
| `art/` | Blender and Python generators, committed. `art-build/` is scratch and ignored | |
| `tools/` | emulator, capture, export and pack scripts | |

Threading does not change: one game thread owns `World`, steps it at a fixed 60 Hz, then renders with interpolation. UI talks through `InputState`, `Cmd` and immutable snapshots.

## Simulation to presentation

`World.fx` stays the only event channel, drained once per frame by renderer and audio. Events carry what presentation needs (weapon id, surface, indoors or not, actor id). `core` never knows about sprites or sounds. Everything drawn continuously (walk phase, reload progress) is derived from `Actor` fields.

## Sprite atlas format

`app/src/main/assets/sprites/atlas.json`

```json
{
  "pages": [{"albedo": "p0_a.webp", "surface": "p0_s.webp", "w": 2048, "h": 2048}],
  "sprites": {
    "wpn/harrier": {"page": 0, "x": 0, "y": 0, "w": 120, "h": 34, "px": 40.0, "py": 17.0, "ppt": 128,
                     "height": 1.2, "anchors": {"muzzle": [0.62, 0.0], "eject": [0.1, 0.05]}}
  },
  "anims": {"legs/walk": {"frames": ["legs/walk#00", "legs/walk#01"], "fps": 30, "loop": true}}
}
```

- `px, py` is the pivot in sprite pixels (top-left origin). `ppt` is pixels per tile. Anchors are in tiles from the pivot, +x right, +y down, for a sprite facing east.
- Albedo is straight alpha, lossless WebP. Surface is R = normal x, G = normal y (128 is zero, z is rebuilt), B = gloss, A = emissive, lossless WebP. **Surface alpha is data**: load it without premultiplying.
- Pages are at most 2048 x 2048, 2 px padding with edge bleed.

Names: `legs/*`, `torso/<faction>/<anim>#NN`, `gear/<itemId>`, `wpn/<itemId>`, `prop/*`, `box/<ContainerKind>` (`_open` when searched), `door/*`, `canopy/*`, `fx/*`, `decal/*`, `death/*`. Item ids are the catalog ids.

Item icons for Compose: `assets/icons/<itemId>.webp`, 128 px per grid cell, unrotated.

**Sources.** Blender writes `art/sprites/<name>.a.png` (albedo), `<name>.s.png` (surface) and `<name>.json`, and `art/icons/<itemId>.png`. They are committed. The sidecar holds `name, w, h, px, py, ppt, height, anchors`, plus `fps` and `loop` on animation frames. `tools/pack-sprites.py` builds the atlas from them and its output depends on nothing else: never edit the atlas, and after a merge conflict in it run the packer again. Commands: `art/README.md`.

Sprites that stand on the ground carry a soft dark skirt, up to 0.045 tiles wide, as partly transparent dark pixels outside their outline. The renderer adds only the cast shadow. In the skirt gloss and emissive are scaled down with the sprite's share of the pixel, and the normal is flat. Blend the surface target with the **albedo's** alpha.

## Map bake format

`tools/export-map` writes `art/map/brackwater.json` from the Kotlin map (tiles, doors, containers, areas, props, lights, roofs), so the simulation is the single source of truth. Blender reads it and bakes:

`assets/map/<layer>/<cx>_<cy>.webp`, 512 px chunks of 8 x 8 tiles at 64 px per tile. Layers: `ground_a`, `ground_s` (surface format, gloss in B; alpha unused and opaque), `roof_a`, `roof_s` (only chunks that contain roofs). Lossy WebP, quality 88. Walls, floors, fixed props and terrain are in `ground`. Doors, containers, canopies, people and anything that moves are sprites.

`assets/map/meta.json`: size, list of roof regions with their tile rectangles, point lights (`x, y, radius, color, intensity, flicker, needsPower`), wall occluder segments with height, water mask path.

The renderer streams chunks around the camera on a loader thread and never blocks a frame.

## Passes

1. **Surface:** ground chunks, decals, props, bodies, people, into albedo + surface targets at internal resolution.
2. **Light** (half resolution): ambient and sky, directional key with shadows extruded from occluders by height, point lights with a polar shadow map each (computed on the CPU by raycast, at most 12 with shadows).
3. **Sight:** a polar map from the player with 720 samples, softened, thin objects dimming instead of blocking.
4. **Compose:** albedo x light + emissive + gloss highlight, sight, water, weather, damage, grade.
5. **Overlay:** tracers, flashes, sparks, reticle, hit marks.

Internal resolution is `rscale` times the surface (1.0 by default). Frame time per pass is measured and available to the debug overlay and logcat (`BlarkovPerf`).

Budget on a Pixel 10: 8 ms GPU, 4 ms CPU game thread, no allocation per frame in the render path.

## Debug launch

Debug scenes never read or write the player's real save.

```
am start -n <package>/com.blarkov.game.MainActivity --es scene <name> [--es mood lowtide|rain|fret|lastlight|deadwater]
   [--ei seed N] [--ef x X --ef y Y] [--ef rscale 0.5] [--ez god true] [--ez auto true] [--ez perf true]
```

Scenes: `title`, `hideout`, `stash`, `traders`, `raid`, `loot`, `map`, `death`, `extract`, `result`. `auto` lets a bot play the player: it loots, fights and extracts, for full unattended raids. A screenshot scene must look the same twice for the same seed.

Build a private copy for testing with `./gradlew assembleDebug -PappSuffix=.yourname`. Never install over `com.blarkov.game`.

## Working in parallel

- Work in your own worktree: `git worktree add -b wt/<name> C:/dev/active/blarkov-wt/<name> claude/turbocharge-rebuild`. Copy nothing by hand; commit small steps with a clear message. To share finished, tested work: merge `claude/turbocharge-rebuild` into your branch, build and test, then `bash tools/land.sh`. Never touch `main`, never push anything yourself.
- Touch only the paths you own. If you need a change elsewhere, make the smallest one and report it.
- Python: `C:/dev/active/blarkov-turbocharge/.venv/Scripts/python.exe`. Blender: `C:/dev/tools/blender-5.3.1-windows-x64/blender.exe -b --factory-startup -P script.py -- args`.
- **Memory is short and shared with other work on this PC.** Run every Gradle command as `bash tools/heavy.sh gradle ./gradlew ...` and every Blender command as `bash tools/heavy.sh blender <command>`. It queues, so only one build and two renders run at a time, and it waits for free memory. Split long bakes into runs of 15 minutes or less so others get a turn. If a command waits, let it: run it in the background and do other work. Exit code 75 means it gave up waiting. Never run `gradlew --stop`, `wsl --shutdown` or restart Docker.
- The test phone is shared. Hold it only while using it: from Git Bash, `MSYS_NO_PATHCONV=1 wsl.exe -d Ubuntu-24.04 --cd /mnt/c/... -- bash tools/emu.sh lock bash your-script.sh`. Never restart it or uninstall another package.
- Never touch anything belonging to Broadway Vision, Docker, or other folders. Stop only processes you started.
- **Look at your output.** Open the images you make with the Read tool, at the size a player sees and zoomed in. Compare against the art bible, say what is wrong, and redo it. Work that was not looked at is not done.
- Tests: happy path and edge cases for new logic. No silent failures, no unexplained magic numbers.
