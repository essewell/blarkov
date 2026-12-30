# Sound engine

Code in `app/src/main/java/com/blarkov/game/audio/`, tests in `app/src/test/java/com/blarkov/game/audio/`. It plays the cues in `docs/SOUND.md` from `assets/audio/cues.json` and replaces `raid/SoundFx.kt`.

## Pieces

| File | What it does |
|---|---|
| `Mixer` | Software mixer, plain Kotlin, runs on the audio thread. Float stereo, 40 voices with group limits, priority and stealing, per-voice gain, equal-power pan with up to 0.66 ms of ear delay, two-pole low-pass, a send to one reverb, loops, a delay start (speed of sound), per-bus ducking, a muffle (everything but interface and music), a short ear ring, two music decks, a soft limiter. Producers (game thread, UI thread) write to a lock-free ring of 2048 commands; the audio thread drains it once per 256-frame block. Nothing allocates in `render`. |
| `Reverb` | Eight-line feedback delay network with a Householder matrix, damping in each loop, fractional lines so a change of room glides. Presets follow the `ir.*` rt60 values: estuary, street, brick, tin, timber, stairwell. |
| `Spatial`, `Occlusion` | Distance curves (flat to a reference distance, then 1/d), air absorption, wall loss, pan, speed of sound. Occlusion walks the map between listener and source, counts walls (thick ones count more), 260 steps of work per frame, then falls back to a cache and to an indoor/outdoor guess. |
| `Place` | Which room the player is in (timber, tin, brick, stairwell, street, estuary) from the nearest walls and the roof size. |
| `Manifest`, `Cues`, `SampleBank` | Reads `cues.json`. A missing cue logs once and stays silent. Variations never repeat back to back (steps prefer odd or even by foot). OGG is decoded once on a loader thread (`MediaCodecDecoder`); every one-shot is preloaded and kept; only beds are given back (when the beds hold more than the budget, idle ones first; all of them when a raid ends). See "Memory" below. |
| `AudioEngine` | One per app. Owns the track thread (`AudioTrack`, low latency, urgent audio priority, buffer grows after an underrun), audio focus, pause in the background, soft restart after headphones are unplugged, music streaming (`MusicStreamer`), settings to bus gains. |
| `RaidAudio` | `consume(world, dt)`: turns `World.fx` into sounds, plus beds, breath, heartbeat, reverb by place, ducking, haptics. |
| `Haptics`, `AudioSettings` | `VibrationEffect` with amplitude where the phone has it, scaled or off. Settings live in SharedPreferences `blarkov_settings`: `audio_effects`, `audio_music`, `audio_vibration` (0 to 1). |
| `UiSounds` | `tick`, `thunk`, `rustle`, `latch`, `stamp(kind)`, `deny`, `buy`, `sell`, `tag`, `leave`, `pick(item)`, `drop(item)`, `progress(on)`; `feedback()` returns a `Feedback` for `ProvideFeedback(extra = ...)`. |

## Using it

```kotlin
val engine = AudioEngine.get(context)       // BlarkovApplication already does this and tells it when the app is visible
val raid = engine.raid(world)               // RaidView
raid.consume(world, STEP_SEC)               // after each simulation step, before fx.clear()
raid.close()                                // when the raid view goes away
val ui = UiSounds(engine, engine.cues)      // menus
engine.settings.effects = 0.5f              // settings screen: effects, music, vibration
```

## Rules it follows

- Own shots play the near (or indoor) file at once. Other people's shots: outside to outside under 30 tiles is `near`, 30 to 120 is `far`, beyond that `dist.gun.*` when built (else `far`); inside to inside under 40 tiles is `indoor`; across a wall it is `far` low-passed (1.8 kHz heard inside, 2.5 kHz heard outside). They arrive d/343 s late.
- Gunfire ducks the world bus (beds, ambience); a shot under 6 tiles away with no wall between rings the ears; five indoor shots of your own do the same.
- Hurt ducks world and foley by 6 dB for 0.8 s; the bell sits on the interface bus and ducks everything else by 3 dB for 1.5 s.
- Beds crossfade by place, weather, water near, and power. Beds not built yet are skipped.
- Haptics: own shots by gun, hurt, heavy steps, searching, exit done, hit markers.

## Music level

