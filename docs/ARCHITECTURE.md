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
- An anchor may have a third number, degrees clockwise.
- Pages are at most 2048 x 2048, 2 px padding with edge bleed.

Names: people and guns as below, `prop/*`, `box/<ContainerKind>` (`_open` when searched), `door/*`, `canopy/*`, `fx/*`, `decal/*`. Item ids are the catalog ids.

Item icons for Compose: `assets/icons/<itemId>.webp`, 128 px per grid cell, unrotated.

**Sources.** Blender writes `art/sprites/<name>.a.png` (albedo), `<name>.s.png` (surface) and `<name>.json`, and `art/icons/<itemId>.png`. They are committed. The sidecar holds `name, w, h, px, py, ppt, height, anchors`, plus `fps` and `loop` on animation frames. `tools/pack-sprites.py` builds the atlas from them and its output depends on nothing else: never edit the atlas, and after a merge conflict in it run the packer again. Commands: `art/README.md`.

Sprites that stand on the ground carry a soft dark skirt, up to 0.045 tiles wide, as partly transparent dark pixels outside their outline. The renderer adds only the cast shadow. In the skirt gloss and emissive are scaled down with the sprite's share of the pixel, and the normal is flat. Blend the surface target with the **albedo's** alpha.

### People

A person is a stack of sprites. An animation is drawn once per **family** (its arms), and says through its anchors where the rigid parts go, so every look and every piece of gear follows every animation. `art/characters/sheet.py` `stack()` is the reference implementation: when the game and that preview differ, one of them is wrong.

| Sprite | What |
|---|---|
| `legs/<family>/idle, walk, sprint, crouch, crouch_idle` | 1, 16, 12, 16, 1 frames. Walking frames are chosen by distance: 1.6, 2.3 and 1.1 **metres of the figure** per loop, so times 1.45 in tiles |
| `arms/<family>/<anim>` | sleeves and shoulder pads, plus the hands when no gun is held |
| `hands/<family>/<anim>` | hands, over the gun. Same frames as the arms. Missing when no gun is held |
| `torso/<look>/<view>`, `gear/<itemId>/<view>`, `over/<look>/<view>`, `head/<look>/<view>` | rigid parts. `over` is worn over the arms: `over/lockkeeper` (cape), `over/rival` and `over/rival_b` (black yoke) and `over/player` (the painted bar, drawn for the player only, who has the look `runner`) |
| `kit/<family>/<itemId>/<view>` | drawn instead of `gear/<itemId>` on that family, where it exists. Today `kit/rival`: vests, helmets and packs, from `art/characters/gear_rival.py`. **A new vest, helmet or pack that Runners can wear needs one**, or they get the player's |
| `wpn/<itemId>`, `wpn/<itemId>_empty`, `mag/<itemId>` | gun, gun without its magazine, and the magazine or one shell. `_empty` and `mag` may be missing |

Views: `up`; `lean` for the anims `breathless`, `heal` and `loot`; `back#00..08`, `front#..`, `side#..` for deaths, where stage = death frame / 2.

| Look | Arms, hands | Legs | Head under a helmet |
|---|---|---|---|
| `runner`: the player | `runner` | `runner` | `runner_bare` |
| `rival`, `rival_b`: the Runners he meets | `rival` | `runner` | `rival_bare` |
| `wader`, `wader_b`, `wader_c` | `wader` | `wader` | `wader_bare` |
| `keeper` | `keeper` | `guard` (dark trousers and boots; legs and falls only, no arms) | `wader_bare` |
| `lockkeeper`, drawn at 1.08 times the size of others | `keeper` | `keeper` (coat to the ground) | `wader_bare` |

| Anims of `arms` | Frames | Use |
|---|---|---|
| `ready`, `aim`, `raise`, `sprint`, `hit` | 8, 1, 6, 12, 6 | long guns. `raise` runs from the sprint hold to `ready` after a sprint; run it backwards to start one |
| `reload`, `reload_shell` | 24, 14 | stretched over the reload time. One `reload_shell` per shell |
| `pistol_ready`, `pistol_aim`, `pistol_raise`, `pistol_sprint`, `pistol_hit`, `reload_pistol` | 8, 1, 6, 12, 6, 18 | the same for pistols |
| `empty`, `empty_sprint` | 8, 12 | no weapon |
| `breathless` | 16 at 12 fps | stagger when out of stamina, standing or walking, for all guns |
| `heal`, `loot`, `surrender` | 20, 16, 8 | loops |
| `bell` | 16 | `keeper` family only: the Lockkeeper rings the handbell, 3 loops |
| `back`, `front`, `side` | 18, once | deaths, with `legs/<family>/back` and so on. The last frame is the body that stays |

Sprint arms use the frame number of the sprint legs, so arms and feet swing together.

