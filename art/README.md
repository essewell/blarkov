# Art pipeline

Every picture in the game is built and rendered by a committed script. Blender models it and renders two flat images, a packer puts them in the atlas, and the game lights them. What it should look like: `docs/ART_BIBLE.md`. Exact file formats: `docs/ARCHITECTURE.md`.

## Commands

Git Bash, from the repo root. `PY` is the project's private Python, which lives in the main checkout.

```bash
PY=C:/dev/active/blarkov-turbocharge/.venv/Scripts/python.exe

bash art/blender.sh art/props/yard.py                # render every prop in the file into art/sprites
bash art/blender.sh art/props/yard.py crate          # or just one
$PY art/preview.py prop/crate                        # light it: 3 moods, 4 turns, in-game size and 2.5x
$PY tools/pack-sprites.py                            # art/sprites -> assets/sprites, art/icons -> assets/icons
$PY tools/pack-sprites.py --test                     # check the packer

bash art/blender.sh art/samples/ground.py            # 4 x 4 tiles of grass over broken concrete
bash art/blender.sh art/samples/building.py          # walls, roofs, reeds, tree
bash art/blender.sh art/samples/figure.py            # cloth, limbs, animation, icon
bash art/blender.sh art/samples/swatches.py 64       # every material at 64 px per tile
$PY art/preview.py --ground art-build/ground/sample prop/crate@1,3.3,-8 prop/oil_drum@3.2,2.9 --mood deadwater --light 0.6,-0.9,1
```

Previews go to `art-build/preview.png` unless you pass `-o`. `$PY art/preview.py -h` lists the rest. Set `BLENDER` if Blender is not in `C:/dev/tools`. The first render on a machine takes about 2 minutes to compile OptiX kernels, later ones a few seconds.

**Always look at the preview before you commit.** Judge the top rows: that is the size on the phone.

## Interface pictures

Scenes and portraits are not sprites: they are lit, full pictures. Blender writes linear light to `art-build/ui`, `finish.py` grades it, cuts the layers and writes WebP to `app/src/main/assets/ui`. How the app puts the layers together: `docs/SCREENS.md` 5.

```bash
bash art/blender.sh art/ui/title.py                  # title layers; `title.py windows` for the cottage's five views
bash art/blender.sh art/ui/traders.py                # or: traders.py mira
bash art/blender.sh art/ui/hideout.py                # the room and every station level, about 25 minutes at UI_SAMPLES=220
bash art/blender.sh art/ui/sign.py                   # wordmark and launcher icon
$PY art/ui/finish.py title windows traders hideout wordmark icon
$PY art/ui/compose.py hideout 3,2,1,3,2 rain         # look at the layers as the app draws them; also: title
$PY art/ui/textures.py                               # enamel, oxide, steel, brass, timber, paper, cloth
$PY art/ui/glyphs.py                                 # stencil glyphs, drawable-nodpi/glyph_*.webp
$PY art/ui/chart.py                                  # tide chart from art/map/brackwater.json: run it after every map change
```

## A new prop

```python
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import mats, model, render

render.reset()
model.box((0.6, 0.4, 0.5), mats.painted_steel(color='bottle', rust=0.4, wear=0.5), bevel=0.015)
render.floor()                                  # darkens the foot as if it stood on the ground
render.sprite('prop/locker', height=0.5)
```

- 1 unit is 1 tile is 1 m. The camera looks straight down, +y is north (up in the picture). Things that turn face east (+x).
- Anchors are the exception: `anchors={'muzzle': (x, y)}` uses the game's axes, so +y is **down**.
- `at` for boxes, cylinders and boards is the middle of the base.
- Held, worn or flying things: no `render.floor()`. Guns, gear and heads still use a `contact` of 0.2 to 0.35: the dark rim keeps the layers of a person apart.
- Commit `art/sprites/**` and `art/icons/**` together with the script. If the atlas conflicts in a merge, take either side and run the packer again.

## The map

`GameMap.kt` is the source. `./gradlew testDebugUnitTest --tests '*MapExportTest*' -Pblarkov.exportMap=true` writes `art/map/brackwater.json`, and everything below reads that.

```bash
$PY art/map/plan.py --rect 0,0,54,40 --labels                         # plan of the layout with prop names, no Blender
bash art/blender.sh art/map/show.py freight                           # every prop of art/map/areas/freight.py on one card
bash art/blender.sh art/map/bake.py --chunks 0-13,0-9 --part 1/8      # an eighth of the map, run again to carry on after a stop
$PY art/map/view.py --center 22.5,9 -o out.png                        # baked chunks as the game shows them
bash art/blender.sh art/map/bake.py --keys                           # writes art-build/map/keys.json: the key each chunk has now
$PY art/map/webp.py                                                   # baked chunks -> app/src/main/assets/map
```

