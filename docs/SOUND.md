# Sound

Every sound in Blarkov is made by code in `art/audio/` (numpy and scipy), with no samples, no downloads and no recordings, so all of it is original. Nobody has listened to it yet: it was measured and its spectrograms were read, and it needs real ears (see "What is not verified").

Direction comes from ART_BIBLE section 10: recorded-feeling, close and dry, no synthetic beeps. Guns are four layers (mechanism, crack, body, tail). Footsteps are by surface, gait and load. Places have wind, water on piles, gulls, rope and chain, a bell buoy, rain by surface and a power hum. Interface sounds are enamel, latch, stamp and cloth, never tones. Music is low bowed strings, harmonium and struck metal in D minor, used rarely.

## For the engine

Assets are in `app/src/main/assets/audio/<family>/` as OGG Vorbis, 44.1 kHz. Point sounds are mono; beds, music and IRs are stereo. **`assets/audio/cues.json` is the only list of what exists. Look names up there; never build a file name by hand.**

### cues.json

```
{
  "version": 1, "sampleRate": 44100,
  "weaponAlias": { "w_vk74": "harrier", ... },     // item id -> the name used in cue names
  "groups": { "gun.shot": { "bus": "sfx", "priority": 90, "maxVoices": 8, "normMode": "peak", "normLevel": -1.0,
                            "quality": 4.5, "loop": false, "stereo": false }, ... },
  "cues": { "gun.harrier.shot.near": {
      "group": "gun.shot",
      "files": ["audio/gun/gun_harrier_shot_near_0.ogg", ... x4],   // the variations; a single-variation cue has one file
      "loop": false, "channels": 1,
      "samples": [62866, ...],        // true length of each file in samples; cut to this (see decoding)
      "peakDb": -1.0, "lufs": -34.7, "gainDb": 12.3,
      "ref_m": 8 } }                  // meta added by the cue itself: ref_m, rt60_low, rt60_mid, trim_db ...
}
```

Cue names are dotted lower case and never change once the engine uses them. The weapon part of a gun cue is the alias: `w_p9` tern, `w_kord` adder, `w_rook` rook, `w_vk74` harrier, `w_kestrel` kestrel, `w_boar` boar, `w_strelok` heron.

### Playing

- **Variations**: pick at random, never the same file twice in a row (steps: alternate so left and right feet differ).
- **Decoding**: decode loops fully to PCM and loop in PCM. Vorbis can add or drop up to 128 samples at the ends, so cut every file to its `samples`. Loops are written with 512 extra samples of their own continuation and are periodic, so cutting to `samples` gives a seamless loop.
- **`gainDb` is history, not an instruction.** It is the gain the build applied to the raw synthesis to reach the file's level, so the file is already there (music files measure -22 LUFS integrated). Do not apply it again. The one level the engine adds for music is the meta key `play_db` (title and hideout 0, stings -3, `music.last3` -9); see `docs/SOUND_ENGINE.md`.
- **Levels**: files are levelled by group (peak for point sounds, LUFS for beds), so the engine only applies distance gain, bus gain and the sound/music sliders. Gun files are all at the same -1 dBTP; the engine attenuates by distance from `ref_m` (tiles at which the file is at its recorded loudness): near 8, far 80, indoor 6. Use inverse distance, rolled off by about 6 dB per doubling.
- **Voices**: each group has a `priority` and `maxVoices`. When full, steal the lowest priority, then the quietest, then the oldest.
- **Buses**: `sfx`, `foley`, `voice`, `world`, `ui`, `music`, each with one gain. While the player is hurt (Fx.PlayerHurt) duck `world` and `foley` by 6 dB for 0.8 s; while a `bell` plays duck everything but `bell` by 3 dB for 1.5 s.

### Which gun version

| Shooter | Listener | Distance (tiles) | Play |
|---|---|---|---|
| outside | outside | under 30 | `.near` |
| outside | outside | 30 to 120 | `.far` |
| outside | outside | over 120 | `dist.gun.*` by weapon class |
| inside | inside, same building | under 40 | `.indoor` |
| inside | outside, or the reverse | any | `.far`, low-passed (about 1.8 kHz outside to inside, 2.5 kHz inside to outside) |

