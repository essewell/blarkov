# Sound engine

Code in `app/src/main/java/com/blarkov/game/audio/`, tests in `app/src/test/java/com/blarkov/game/audio/`. It plays the cues in `docs/SOUND.md` from `assets/audio/cues.json` and replaces `raid/SoundFx.kt`.

## Pieces

| File | What it does |
|---|---|
| `Mixer` | Software mixer, plain Kotlin, runs on the audio thread. Float stereo, 40 voices with group limits, priority and stealing, per-voice gain, equal-power pan with up to 0.66 ms of ear delay, two-pole low-pass, a send to one reverb, loops, a delay start (speed of sound), per-bus ducking, a muffle (everything but interface and music), a short ear ring, two music decks, a soft limiter. Producers (game thread, UI thread) write to a lock-free ring of 2048 commands; the audio thread drains it once per 256-frame block. Nothing allocates in `render`. |
| `Reverb` | Eight-line feedback delay network with a Householder matrix, damping in each loop, fractional lines so a change of room glides. Presets follow the `ir.*` rt60 values: estuary, street, brick, tin, timber, stairwell. |
| `Spatial`, `Occlusion` | Distance curves (flat to a reference distance, then 1/d), air absorption, wall loss, pan, speed of sound. Occlusion walks the map between listener and source, counts walls (thick ones count more), 260 steps of work per frame, then falls back to a cache and to an indoor/outdoor guess. |
| `Place` | Which room the player is in (timber, tin, brick, stairwell, street, estuary) from the nearest walls and the roof size. |
| `Manifest`, `Cues`, `SampleBank` | Reads `cues.json`. A missing cue logs once and stays silent. Variations never repeat back to back (steps prefer odd or even by foot). OGG is decoded once on a loader thread (`MediaCodecDecoder`); least recently used cues are dropped over 96 MB. |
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

Debug builds (`FLAG_DEBUGGABLE`; release builds compile the same code but never take the branch) write to logcat, tag `BlarkovAudio`: one line per sound started (`play <cue> gain= pan= lp= send= delay= bus= voices= stolen= id=`), `skip <cue> <reason>` once per cue and reason (`not decoded yet`, `background`, `no audio focus`), `music ...`, `vibe <pattern> <ms> amp= setting= sent|off by the setting|...`, and focus and headphone events.

`--es sounddrill all|guns|hits|people|world|player` on a debug launch of the raid scene (`am start -n com.blarkov.game.audio/com.blarkov.game.MainActivity --es scene raid --ez god true --es sounddrill guns --ef x 4.5 --ef y 14.5`) runs `SoundDrill`: it moves the player to real Brackwater places (open road, two rooms of the Chandlery, the Cold Store behind a steel door, the Pump House, the far corner for 122-tile shots, one spot per kind of ground) and injects the `Fx` events a raid makes, one `DRILL <step>` marker before each, then the engine's own lines and a `drill-event ... plays=N d= walls=` line. It waits while the sample bank is still decoding. `python art/audio/drill_report.py drill_*.log` turns the logs into the table in `docs/SOUND_EVENTS.md`. The same drill runs on the JVM in `SoundCoverageTest` (every step makes a sound unless it is on the list of deliberate silences, every built cue is played by something, every `Haptics` pattern is reached, music is under the effects, settings survive a restart).

`adb shell am broadcast -p com.blarkov.game.audio -a com.blarkov.audio.<FOCUS_LOSS|FOCUS_GAIN|NOISY|STATE|VIBRATION --ef level 0.5>` (debug builds) stand in for a phone call, the end of it, pulled headphones, a state dump, and the Vibration setting.

## Focus, headphones, settings, vibration

- Losing audio focus for good or for a moment (a call, another player): the mixer is stopped, the output thread waits (no `AudioTrack` writes), and the raid opens its pause plate (`AudioEngine.onInterrupt`). Ducking requests only lower the master to 30%. `Go on` asks for focus again (`retakeFocus`), and `AUDIOFOCUS_GAIN` brings sound back by itself.
- `ACTION_AUDIO_BECOMING_NOISY` (headphones pulled): master to 0 at once, back over 1.5 s, and the same pause.
- Going to the background stops the mixer and the music and lets go of focus; coming back starts the track again.
- The three sliders reach the engine as soon as `Settings` changes (`MainActivity` copies them to `AudioSettings`, which writes `blarkov_settings`); effects drives every bus but music, music drives the music bus, the lowest notch is silence. Menu vibration now goes through `Haptics` too, so the Vibration slider governs it (the platform call it replaced ignored the setting).

## Offline scenes

`./gradlew testDebugUnitTest -Pblarkov.soundRender=<folder>` (needs `ffmpeg` on the PATH) renders three raid scenes through the real `RaidAudio` and `Mixer` to WAV, each three times: everything, background only, events only. `python art/audio/scene_report.py <folder>` prints loudness, peak, clipping and stolen voices per scene, and for every event how far its loudest frame stands over the average background in the octave bands it uses.

## Not verified

Nobody has heard it on a phone. Checked by tests on the JVM: levels, pan, ear delay, low-pass, start offset, loops, stealing and the 40-voice cap, no clipping with 40 full-scale voices, silence when idle, ducking, reverb tail, the command ring with four producers, the cue to event mapping, and that 40 voices with the reverb mix in under 15% of real time. Not checked: `AudioTrack` latency and underruns on a real device, `MediaCodec` decoding (needs a device), `VibrationEffect` strength, audio focus and headphone behaviour, and how loud and how balanced anything is against anything else.
