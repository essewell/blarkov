# Blarkov art bible: Slack Water

Slack water is the short, still time between tides, when the river stops and anything can be moved. A raid is one slack water. This document is binding. If an asset disagrees with it, the asset is wrong.

## 1. The idea

Brackwater is a drowned river port on a cold estuary. The River Authority ran it, taxed it, and left. What remains is wet, heavy, useful and half sunk: ferries, sluices, cannery halls, a seamen's hostel, freight on the quay.

**The look is a photographed scale model under bad weather.** Real volume, real materials, a camera straight overhead. Everything is modeled in 3D in Blender by script, rendered to sprites with lighting data, and lit again live in the game, so a lamp, a muzzle flash and the sky all touch the same surfaces.

Three rules for every picture:

1. **Wet beats dark.** Fear comes from weather, sheen and distance, not from black. Unseen areas are cold, flat and desaturated, but you can still read the place.
2. **Warm means people.** Warm light only comes from lamps, fires, gunfire and occupied rooms. If you see warmth, someone is or was there.
3. **Silhouette before detail.** At arm's length on a phone you can tell what it is, which way it faces, and whether it can hurt you.

Never: neon, purple, glowing outlines, black screens with amber text, pixel art, cartoon outlines, clean plastic, uniform noise, symmetrical clutter.

## 2. Palette

Overcast and mineral. Values are sRGB albedo, before lighting.

| Name | Hex | Use |
|---|---|---|
| Silt | `#6E675A` | mud, tide flats, dirt |
| Sedge | `#6B7350` | grass, reeds (dry tips `#9A8F62`) |
| Eel | `#2F4441` | river water, deep pools |
| Pewter | `#8B9293` | concrete, sky reflection, galvanised steel |
| Tarmac | `#4A4D4E` | roads, bitumen roofs |
| Oxide | `#8A4B35` | rust, brick, red lead paint |
| Plank | `#7A6650` | weathered timber |
| Bottle | `#1F4A40` | Authority enamel, doors, machinery |
| Chalk | `#E4E6DF` | lettering, lime wash, gulls |
| Lamp | `#FFB765` | every warm light source |
| Signal | `#D8D23A` | extraction and safety paint. Reserved: it means a way out |
| Arterial | `#9E1B1E` | blood and damage. Reserved |

Albedo stays between 12% and 80% brightness so the lighting has room. Saturation stays under 45% except Signal, Arterial and Lamp.

People are grouped by value, not hue: Waders are light and shapeless (oilskins, waders, sacking), Runners are dark and hard-edged (plates, helmets; rivals in dull Oxide sleeves under square black boards), the player always has a **Chalk shoulder band**, the Lockkeeper wears a long Bottle coat.

## 3. Scale and camera

- Straight down, orthographic. No tilt. The top of the image is north.
- 1 tile is 1 metre. The view is **13 tiles tall** at rest; it widens to 15 when sprinting and tightens to 11.5 when aiming down sights.
- People are 0.62 m across the shoulders in the model but **drawn at 1.45x**, so a person is about 0.9 tile wide with a gun past that. The collision circle stays 0.35.
- Doors are 1 tile. Walls are a full tile in the simulation and are drawn as a 0.45 m wall centred in it, with plinth, skirting, rubble or shelving filling the rest, so rooms look built rather than blocked.
- Heights for shadows: person 1.7, crouched 1.0, crate 1.0, fence 1.8, wall 3.0, freight box 2.6, tree 5.0.

## 4. Resolution

| Asset | Pixels per tile | Notes |
|---|---|---|
| Ground and building bake | 64 | whole map, unique, cut into 512 px chunks |
| Roofs and tree canopies | 64 | separate layer, fades and parallaxes |
| Characters, weapons, props, containers | 128 | rendered at 4x and reduced |
| Item icons | 128 px per grid cell | rendered from the same models |
| Particles and decals | 64 to 128 | |