**Anchors** on `arms` frames are `[x, y, degrees]`: tiles from the middle of the person, +y down, degrees clockwise added to the aim. `chest` places torso, body gear and `over`. `head` places head or helmet. `grip` places the gun, whose pivot is its rear hand. `support` is the front hand. `mag` places `mag/<itemId>`: from the first to the last frame of the anim that has it, draw `wpn/<itemId>_empty`. Without `grip` the hands are busy: a long gun hangs on the back at (-0.12, -0.13), 104 degrees, from `chest`; a pistol is holstered and not drawn. `torso/lockkeeper` has the anchor `lamp`: his lantern, a small warm light.

**Order**, from the ground up:

1. legs, turned with movement. In a death they turn with the body
2. torso, backpack, armor, rig. Lying on the back: backpack, torso, armor, rig. Lying face down (`front`): torso, armor, rig, backpack
3. a long gun hung on the back, when there is no `grip`
4. arms, then `over`
5. gun, then magazine
6. hands
7. head. With a helmet: the bare head, then `gear/<helmet>/<view>` on the same anchor

Everything but the legs turns with the aim plus its anchor's degrees; rotate the normals by the same total. All of it is drawn at 1.45 times life size. Recoil, sway and lowering the gun near walls move the gun, hands and arms together; the head may lead the aim by up to 15 degrees when a person looks round.

## Map bake format

`tools/export-map` writes `art/map/brackwater.json` from the Kotlin map (tiles, doors, containers, areas, props, lights, roofs), so the simulation is the single source of truth. Blender reads it and bakes:

`assets/map/<layer>/<cx>_<cy>.webp`, 512 px chunks of 8 x 8 tiles at 64 px per tile. Layers: `ground_a`, `ground_s` (surface format, gloss in B; alpha unused and opaque), `roof_a`, `roof_s` (only chunks that contain roofs). Lossy WebP, quality 88. Walls, floors, fixed props and terrain are in `ground`. Doors, containers, canopies, people and anything that moves are sprites. Beyond the map edge lies plain marsh: `edge_a`/`edge_s` hold `marsh` (8 x 8 tiles, repeats, shown as a mix of two offsets so no repeat is seen) and `paths` (rails, road and yard slab, 8 tiles long), made by `art/edge.py` from plain patches of the shipped ground. `WorldRenderer.outsideGround` draws them, `EdgePath.ALL` lists what runs on past an exit, and the chunk shader darkens it all by 14 tiles out and lets the marsh creep up to half a tile in over the border. Bushes and trees out there are placed by chance, thicker further out. Never draw the map itself again out there: players recognise it.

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

## People in the renderer

`render/ActorRenderer.kt` builds each person from layers, `Wardrobe.kt` finds the art, `Posing.kt` picks poses. Names come from `art/characters/people.py`; anything not drawn yet falls back quietly (never a magenta marker for a missing look or pose).