The player's own shot uses `.near` or `.indoor` by where the player stands. Reload and mechanism cues use `.near` and fade out by about 20 tiles.

### Outside sounds heard indoors

Indoors, outside sounds lose their highs: filter the outside beds and distant sounds with a low-pass at about 1.2 kHz and drop them 6 dB. Room tone (`bed.int.*`) fades in. There are no separate indoor wind files, only `bed.wind.indoor`, which is the open bed low-passed and is listed to be built as its own file.

### Reverb bus

`ir.*` are wet-only impulse responses (the direct impulse is zeroed), for one convolver on a send. Send a copy of the sound to the convolver loaded with the IR of the room the listener is in (`estuary` outside, `street` between buildings, `brick`, `tin`, `timber`, `stairwell`). Each file is levelled to -1 dBTP, so scale the return by `-gainDb` from `cues.json` to restore its natural level relative to the dry sound, then by the send amount you want. `rt60_low` and `rt60_mid` (seconds) say how long to let it ring. Gun shot files already contain their own space (near, far, indoor), so do not send them to the convolver; send footsteps, doors, voices and other foley.

## Mix groups

| Group | Bus | Priority | Max voices | Levelled to | Loop |
|---|---|---|---|---|---|
| gun.shot | sfx | 90 | 8 | peak -1.0 dBTP | no |
| gun.mech | sfx | 72 | 6 | peak -4 | no |
| gun.dry | sfx | 78 | 2 | peak -8 | no |
| case | sfx | 28 | 6 | peak -12 | no |
| impact | sfx | 62 | 8 | peak -3 | no |
| miss | sfx | 82 | 4 | peak -5 | no |
| body.hit | sfx | 86 | 6 | peak -3 | no |
| body.fall | sfx | 66 | 4 | peak -5 | no |
| body.gear | foley | 40 | 4 | peak -14 | no |
| step | foley | 52 | 10 | -30 LUFS | no |
| gear | foley | 46 | 8 | -38 LUFS | no |
| voice.bark | voice | 76 | 4 | peak -6 | no |
| voice.player | voice | 96 | 2 | peak -6 | no |
| heart | voice | 60 | 1 | peak -6 | loop |
| bell | world | 100 | 2 | peak -2 | no |
| door | foley | 62 | 4 | peak -6 | no |
| box | foley | 56 | 3 | peak -8 | no |
| search | foley | 50 | 3 | peak -14 | no |
| item | foley | 47 | 4 | peak -12 | no |
| med | foley | 66 | 2 | peak -10 | loop / no |
| sluice | world | 88 | 2 | peak -3 | no |
| prop, ani | world | 34, 26 | 3 | peak -10 | no |
| dist.gun | sfx | 42 | 3 | peak -4 | no |
| ripple | sfx | 20 | 1 | peak -20 | no |
| bed.wind | world | 20 | 1 | -30 LUFS | yes |
| bed.water | world | 20 | 2 | -30 LUFS | yes |
| bed.rain | world | 22 | 2 | -28 LUFS | yes |
| bed.int | world | 18 | 1 | -34 LUFS | yes |
| bed.machine | world | 24 | 2 | -34 LUFS | yes |
| bed.far | world | 16 | 1 | -36 LUFS | yes |
| ir | world | 0 | 0 | peak -1 | no |
| ui | ui | 100 | 6 | peak -8 | no |
| ui.loop | ui | 100 | 1 | peak -14 | yes |
| music | music | 100 | 2 | -22 LUFS | no |

The source of truth for this table is `art/audio/groups.py`; `cues.json` carries the same numbers.

## Cue list

Generated from `art/audio/plan.py` and `assets/audio/cues.json` by `python art/audio/build.py --docs`, so the Built column cannot lie. Fx events that do not exist in `core/World.kt` yet are marked "planned": `Fx.Bark(actorId, x, y, kind)` (kinds SPOTTED, HEARD, LOST, RELOADING, HURT, ALLY_DOWN, SEARCHING, GIVE_UP, BREATHLESS), `Fx.Bell`, `Fx.SluiceOpen`.