Each sprite has two images with identical layout: **albedo** (straight alpha) and **surface** (R = normal x, G = normal y, B = gloss, A = emissive). Normals are in sprite space with +x right and +y down; the renderer rotates them.

Never bake directional light or cast shadows into albedo. Soft contact occlusion is baked in, at most 35% dark.

## 5. Edges

There are no drawn outlines. Separation comes from three things: a 2 to 3 px darkened contact edge baked into albedo, a cast shadow, and a rim from the sky light. An enemy that is visible and hostile gets a slight value lift from the renderer (8%), never a colored outline.

Terrain never changes on a straight tile edge. Every pair of materials has a transition: grass creeps over concrete, mud feathers into grass, tarmac breaks up at its edge, wet marks climb walls. Roads have worn lines, patches, puddles and tyre marks.

## 6. Light and weather

Each raid rolls one of these. Direction is where light comes from.

| Mood | Sky ambient | Key | Direction | Weather |
|---|---|---|---|---|
| Low Tide (default, first raid) | `#7C8A92` at 0.62 | `#FFE3BC` at 0.75 | south-east, long shadows | haze, wind |
| Ebb Rain | `#6E7F88` at 0.70 | `#B9C6CC` at 0.30 | north | rain, puddles, high gloss |
| Fret | `#98A3A4` at 0.72 | none | none | sea mist, sight limited |
| Last Light | `#4A5A70` at 0.54 | `#FF9E5E` at 1.2 | west, very long shadows | lamps come on |
| Dead Water (rare) | `#2C3A4E` at 0.46 | `#8FA6C8` at 0.45 | north-west | night, lamps, torches |

Lamps, fires, screens and muzzle flashes are point lights that cast real shadows. Interiors are 25% darker than outside with light falling in at windows and open doors.

**Sight.** What you can see is fully lit and colored. What you cannot see now is 55% brightness, 70% desaturated and slightly blue. The edge is soft over 0.4 tile. Tree trunks and posts do not cut black wedges: thin things dim what is behind them by 30%. People outside sight are never drawn; what you hear can show as a faint ripple at the edge of the screen in its direction.

**Grade.** Gentle filmic curve, lifted blacks (never below `#0B0F10`), slight cold shadows. No grain, no chromatic aberration, vignette at most 15%.

## 7. Characters

Built from layers so gear is always visible: **legs** (turn with movement), **torso and arms** (turn with aim), then armor, rig, backpack, helmet and weapon as rigid layers on anchors. Every armor, helmet, rig and backpack in the catalog has its own model.

All frames face east. Timing is in frames at 30 per second unless stated.

| Animation | Frames | Notes |
|---|---|---|
| Legs idle / walk / sprint / crouch walk | 1 / 16 / 12 / 16 | stride matches ground speed, no sliding |
| Arms, two-handed: ready / aim | 8 loop / 1 | breathing on ready |
| Arms, pistol: ready / aim | 8 loop / 1 | |
| Reload: rifle / shotgun shell / pistol | 24 / 14 per shell / 18 | time-scaled to the simulation |
| Heal, loot, hit reaction | 20 loop / 16 loop / 6 | |
| Death: back, front, side | 18 each | ends in the body sprite that stays |

Recoil, sway, weapon lowering near walls and flinch are procedural in the renderer.

Humans need: a visible head tilted into the aim, rounded shoulders, two readable hands on the weapon, cloth folds, boots that show past the coat on each stride. If it reads as a disc or a bean from arm's length, it fails.

## 8. Weapons and items

Seven guns, each recognisable by outline alone at icon size: Tern (stubby pistol), Adder (box SMG, side-folding wire stock), Rook-12 (long tube, wooden pump), Harrier (curved magazine, short barrel), Kestrel (straight lines, top rail, light stock), Boar (heavy curved magazine, wood), Heron (long barrel, scope, skeleton stock).

They are original designs. Do not model a real rifle.