`MusicStreamer` plays a music file at `0.9 x 10^(play_db / 20)`. `play_db` is a meta key in `cues.json` (set in `art/audio/cues/music.py`): title and hideout 0, the stings (deploy, extract, death) -3, `music.last3` -9. It is **not** `gainDb`. `gainDb` is the gain the build applied to the raw synthesis to reach the file's level; the files in the game are already at -22 LUFS integrated (measured, all six), so applying `gainDb` again would double-count (title would land at -32 LUFS, death at -41). In a raid the beds, steps and weather sit at -30 to -36 LUFS, so the last three minutes of music at -22 would have been the loudest thing on the phone: `play_db -9` brings it to about -32 LUFS, under the guns and over the quietest beds. Menus stay at -22 on purpose, nothing competes there. A test pins the numbers (`musicSitsUnderTheEffectsInARaid`).

## Debug trace and the drill

Debug builds (`FLAG_DEBUGGABLE`; release builds compile the same code but never take the branch) write to logcat, tag `BlarkovAudio`: focus and headphone events, `music ...`, `skip <cue> <reason>` once per cue and reason (`not decoded yet`, `background`, `no audio focus`) and `state ...` always; but the lines per sound (`play <cue> gain= pan= lp= send= delay= bus= voices= stolen= id=`, `begin`, `event`, `vibe <pattern> <ms> amp= setting= sent|off by the setting|...`) only while a drill runs or when the launch has `--ez audiotrace true`. Before that gate a debug raid wrote about 8,300 lines a phone visit and drowned everything else in logcat.

`--es sounddrill all|guns|hits|people|world|player` on a debug launch of the raid scene (`am start -n com.blarkov.game.audio/com.blarkov.game.MainActivity --es scene raid --ez god true --es sounddrill guns --ef x 4.5 --ef y 14.5`) runs `SoundDrill`: it moves the player to real Brackwater places (open road, two rooms of the Chandlery, the Cold Store behind a steel door, the Pump House, the far corner for 122-tile shots, one spot per kind of ground) and injects the `Fx` events a raid makes, one `DRILL <step>` marker before each, then the engine's own lines and a `drill-event ... plays=N d= walls=` line. It waits while the sample bank is still decoding. `python art/audio/drill_report.py drill_*.log` turns the logs into the table in `docs/SOUND_EVENTS.md`. The same drill runs on the JVM in `SoundCoverageTest` (every step makes a sound unless it is on the list of deliberate silences, every built cue is played by something, every `Haptics` pattern is reached, music is under the effects, settings survive a restart).

`adb shell am broadcast -p com.blarkov.game.audio -a com.blarkov.audio.<FOCUS_LOSS|FOCUS_GAIN|NOISY|STATE|VIBRATION --ef level 0.5>` (debug builds) stand in for a phone call, the end of it, pulled headphones, a state dump, and the Vibration setting.

## Memory

The sample bank is the biggest thing on the Java heap. Measured on the test phone (debug build, hprof after three pilot raids and a forced collection): 102 MB of the 132 MB live were `short[]` PCM; a long raid that wakes every bed reached 185 MB.