<!-- cue-table:start -->
331 cue names planned in 9 sections; 331 built.

### Guns

| Cue | Group | Trigger | Var. | Versions | Built | Notes |
|---|---|---|---|---|---|---|
| `gun.{tern,adder,rook,harrier,kestrel,boar,heron}.shot.{near,far,indoor}` | gun.shot | Fx.Shot (near/far/indoor by listener rule below) | 4 | near, far, indoor | yes | Four layers per shot (mechanism, crack, body, tail), all baked into one file. Peak-normalised alike; the engine applies distance gain from ref_m. |
| `gun.{tern,adder,harrier,kestrel,boar,heron}.reload.{mag_out,mag_in,charge}` | gun.mech | Fx.ReloadBeat step MAG_OUT / MAG_IN / CHARGE | 3 | near only (the engine low-passes it for far) | yes | Beat times come from the weapon's reload animation; one file per beat. Each gun has its own mechanism (see Character below). |
| `gun.rook.reload.{shell_in,pump}` | gun.mech | Fx.ReloadBeat step SHELL_IN / PUMP | 3 | near, far | yes | Shell in repeats per shell; pump doubles as the cycling sound after a shot. |
| `gun.{tern,adder,rook,harrier,kestrel,boar,heron}.dry` | gun.dry | Fx.DryFire | 2 | near, far | yes | Hammer or striker on an empty chamber, no crack. |
| `gun.{tern,adder,rook,harrier,kestrel,boar,heron}.select` | gun.mech | weapon swap, safety | 2 | near | yes | Strap, grip and a small metal click. |
| `case.{c9,c12,c545,c556,c762,c762r}.{concrete,metal,timber,gravel,soft}` | case | Fx.Eject after delaySec (surface under the case) | 3 | near | yes | Brass or plastic bounce, two to three hops; shotgun hulls roll. `soft` covers mud and grass; water has no case sound. |

### Hits, misses, bodies

| Cue | Group | Trigger | Var. | Versions | Built | Notes |
|---|---|---|---|---|---|---|
| `impact.{mud,grass,gravel,concrete,timber,metal,shallow_water}` | impact | Fx.Impact by surface | 4 | near, far | yes | Hard surfaces also get a ricochet tail. No far version: the engine low-passes the near file. |
| `impact.{concrete,metal,gravel}.rico` | impact | Fx.Impact on hard surface, glancing | 3 | near | yes | Whine of a ricochet that falls in pitch as it leaves (a Doppler dive), kept short. |
| `miss.whiz.{pistol,rifle,shell}` | miss | Fx.NearMiss by weapon class | 3 | near | yes | Passes by in 150 ms; pitch drops after the closest point. |
| `body.hit.{head,thorax,stomach,limb}` | body.hit | Fx.Blood by Part (not blocked) | 4 | near, far | yes | Wet impact; head is a sharper crack. |
| `body.armor` | body.hit | Fx.Blood with blocked = true | 4 | near, far | yes | Plate or soft armor stopping a round. |
| `body.player.hurt` | voice.player | Fx.PlayerHurt | 3 | near | yes | Wordless grunt and breath cut; direction from fromAngle. |
| `body.fall.{back,front,side}.{soft,hard,wet}` | body.fall | Fx.BodyFall by fall and surface | 3 | near, far | yes | Soft = mud/grass, hard = concrete/timber/metal/gravel, wet = shallow water. |
| `body.gear.{light,heavy}` | body.gear | Fx.BodyFall load | 3 | near | yes | Rig and pack settling after the body. |

### Footsteps and gear

