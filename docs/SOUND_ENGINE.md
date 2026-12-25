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
| `UiSounds` | `tick`, `thunk`, `rustle`, `latch`, `stamp`, `deny`, `buy`, `sell`, `pick`, `drop`; `feedback()` returns a `Feedback` for `ProvideFeedback(extra = ...)`. |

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

## Not verified

Nobody has heard it on a phone. Checked by tests on the JVM: levels, pan, ear delay, low-pass, start offset, loops, stealing and the 40-voice cap, no clipping with 40 full-scale voices, silence when idle, ducking, reverb tail, the command ring with four producers, the cue to event mapping, and that 40 voices with the reverb mix in under 15% of real time. Not checked: `AudioTrack` latency and underruns on a real device, `MediaCodec` decoding (needs a device), `VibrationEffect` strength, audio focus and headphone behaviour, and how loud and how balanced anything is against anything else.