- One-shots (66 MB of PCM for 331 cues: guns, steps, barks, cases) are decoded at start and kept, so nothing is silent the first time it is wanted.
- Beds (79 MB if all were loaded, 2.7 to 5 MB each) load on demand and are the only thing evicted. The budget for what beds may hold is `min(48 MB, maxMemory / 8)` (`SampleBank.budgetFor`), so a 192 MB heap gives 24 MB and a `largeHeap` one 48 MB (the test phone's is 576 MB, so 48); over it, beds idle for 600 frames go first. The one-shots are not counted: they stay whatever the budget is. The clock is the raid's frame counter, so it stands still in menus: `RaidAudio.close()` therefore calls `releaseBeds()`, and a raid after a raid starts with only one-shots resident. The beds every start wants (`RaidAudio.FIRST_BEDS`) are asked for when the raid is created, while the map loads.
- `am broadcast -p <pkg> -a com.blarkov.audio.STATE --ez gc true` collects, then prints `bank=<MB> budget=<MB> decoded= evicted= missed= heapUsed= heapMax=`. `missed` counts `pick`s that found nothing decoded (the sound that would have been late).
- Real out-of-memory: `RaidView.run()` catches the `Throwable`, calls `onBroken`, and `MainActivity.raidBroke()` puts the kit back and the title says so.

## Focus, headphones, settings, vibration

- Losing audio focus for good or for a moment (a call, another player): the mixer is stopped, the output thread waits (no `AudioTrack` writes), and the raid opens its pause plate (`AudioEngine.onInterrupt`). Ducking requests only lower the master to 30%. `Go on` asks for focus again (`retakeFocus`), and `AUDIOFOCUS_GAIN` brings sound back by itself.
- `ACTION_AUDIO_BECOMING_NOISY` (headphones pulled): master to 0 at once, back over 1.5 s, and the same pause.
- Going to the background stops the mixer and the music and lets go of focus; coming back starts the track again.
- The three sliders reach the engine as soon as `Settings` changes (`MainActivity` copies them to `AudioSettings`, which writes `blarkov_settings`); effects drives every bus but music, music drives the music bus, the lowest notch is silence. Menu vibration now goes through `Haptics` too, so the Vibration slider governs it (the platform call it replaced ignored the setting).

## Offline scenes

`./gradlew testDebugUnitTest -Pblarkov.soundRender=<folder>` (needs `ffmpeg` on the PATH) renders three raid scenes through the real `RaidAudio` and `Mixer` to WAV, each three times: everything, background only, events only. `python art/audio/scene_report.py <folder>` prints loudness, peak, clipping and stolen voices per scene, and for every event how far its loudest frame stands over the average background in the octave bands it uses.

## Checked, and on what

Nobody has heard it. What was measured instead, on 25 December:

- **On the test phone (the shared software-graphics emulator, debug build), by log.** The five drills (`guns`, `hits`, `people`, `world`, `player`) inject 377 events; 364 started a sound at the distance and wall count the table in `docs/SOUND_EVENTS.md` shows, 13 did not: eleven are silent by design (out of earshot, a keeper has no word for reloading or giving up, the player's own gasp is the breath loop, a heap on the ground has no lid, aborting an extraction only stops its loop, `Fx.GiveUp` comes with its own dropped gun and bark) and two were the bell, which the bank had evicted (fixed, see below). Every cue in `cues.json` is played by something or is on the short list in `SoundCoverageTest` (the two menu tracks come from `MainActivity`; the two layers of the last minutes are only sources of `music.last3`; `bed.int.stairwell` needs a room Brackwater has none of).
- **Memory, on the phone (25 December, after the bank rework).** Three autopilot raids, then a forced collection: Java heap 55, 79, 84 MB (132 MB on the old build); hprof of the third: 68.7 MB of `short[]`, 868 samples all in the bank, none held by the mixer. Beds in a drill reach 36 to 46 MB of the 48 MB budget with none evicted; after a raid the bank holds only the 65 MB of one-shots. The `guns` and `hits` part of the `all` drill (171 steps up to the wader's barks) made sound at every step with no `NOT DECODED`; `world` ran to its end: 74 events, 69 sounded, the 5 silent are the ones on the list (`box.open/close.LOOSE`, `box.open/close.GROUND`, `extract.aborted`). `weather` ran through the five moods and the places `ESTUARY`, `STREET`, `BRICK`, `TIN` (each bed started once, a `not decoded yet` skip only the first time a bed was asked for); it was cut off at 470 s, before the rain surfaces. `people` and `player` were not rerun on this build.
- **Focus and headphones, on the phone.** `FOCUS_LOSS`: the raid opens its pause plate (screenshot), the output thread stops writing, new sounds are refused (`skip ... no audio focus`); `FOCUS_GAIN`: sound is back; `NOISY`: master to 0 and back over 1.5 s, pause plate. The broadcasts stand in for a real call and real headphones; neither was tried for real.
- **Settings, on the phone, through the real settings screen.** Sound to Off, Music to Half, Vibration to Off: the engine saw `effects=0.0 music=0.5 vibration=0.0` at once, `blarkov_settings.xml` held the same, and after a force-stop and relaunch the sliders and the engine still did. Vibration 1.0, 0.0 and 0.5 sent, refused (`off by the setting`) and halved the pattern amplitude (`amp=228` to `amp=114`). The emulator has a vibrator service; whether a real motor feels right is not known.
- **Vibration patterns.** All of `HapticOut` is reached (`SoundCoverageTest.everyVibrationPatternIsReachable`): seven guns, hurt, heavy step, search, exit done, hit and kill, tick, thunk (menus, stamps).
- **Offline scenes** (`art/audio/scene_report.py`): no clipping, no stolen voices, no dropped commands, at most 12 voices.

| Scene | Integrated LUFS | Loudest 3 s | Peak dBFS | Clipped | Stolen | Dropped | Most voices |
|---|---|---|---|---|---|---|---|
| hostel_inside | -33.8 | -28.4 | -6.4 | 0 | 0 | 0 | 9 |
| low_tide_quiet | -31.2 | -24.0 | -3.8 | 0 | 0 | 0 | 11 |
| rain_last3 | -29.5 | -23.2 | -3.8 | 0 | 0 | 0 | 12 |

| Scene | Event | Loudest frame over background average (dB) | Best octave band over background (dB) | Verdict |
|---|---|---|---|---|
| hostel_inside | enemy shot outside 15 tiles | +10.0 | +11.5 | stands out |
| hostel_inside | enemy shot next room | +26.3 | +29.1 | stands out |
| hostel_inside | enemy steps next room 6 tiles | +14.4 | +17.0 | stands out |
| hostel_inside | warning bark next room | +8.0 | +18.0 | stands out |
| hostel_inside | door rattle | +10.6 | +18.5 | stands out |
| low_tide_quiet | enemy shot 20 tiles | +14.5 | +26.2 | stands out |
| low_tide_quiet | enemy steps behind 4 tiles | +15.7 | +21.1 | stands out |
| low_tide_quiet | warning bark 14 tiles | +13.4 | +26.0 | stands out |
| low_tide_quiet | enemy steps sprinting 15 tiles | +12.7 | +15.3 | stands out |
| low_tide_quiet | own shots | +33.9 | +38.4 | stands out |
| rain_last3 | enemy shot 20 tiles | +16.2 | +25.9 | stands out |
| rain_last3 | enemy shot 45 tiles | +4.3 | +10.2 | stands out |
| rain_last3 | own shots | +22.9 | +35.7 | stands out |
| rain_last3 | enemy steps behind 4 tiles | +13.8 | +28.3 | stands out |
| rain_last3 | warning bark 14 tiles | +4.2 | +16.9 | stands out |
| rain_last3 | enemy steps creeping 10 tiles | -3.9 | +3.6 | easy to miss |
| rain_last3 | enemy shot 90 tiles | +6.6 | +11.6 | stands out |
| rain_last3 | hurt | +13.7 | +18.7 | stands out |

How to read the second table: the loudest 46 ms frame of the event, alone, against the average of everything else (beds, music, gulls, ropes) in the same window, per octave band for the bands the event really uses. Under 3 dB it is masked, 3 to 6 easy to miss, over 6 stands out. Enemy shots, steps behind the player at 4 tiles, and the warning bark all stand out in rain with the last-three-minutes music running; so does the shot across a wall. Creeping steps at 10 tiles over gravel in rain are easy to miss, which is the point of creeping.

What changed because of these checks: music was 9 dB too loud in the last three minutes (`play_db`); the sample bank evicted one-shots under memory pressure (the bell, a gun nobody had fired yet), so the first time they were wanted they were silent; now only beds are evicted. Menus were vibrating through the platform call, ignoring the Vibration slider. A permanent focus loss left the game silent for good; `Go on` now asks for focus again. A bot's breathless bark, the keeper's voices, the sluice wheel, power on, the far bell, drain and ripples had no sound or the wrong one.

## Not verified

- Nobody has heard any of it, on a phone or anywhere. Levels are numbers from the offline scenes, not judgement.
- `AudioTrack` latency and underruns on a real phone; `MediaCodec` decoding speed on one. On the emulator the whole preload (88 MB of PCM) took 126 to 173 s with other jobs running; a raid started straight after launch would have no steps or shots for that long. On a phone it should be several times faster and the preload starts with the app, but this was not measured. `SampleBank` decodes what a raid asks for first, so the first seconds are the risk.
- A real call, real headphones, a real vibration motor (strength, feel).
- The sound scenes are three scripted scenes, not a recorded raid. The automatic raid on the phone still ended early the last time it was tried, so no natural 20-minute run was listened to or logged.
- `bed.int.stairwell` and any room the map does not have.
- Whether a bed asked for the first time in a raid arrives late on a real phone: on the test phone the first `bed.*` of a raid is `not decoded yet` for a moment, then plays; the start-up beds are decoded while the map loads, but nobody timed it.
- The drills ran with the debug scene's defaults (effects 1.0, music 0.8); other settings were checked by state, not by measuring the output.