| Cue | Group | Trigger | Var. | Versions | Built | Notes |
|---|---|---|---|---|---|---|
| `step.{mud,grass,gravel,concrete,timber,metal,shallow_water}.{creep,walk,sprint}` | step | Fx.Footstep by surface and gait | 6 | near; far and indoor made by the engine filter | yes | Round-robin with no immediate repeat; left and right come from alternating variations. |
| `gear.step.{light,medium,heavy}.{creep,walk,sprint}` | gear | Fx.Footstep load (layered over the step) | 4 | near | yes | Straps, buckles and tin; heavier loads add metal. |
| `gear.strap` | gear | pick up a bag or weapon | 3 | near | yes |  |
| `voice.breath.{light,winded}` | voice.player | stamina state (loop) | 1 | loop | yes | Winded loop starts under 20 percent stamina. |
| `heart.beat` | heart | health under 30 percent or blacked limb | 1 | loop | yes | Rate follows health in the engine. |

### Voices (wordless)

| Cue | Group | Trigger | Var. | Versions | Built | Notes |
|---|---|---|---|---|---|---|
| `voice.{wader_a,wader_b,wader_c}.{spotted,heard,lost,reloading,hurt,ally_down,searching,give_up,breathless}` | voice.bark | Fx.Bark kind (planned event) | 2 | near, far | yes | Three Wader voices; wordless barks, rasps and breaths. |
| `voice.{runner_a,runner_b}.{spotted,heard,lost,reloading,hurt,ally_down,searching,give_up,breathless}` | voice.bark | Fx.Bark kind | 2 | near, far | yes | Two Runner voices, clipped and tight. |
| `voice.keeper.{spotted,hurt,laugh,death}` | voice.bark | Fx.Bark, boss | 2 | near, far | yes | The Lockkeeper, low and slow. |
| `bell.hand` | bell | Fx.Bell (planned) | 2 | near, far | yes | Hand bell; the one sound that carries across the whole map. |
| `bell.hand.far` | bell | Fx.Bell heard from across the water | 2 | far | yes | Same bell, highs gone, estuary slap. |

### Doors, containers, items

| Cue | Group | Trigger | Var. | Versions | Built | Notes |
|---|---|---|---|---|---|---|
| `door.{open,close,unlock,rattle}.{timber,metal}` | door | Fx.DoorEvent action | 3 | near, far | yes |  |
| `box.{open,close}.{jacket,duffle,crate,weapon_box,med_case,toolbox,file_cabinet,pc,safe}` | box | container opened or closed | 2 | near | yes | Closed by walking away or by the player. |
| `search.rustle.{cloth,metal,paper,wood}` | search | search in progress (loop per tick) | 4 | near | yes | One short rustle per search tick. |
| `search.reveal.{common,uncommon,rare,key}` | search | Fx.SearchReveal by value tier | 3 | near | yes | A soft tick; keys and rare items get a small chime of metal. |
| `item.{pick,drop}.{metal,cloth,paper,plastic,glass,wood,ammo}` | item | loot taken / dropped by item class | 3 | near | yes |  |
| `med.{bandage,kit,surgery}.loop` | med | Fx.HealStart (loops until HealEnd) | 2 | near | yes | Durations: 2.5 s, 4 s, 7 s. |
| `med.{bandage,kit,surgery}.done` | med | Fx.HealEnd completed | 2 | near | yes |  |
| `med.cancel` | med | Fx.HealEnd not completed | 2 | near | yes |  |
| `sluice.wheel.{turn,done}` | sluice | sluice wheel interaction | 2 | near, far | yes | Heavy iron wheel, rust squeal. |
| `sluice.open` | sluice | Fx.SluiceOpen (planned) | 1 | near, far | yes | Gate lifting then the water roar. |
| `power.on` | sluice | Fx.PowerOn | 1 | near, far | yes | Contactor, lamps and a motor ramp. |

### Place sounds