`$PY art/edge.py` then makes the ground beyond the border (`edge_a`, `edge_s`) from plain patches of those pictures; run it again after a new bake. It lies outside `art/map` because every script in there counts towards the chunk keys.

`webp.py` refuses to export while any chunk's `.key` differs from `keys.json` (or `keys.json` is older than the scripts), so a half-baked map can never ship: after editing any `art/map/*.py` or `art/lib/*.py`, every chunk is stale; bake the lot (`--part i/10`, each under 15 minutes), run `--keys`, then `webp.py`. The exception is `doors.py` (the notch in the eave, piers, step and path of every outside door): only the 29 chunks near such a door depend on it, and `webp.py` leaves chunks that are not in the bake folder as they were shipped. Editing `sprites.py` does not change the keys; its sprites go through `art/blender.sh art/map/sprites.py box/NAME` and `tools/pack-sprites.py`.

Props of the map live in `art/map/areas/*.py`, one file per part of the map; `areas/__init__.py` says how a builder looks. A kind without a builder bakes as a plain olive block, and `bake.py --strict` fails while there is one.

## People, gear and guns

How the layers stack, every animation and every anchor: `docs/ARCHITECTURE.md`, People. `B` queues a render on this shared PC.

```bash
B="bash tools/heavy.sh blender bash art/blender.sh"
$B art/characters/people.py parts rival_b            # a look: torso, head and over, about a minute
$B art/characters/people.py arms wader               # a family: 6 minutes. Then legs wader, falls wader
$B art/characters/people.py arms wader reload hit    # or just some anims
$B art/characters/gear_starter.py rig_chest          # gear, every view, and its icon. `icon` or `sprite` at the end for one of the two
$B art/weapons/w_vk74.py                             # a gun: in the hand, without magazine, magazine, icon

$PY art/characters/sheet.py -o art-build/x.png --mood lowtide rain deadwater --turn 0,60,150,250 --gear ar_soft,h_cap player:aim@walk3 wader:reload:9
$PY art/characters/sheet.py -o art-build/x.png --zoom 3 --cell 2.2 --gun w_p9 runner:pistol_ready wader:back:17
```

`sheet.py` stacks people as the game does, on a piece of the real map. Zoom 1 is the size on the phone: judge that first, in three moods. Set `ART_OUT=art-build/new` for both Blender and `sheet.py` to try things without touching `art/sprites`.

- **A look**: `torso_x()` and `head_x()` in `art/characters/outfits.py`, listed in `TORSOS`, `HEADS`, `LOOKS` (and `over_x()` in `OVERS` for things worn over the arms), and in `LOOKS` of `sheet.py`. It uses the arms and legs of its family, so nothing else has to be rendered.
- **Gear**: one function per item in a file of your own, `art/characters/gear_<group>.py`, ending in `gear.main({id: function}, {id: icon cells})`. Build it on `gear.BODY` so it fits every coat. `gear_starter.py` has one of each kind. The same model draws the icon, from the front, so finish the front and the hem too. Then remove the old one from `art/icons/gear.py`.
- **A gun**: `art/weapons/<item id>.py` after the pattern of `w_vk74.py`, built with `art/weapons/kit.py`, which also has the rules of the style. One model gives the sprites and the icon. Add `icon` or `sprite` to the command for one of the two.

## Library

| File | What is in it |
|---|---|
| `lib/render.py` | `reset`, `clear`, `floor`, `sprite`, `anim` (writes `name#00`, `name#01`...), `ground` (64 px per tile), `icon` (lit, 128 px per cell) |
| `lib/mats.py` | 30 materials, all with `wear`, `grime`, `wet`, `seed`, `space`, `edge`. `PAL` is the palette. `custom(name, build)` makes a new one, `blend` lays one `.surf` over another |
| `lib/model.py` | Shapes: `box slab lathe cylinder loft tube rope grid`. Cloth: `drape wrinkle crumple`. Building: `board nails wall roof corrugated`. Rubble: `shatter roughen pebble`. Many: `points_in scatter join group` |
| `lib/foliage.py` | `grass`, `reeds`, `canopy`, `blades` |
| `lib/fields.py` | `noise`, `smooth`, `Mask` (one function shared by mesh, scatter and shader), `label` (stencil text) |
| `lib/nodes.py` | Shader graphs as Python arithmetic, only needed for new materials |

Things that will bite you:

- Material parameters are passed by name: `mats.painted_steel(color='bottle')`.
- `edge` must be smaller than the thickness of the part, or the whole face counts as an edge and wears off.
- `space='world'` for ground and buildings (no seams between chunks), the default `'object'` for sprites (the pattern moves with the thing).
- `join` puts everything into one object space. Give rib and grain materials their `axis` for that space.
- Build ground past the edge you render, or occlusion shows a seam.
- Albedo is held to the art bible's limits (12 to 80% bright, low saturation). Pass `reserved=True` for Signal, Arterial and Lamp colors.
- Python inside Blender has numpy but no scipy or Pillow.