- Look by actor: player `player`; PMC `rival`/`rival_b` by id parity; Wader `wader`/`wader_b`/`wader_c` by id mod 3; Keeper `keeper`; the Lockkeeper `lockkeeper`. Fallbacks: the look, its base (`wader_b` to `wader`), its family, `runner`.
- Newer art ("rigid"): `torso|head|over/<look>/up|lean`, `gear/<item id>/up|lean`, `arms|hands/<family>/<pose>`, `legs/<family>/idle|walk|sprint|crouch|crouch_idle`. Arms frames carry anchors `chest`, `head`, `grip`, `mag` as `[x, y, degrees]` in tiles from the middle of the person (a third number is a clockwise turn). Falls: `torso|head|gear/.../<back|front|side>#00..08` with `arms|legs/<family>/<fall>#00..17`; stage k goes with frame 2k. Bodies keep their gear.
- Where the renderer follows the contract in "People" above: `lean` views only in `breathless`, `heal` and `loot` (the legs of `heal` and `loot` are `crouch_idle` unless he is walking) (a sprint stays on `up`, with the whole body leading forward); under a helmet the bare head of the family (`runner_bare`, `rival_bare`, else `wader_bare`); a long gun hangs on the back, a pistol is holstered, in poses without `grip`; `wpn/<id>_empty` is drawn from the first to the last frame of an anim that has a `mag` anchor; the Lockkeeper is drawn at 1.08 times the size and his lantern light sits at the `lamp` anchor of his torso; a death draws `over` (cape, yoke, painted bar) after the arms, fitted to the fall, and puts the pack under the body on its back, over it face down.
- Older art (`torso|arms|head/<look>/<pose>` per pose, `death/<look>_<fall>`) still renders, without separate gear.
- Poses: ready, aim, raise, sprint, reload, reload_shell, hit, pistol_*, empty, empty_sprint, surrender, breathless, heal, loot, bell. A pose change is crossfaded over 0.11 s (legs 0.14 s); both stay animated while they blend. Sprint to ready plays `raise` first.
- Procedural: per-gun recoil (`Recoil.punch`, bloom scaled by gun mass), sway and breath (stamina and carried weight), steps that dip harder when loaded, lean into a sprint, gun pulled back near walls, flinch pushed along the bullet and twisted toward the side it came from.
- Being noticed (`Notice` in `Posing.kt`), from the first sight of a target to `Actor.raise` reaching 1, once per fight: he starts (drawn up larger, jolted back), stops swaying and breathing, his head turns to the target ahead of his body, and the gun goes across his chest with the shoulders pulled back (the first frames of `raise`), then comes round onto the target (`aim` from three quarters of the way). If the target is the player, a short Chalk bar stands in front of him, square to the line between them, until the gun is up. It is drawn as strongly as he is himself (`ActorView.seen`), so never for someone out of sight. It fades out between 2.6 and 1.8 tiles (close, his body says it), stands 0.85 tile out instead of 1.35 when another man is on that spot, and of two bars within half a tile only the nearer man's is drawn.
- Screen: threat ripples come from a `RippleTracker` owned by `RaidScene` and are drawn at the screen edge by the renderer. **The UI must not also draw `HudState.ripples`.** Near-miss streaks, head-shot and kill hit markers, a low-health look (colour drains, edges beat), and a death camera that turns to the killer for `DEATH_LINGER_SEC` before the result screen. A shot snaps the drawn body to the true aim (`ActorView.fired`), so after a flick the flash, tracer and case leave from the gun; a flash then follows its shooter's muzzle for its three frames.
- Reading a fight: a bot's gun comes up with `Actor.raise` (its tell before the first shot), so ready and aim tell who has noticed you. A dead body is `foundDead` once seen: from then on it stays drawn and only then bleeds (nothing is laid on water). A body is drawn at 0.86 of a person, keeps its gun at the `grip` anchor, slides a little along the shot and is pushed out from under roof eaves. A new gun plays `raise` while the old one fades; a long gun is slung while a pistol is out. The roof over a person who is seen inside it lifts, with its hole over him (`RaidScene.DEEP_IN`, 0.2 tile in from the wall line, so a man fighting from a doorway counts). Only the Lockkeeper carries the lantern, and it dies out over half a second. Flashes are shaped by calibre, impacts by surface (sparks on metal and concrete only, a splash on water), and a shotgun volley is one near miss. The heard-shot cue is a flat bar on the screen edge in Chalk.
- Setting: `SharedPreferences("blarkov_settings")` key `shake`, 0 to 1, read when a raid view is created (float, int, string or boolean accepted).
- Debug: `--es scene lineup` stands every look, gun and kit still in three rows on the east bank. `--es scene notice` has someone turn round and see the player: three Waders with an odd `seed`, one Runner with an even one.

## Debug launch

Debug scenes never read or write the player's real save.

```
am start -n <package>/com.blarkov.game.MainActivity --es scene <name> [--es mood lowtide|rain|fret|lastlight|deadwater] [--es profile empty|fresh]
   [--ei seed N] [--ef x X --ef y Y] [--ef rscale 0.5] [--ez god true] [--ez auto true] [--ez perf true] [--ez keeper true] [--ei revealed N] [--ez body true] [--es result got|early|lost|left]
```

Scenes: `title`, `hideout`, `stash`, `traders`, `raid`, `loot`, `map`, `death`, `extract`, `result`, `lineup`, `notice`, `deploy`, `tasks`, `settings`, `chart`. `auto` lets a bot play the player: it loots, fights and extracts, for full unattended raids. A screenshot scene must look the same twice for the same seed. `--es result` picks which outcome the `result` scene shows.

**Whole raids** play themselves as courses (`core/Courses.kt`: a staged raid, orders for the `Autopilot`, and how it must end). `CoursesTest` plays every course without a phone; `bash tools/play.sh <course|all> [folder]` plays the same course on the test phone, takes a picture at every moment, saves the log and says how it ended. By hand: `--es course fight [--ef speed 10]` (`speed` makes the emulator keep up; marked moments play at normal speed). `RunWatch` reports on log tag `BlarkovRun`: what happened, everybody stuck in a wall or walking on the spot, orders that could not be done, everything carried in and out, and the save after the raid. `--ez pilot true` without a scene lets the autopilot play raids on the real save of a debug build. `--ez watch true` gives the same report for a raid played by hand or by a script's thumbs, with a `FOE` line four times a second that says where the man in view stands, in tiles from the player. At 10 times speed the emulator can show black ground for about a second after a long walk: it uploads one map picture per frame and draws only 5 frames a second.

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