| Cue | Group | Trigger | Var. | Versions | Built | Notes |
|---|---|---|---|---|---|---|
| `bed.wind.{open,street,fret,indoor}` | bed.wind | region and mood | 1 | loop, stereo | yes | Open 24 s, the rest 20 s, all seamless. Street rings in the buildings' pipes and rattles loose tin; fret is mist (nothing above 2 kHz, drips); indoor is wind through a wall with a draught whistling under the door. |
| `bed.water.{piles,lap,river_far,drain,sluice_roar}` | bed.water | near water, per region | 1 | loop, stereo | yes | Piles: swell slapping timber on a six-second breath. Lap: three waves up a shingle shore. River far: all low. Drain: trickle in a tube. Sluice roar: wide and loud, the engine fades it with distance. |
| `bed.rain.{mud,grass,concrete,timber,water}` | bed.rain | Ebb Rain mood, by surface under the player | 1 | loop, stereo | yes | 16 s; each surface is its own drop model (mud plops, grass hush, concrete hiss, timber patter, water bubbles). |
| `bed.rain.roof_{tin,timber,bitumen}` | bed.rain | Ebb Rain, indoors under that roof | 1 | loop, stereo | yes | Tin clatters and rings, timber drums, felt is a dull pat over a loft boom at 125 Hz. |
| `bed.rain.drip` | bed.rain | indoor drips | 1 | loop, stereo | yes | Very quiet (-40 LUFS); a drop every second or two into a puddle in a hard room. |
| `bed.int.{brick,tin,timber,stairwell}` | bed.int | inside a room of that kind | 1 | loop, stereo | yes | Room tone, brick (34/68/103 Hz modes), tin (ringing sheets), timber (creaks, settling), stairwell (air up a long tube). Outdoor beds are filtered, not replaced. |
| `bed.machine.{hum_power,lamp_hiss}` | bed.machine | power on / near lamps | 1 | loop, stereo | yes | Hum is on 50 Hz multiples (a whole number of cycles in the 16 s loop); the lamp buzzes at 100 Hz with a flicker. |
| `bed.far.buoy` | bed.far | estuary side of the map | 1 | loop, stereo | yes | 30 s: runs of one to three bell strokes, long silences, low-passed by distance. |
| `ani.gull.{call,cry,wings}` | ani | ambient, random | 4 | near, far | yes | Call: three to six laughing notes. Cry: one long wail. Wings: four to seven strokes. |
| `prop.rope.{creak,slap}` | prop | ambient near moorings | 3 | near, far | yes |  |
| `prop.chain.{rattle,sway}` | prop | ambient near cranes | 3 | near, far | yes |  |
| `dist.gun.{single,burst,heavy,shotgun}` | dist.gun | Fx.Shot beyond 120 tiles | 4 | far | yes | Pure low rumble and crack, no mechanism. |
| `ripple.{near,far}` | ripple | distant gunfire from the creek | 2 | far | yes | Very quiet, for dread. |

### Interface

| Cue | Group | Trigger | Var. | Versions | Built | Notes |
|---|---|---|---|---|---|---|
| `ui.{plate.arrive,plate.leave,tick,latch.on,latch.off,stamp.deploy,stamp.extract,stamp.dead,cloth.swipe,tag,buy,sell,deny}` | ui | UI events | 2 | dry | yes | Enamel, latch, stamp, cloth; no tones, no beeps. |
| `ui.hit.{normal,head,armor,kill}` | ui | Fx.HitMarker | 2 | dry | yes | A short tick that you feel more than hear. |
| `ui.loop.{progress,extract}` | ui.loop | extract hold and progress | 1 | loop | yes |  |
| `raid.extract.done` | ui | extraction complete | 1 | dry | yes |  |

### Rooms (impulse responses for the reverb bus)

| Cue | Group | Trigger | Var. | Versions | Built | Notes |
|---|---|---|---|---|---|---|
| `ir.{estuary,street,brick,tin,timber,stairwell}` | ir | reverb bus, selected by the room the listener is in | 1 | stereo | yes | Not played; convolved. rt60 values are in cues.json under rooms. |

### Music