Item icons are the same models lit from the top left on a transparent ground, tilted 25 degrees for objects and flat for guns, filling 88% of their grid cells. No text, no frames, no rarity glow.

## 9. Interface: Authority enamel

The Authority labelled everything. The interface is what it left behind: **vitreous enamel plates**, stamped brass tags, stencilled crates and the slack-water tide table.

- **Ground:** Bottle enamel, with a faint orange-peel surface and chips to dark steel at fixings and corners. Panels are plates bolted over the blurred, dimmed scene, not floating rounded cards.
- **Ink:** Chalk for text, Pewter for secondary. Oxide for danger states, Signal only for extraction and the one primary action on a screen, Arterial only for injury.
- **Shape:** 3 dp corners, 1 dp pressed inner edge, real fixings at plate corners only. Never pills, never glass.
- **Inventory grid:** a sheet-steel tray with pressed cell lines. Items sit in it with a small shadow. Counts are stamped tags in the bottom right corner. Found-in-raid items have a small wax seal mark plus shape, not color alone.
- **Type:** Sofia Sans family (SIL Open Font License), bundled. Extra Condensed bold for plate headings and numbers, Semi Condensed for everything else. Tabular figures. Minimum 12 sp in raid, 14 sp in menus. Sentence case. No letterspaced capitals, no monospace.
- **Motion:** plates arrive with weight: 180 to 260 ms, ease-out, no bounce. Taps answer within 1 frame with a 2 dp press and a tick. The tide line is the signature: raid time is shown as a tide gauge whose water rises as time runs out, and the same line carries every progress action (search, extract, heal).
- **HUD:** shows only what matters now. Health is one body figure that appears in full when something is wrong. Exits are a compass strip, not a list. Nothing sits within 24 dp of a thumb's resting place except the control itself.

## 10. Sound

Recorded-feeling, close and dry; never synthetic beeps. Built by script from layered noise, resonators and physical models, rendered to OGG at 44.1 kHz.

- **Guns:** four layers each (mechanism, crack, body, tail) with near, far and indoor versions, 4 variations. Adder rattles, Boar thumps, Heron cracks and rolls across the river.
- **Footsteps:** mud, grass, gravel, concrete, timber, metal, shallow water; walk, sprint and crouch; 6 variations each. Heavier gear adds straps and metal.
- **Place:** wind, water against piles, gulls, rope and chain, distant bell buoy, rain by surface, electrical hum when power is on. Inside, everything outside loses its highs.
- **Interface:** enamel, latch, stamp, cloth. No tones.
- **Music:** low bowed strings, harmonium and struck metal, D minor. Used rarely: title, deploy sting, extraction swell, death, last three minutes. Silence is the default.

## 11. Words

Plain, dry, a little tired, like a notice pinned up by someone who has seen it before. No military role-play, no jokes in danger.

| Was | Now |
|---|---|
| scav | Wader |
| PMC | Runner (you are one too) |
| roubles, RUB | marks, mk |
| secure container | lockbox |
| killed / missing in action, run through | Lost, Left behind, Left early |
| Dorm A, Dorm B, keys 104 and 212 | Seamen's Hostel (north and south houses), Purser's key, Matron's key |
| Gas station | Chandlery |
| Warehouse 1, Warehouse 2, office | Cannery, Cold Store, Tally Office |
| Container yard, sheds | Freight Quay, Eel Huts |
| Power station, power switch | Pump House, sluice wheel |
| Old Checkpoint, Culvert, Crane Gap, Rail Yard Gate, Smuggler's Boat | Toll Arch, Storm Drain, Gantry Stair, Sluice Gate, Eelman's Punt |
| Vektor P9, Kord-9, VK-74, Boar-47, Strelok | Tern 9, Adder 9, Harrier, Boar, Heron |

Item ids in the code never change, so old saves load.

## 12. The test

Put a screenshot next to three good commercial top-down games on the store. If a stranger can point at ours as the hobby one within five seconds, it is not done.