| Cue | Group | Trigger | Var. | Versions | Built | Notes |
|---|---|---|---|---|---|---|
| `music.{title,hideout}` | music | title screen, hideout | 1 | loop, stereo | yes | 105 s and 120 s, 48 bpm, D minor: a figure that returns, a build to one great bell, a silence. |
| `music.{deploy,extract,death}` | music | Fx deploy, extraction, death | 1 | stereo | yes | Stings of 6 s, 8 s and 10 s (the extraction swell grows, death ends in silence). |
| `music.last3.{base,pulse}` | music | last three minutes, two layers | 1 | loop, stereo | yes | 60 s each, same tempo and length: start together; base alone, pulse fades in as time runs out. Pulse is 4 dB under. |
| `music.last3` | music | last three minutes, one file | 1 | loop, stereo | yes | base + pulse already mixed, for an engine that plays one music file at a time. The raid audio asks for this one. |

<!-- cue-table:end -->

## Size

Built so far is about 3 MB. Estimated at completion: guns 7 x 3 x 4 files at about 14 KB = 1.2 MB, other gun and mechanism cues 1.5 MB, footsteps (21 cues x 6) 4 MB, gear 1 MB, impacts, bodies and cases 2 MB, voices 1.5 MB, doors, boxes, items, meds 1.5 MB, place beds about 5 MB, interface 0.5 MB, music about 2 MB, so roughly 20 MB, under the 25 MB limit. `build.py --check` fails if the manifest and the files disagree or the total passes 25 MB.

## How it is made

`art/audio/lib/` holds the tools: noise (white, pink, brown, shaped in the frequency domain so it is exactly periodic), filters, a modal bank for struck metal and wood, Karplus-Strong and a waveguide bowed string, Minnaert bubbles for water, grain clouds for gravel and rustle, a wind model, synthetic impulse responses (estuary, street, brick, tin, timber, stairwell), a seamless loop maker, a K-weighted loudness meter, a look-ahead true-peak limiter, an OGG writer and a checker. Cues are Python functions in `art/audio/cues/` registered with `@cue(name, group, variations)`. Random numbers are seeded from the cue name and variation index, so a build is repeatable and one variation changing does not change the others.

How a Harrier shot is built: a mechanism layer (hammer, bolt carrier as a stiff-bar tap, small metal modes), the crack (high-passed noise with the supersonic N-wave as its first millisecond and short ring modes), the body (the blast band-passed, plus a falling-pitch thump), and a tail. The near version is convolved with an open-estuary IR (a ground bounce, far-shore slaps at random times so they do not read as a rhythm, a thin low rumble). The far version is air-absorbed (highs die first), smeared, and put in a bigger estuary. The indoor version adds a body boost at 135 Hz and a brick room. Footsteps are one contact model per surface (concrete: knock, heel click, sole and grit; mud: suck and bubbles; metal: modal ring; and so on) with gait setting spacing and weight, and a separate gear layer by load.

### Character of the seven guns, and the weapon and body cues

All seven shots share one engine but each adds a signature layer and different numbers, so they differ in more than pitch: **Tern** thin flat pap, over in 80 ms; **Adder** open-bolt slam plus a wire stock buzzing against its hinge; **Rook** a pellet-cloud hiss and a long gas boom, tail about 480 ms; **Harrier** gas through the slots of a brass jacket (a short comb-filtered buzz and 2.9/4.7/7.2 kHz ringing); **Kestrel** hard thin crack and a buffer spring twanging near 175 Hz; **Boar** woody low thock of timber cheeks and a heavy carrier; **Heron** the sharpest crack, scope and bipod ringing, the longest roll. `art/audio/lib/character.py` measures this (octave-balance shape, low-band share, 30 dB tail, ringing peakiness, mechanism level) and `test_guns.py` fails if any two guns come closer than 1.3 "just audible" units or if the roles above stop holding. Shot files are levelled alike inside the group but carry a `trim_db` per gun (tern -6 dB up to rook and heron 0 dB), so the engine's distance gain keeps a pistol quieter than a shotgun.

Reload beats, dry fire and select are near-only (the engine low-passes them for far); each gun has its own mechanism sounds built from `lib/gunparts.py` (taps, friction scrapes with stick-slip, ratchets, loose rounds, cloth). Spent cases are modelled from six inharmonic tube modes per caliber with random excitation, bouncing on a surface-specific floor; `soft` is used for both mud and grass. The ricochet whine falls in pitch. Body hits keep most energy at 200 to 1100 Hz because phone speakers lose everything under about 150 Hz; the low thump under them is a felt cue more than a heard one. Nobody has listened to these on a speaker: they were built and judged by spectrogram, envelope and the measurements above.

## Place sounds and music

### The five moods

What each mood asks of the beds and one-shots (the engine's `RaidAudio.updateBeds` already does the bold lines; the rest is the intended mapping). Gains are the engine's drive values, not file levels; every bed is levelled by group (wind -30, water -30, rain -28, interior -34, machine -34, far -36 LUFS).

| Mood | Wind | Water | Rain | Far / ambient | Power |
|---|---|---|---|---|---|
| Low Tide | **open, 0.8** | piles and lap, loud: the water is out and slapping at the timbers | none | gulls often, buoy 0.4, rope and chain near their places | hum and lamps if the pump is on |
| Ebb Rain | **open, 0.6** | piles and lap, covered by rain | **bed by the surface under the player** (mud, grass, concrete, timber, water) and **by roof indoors** (tin, timber, bitumen) plus drips | gulls rarely, buoy 0.4 | as above |
| Fret | **`bed.wind.fret`, 0.45** | quiet, muffled | none | **no gulls** (mist), buoy 0.6 and the only far sound | as above, the lamps are the only thing you see |
| Last Light | open 0.65 | piles and lap | none | gulls, then fewer, buoy 0.4, lamps buzz as they come on | `power.on` can play at dusk |
| Dead Water | open 0.5 | quiet | none | **no gulls** (propose: they roost), the buoy, ripples of far gunfire for dread | hum and lamp buzz are the loudest steady things |

Indoors: the interior bed of the room (`bed.int.*`) replaces nothing, it sits under the filtered outdoor beds; wind is `bed.wind.indoor`.

### Music

Low bowed strings (a cello and a double bass), a harmonium and struck metal (a cast bell, a steel plate, a pipe, a wood knock) in D minor. One figure, "slack water", runs through all of it: A, D, F, E, D, answered by A, D, F, G, Bb and the Bb falling to A (the sigh). Each piece is that figure in a different state: **title** (105 s, 48 bpm) stillness, the figure alone, a chorale, a build to one great bell at bar 15, a bar of silence, a thin return; **hideout** (120 s) the same figure in a warm timber room, a lift to F major, near silence; **deploy** (6 s) plate strike, the sigh, a far bell; **extract** (8 s) cellos climbing D A D and the harmonium turning D major for a moment; **death** (10 s) one great bell, a harmonium chord that sags as its bellows die, a cello that stops, silence.

**Last three minutes.** Two 60 s loops of the same tempo (72 bpm, 18 bars): `music.last3.base` (a bass drone leaning D to Eb, harmonium clashes, plates, a bell across the seam) and `music.last3.pulse` (spiccato cello ostinato rising D, F, A, with struck ticks). They are meant to be started together and the pulse faded in as time runs out; the pulse carries `trim_db -4` and `pair_with: music.last3.base` in cues.json. Because the engine plays one music file at a time, `music.last3` is both already mixed. The engine must play it with `loop = true`: the file is a 60 s loop and the match lasts three minutes.

How the players sound human: every note gets random timing (cello 35 ms, bass 50 ms, harmonium 30 ms, metal 10 ms), vibrato that starts late, small slides into notes, bow changes that dip the level, bow rasp, and bowing pressure and speed that vary by note. The cello and bass are a physical waveguide model (`lib/synth.bowed`), checked for pitch by autocorrelation and corrected in cents. The harmonium is free reeds (wavetable with ranks at 8', 16', 4', celeste detune, a shared bellows pump that wobbles all pitches together, sag when the bellows empty, key thump and air). The bell is a minor-third bell (hum, prime, tierce, quint, nominal) with each partial doubled so it beats. Every piece goes through a synthesized room (`lib/room.py` kinds, plus a longer diffuse tail), and loops are rendered with their reverb tail folded back onto the start and filtered around the circle, so there is no seam to hear. A master EQ takes 5 dB off under 110 Hz and puts 5.5 dB over 700 Hz, because the notes live at 60-300 Hz and a phone speaker gives up there.

### What was measured

- Beds loop: the step across the seam is smaller than the 99.9th percentile of all other steps in the file for every bed and every loop piece except the 50 Hz hum, a pure tone where the OGG codec's edge makes it 1.6 times the largest other step (about -50 dBFS, inaudible).
- Surfaces differ: rain centroid mud < grass < concrete; the tin roof has 12 dB more top over bottom than the felt roof; the fret wind has nothing above 2 kHz; the far river is all low; hum peaks are on multiples of 50 Hz.
- The title theme swings 20 dB or more over its length, peaks at 67 % of it, has half a second that is nearly silent, and its last 5 s are half the level of the climax. Death ends in silence. Pitch classes are 93 % or more in D natural minor (the last-three base leans on Eb on purpose, 75 %).
- The notes in the rendered files (cello, bass, harmonium) fall within a few cents of equal temperament (D2 -2, A2 +6, F3 +3, G3 -2, E4 +1); bell and plate partials are inharmonic on purpose. The cello model's tuning is corrected to about 2 cents. The deploy plate is tuned (75 Hz fundamental) so its modes land on A and D, not G#.
- `art/audio/test_place.py` runs all of this (about a minute).

### Not verified

Nobody has heard any of it. Judged by spectrogram, loudness over time, pitch peaks and the tests only. The bell, harmonium and bowed string are physical-model synthesis and may sound thinner or more electronic than the plots suggest; the first thing to do with ears is the title theme and the death sting. The gulls are the weakest cues (a harmonic stack with formants; real gulls are rougher). Not checked on a phone speaker. `bed.machine.hum_power` is below 400 Hz almost entirely, which a phone cannot play; the harmonics at 150 to 500 Hz carry it there.

## Adding a cue

1. Add the name to `PLAN` in `art/audio/plan.py` (brace expansion is allowed) if it is not there. Names never change once used.
2. Write the function in the right file under `art/audio/cues/` and register it with `@cue("name", "group", variations=N, ref_m=..., trim_db=...)`. It returns a mono array (or stereo for stereo groups) at 44.1 kHz and uses only the `rng` it is given.
3. `python art/audio/build.py "name.*" --png art-build/audio` builds it, levels it to its group, writes the OGG, decodes it back, prints the measurements and draws a spectrogram. Read both.
4. `python art/audio/build.py --check`, then `python art/audio/build.py --docs`, then `python art/audio/test_audio.py`.
5. Run it through `tools/heavy.sh` if the machine is shared; builds are CPU only and take a few seconds per cue (guns about 6 s).

`meta` keys: `ref_m` (tiles), `trim_db` (offset from the group level), `lufs` or `peak_db` (override the group), `rt60_low`, `rt60_mid` (rooms). Anything else is copied into `cues.json` untouched.

## What is not verified

- Nobody has heard any of it. Measurements: crack attack under 1 ms on all Harrier versions, near/far/indoor spectra as designed (highs die first, far loses its top octaves), variations differ (wave difference 0.7, spectral 2.9 dB), concrete and the other surfaces each have their own spectrum and decay, and the wind bed loops without a seam (jump 0.6 times typical, head to tail within 0.2 dB). Whether it sounds good needs ears; guns in particular may need their blast and tail balance trimmed by ear.
- The engine is written (`docs/SOUND_ENGINE.md`), tested on the JVM, and driven on the test phone by a scripted drill that logs every cue it starts (`docs/SOUND_EVENTS.md`), and rendered offline and measured (`art/audio/scene_report.py`). The numbers above (ref_m, selection table, ducking) are implemented as proposed and checked by measurement, not yet heard in game.
- Most of the cue list below is planned, not built. The Built column says which.
