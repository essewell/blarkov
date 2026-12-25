# Blarkov

A top-down extraction shooter for Android, played offline in landscape. You go into Brackwater, a flooded river town, with what you can afford to lose. You search, fight or sneak, carry too much, and get out before the tide takes the 25 minutes you have. What you bring home pays for the next raid. If you die, you lose what you carried.

Everything in it is made for it: every picture, sound and piece of music comes from the scripts in this repository (see [How the art and sound are made](#how-the-art-and-sound-are-made) and [CREDITS.md](CREDITS.md)). There is no network access, no account, no ads and no shop.

![The title: a lock keeper in a boat with a lantern](docs/progress/readme-title.jpg)
![The cottage you come home to](docs/progress/readme-hideout.jpg)
![A raid at Low Tide](docs/progress/readme-raid.jpg)
![A raid at night](docs/progress/readme-night.jpg)
![Searching a crate](docs/progress/readme-loot.jpg)
![The Lockkeeper](docs/progress/readme-boss.jpg)

The pictures are made with `tools/capture.sh` and put in `docs/progress/`. See [docs/progress/README.md](docs/progress/README.md).

## Install on your phone

You need Android 8.0 or newer and a phone that supports OpenGL ES 3.0. The APK is about 90 MB.

Every push to `main` builds the app and publishes it as `blarkov.apk` on the [latest release](https://github.com/essewell/blarkov/releases/tag/latest).

1. On your phone, open the [latest release](https://github.com/essewell/blarkov/releases/tag/latest) in Chrome and tap **blarkov.apk** to download it.
2. Open the downloaded file. Android asks to allow installs from Chrome: tap **Settings**, turn on **Allow from this source**, then go back.
3. Tap **Install**. If Play Protect warns about an unknown app, tap **More details**, then **Install anyway**.
4. To update, download and install the new `blarkov.apk` the same way. It installs over the old version and keeps your save.

Your save lives on the phone only. Uninstalling the game deletes it.

## How to play

### The raid

- **Left thumb** walks. Push the stick to its rim to run; running uses stamina, and being heavy tires you faster.
- **Right thumb** aims. Push it past the dashed ring to fire. If you would rather keep that thumb still, hold **Fire** on the left edge and use the right thumb only to aim.
- **Crouch** (left edge) slows you to a creep, tightens your aim and makes you harder to spot.
- **Reload**, **Heal** (uses a bandage or medkit) and **Swap** (to the other weapon) are on the right edge; **Single** or **Auto** changes the fire mode on guns that have one.
- **Bag** (bottom) opens your inventory. Next to it, one button at a time names what you can do here: *Open door*, *Search crate*, *Loot* a body, *Turn sluice wheel*, *Pay* at the boat.
- Searching a box takes time and shows what is in it as it is found. Tap an item to take it. Heavy bags slow you and tire you.
- Top of the screen: the clock (the tide rises in it), the exits and which way they lie, your ammunition, the **Chart** and **Pause**. Back also pauses.
- You can't see your own position on the chart. Learn the place.

To leave, walk into an exit and stay in it for 7 seconds. Five ways out exist: the Toll Arch and the Gantry Stair are always open, the Storm Drain only in some raids, the Sluice Gate once the wheel in the Pump House has been turned, and Eelman's Punt for 7,000 marks. The Chart shows which are open.

Every raid has one of five moods: Low Tide (clear, you can be seen a long way), Ebb Rain (sounds carry less), Fret (fog: you hear them before you see them), Last Light (the lamps are lit) and Dead Water (dark; whoever is in there has a torch).

### The result

Leaving alive is *Got out*. Leaving within the first 7 minutes with little done is *Left early*, and pays less. Dying is *Lost*, and running out the clock or leaving through the pause menu is *Left behind*: in both you lose everything you carried except what is in your **lockbox**, which always comes home. If you lose your very first raid, Gravik fishes your things out for you. He won't again.

### The cottage

Between raids you are in the lock cottage.

- **Stash** keeps everything you own and sets your loadout: weapon, sidearm, helmet, armor, rig, backpack, pockets and the lockbox. **Go to Brackwater** takes you to the deploy table, which shows what you stand to lose, the forecast the radio can tell you, and warnings (no weapon, no rounds, overloaded).
- **Traders**: Gravik, Mira and The Broker buy and sell, and each hands out tasks (leave alive, search 6 containers in the Chandlery, bring back bandages, and so on). Tasks are counted in the raid and kept only if you get out, except kills. Each also has a standing order that renews after every raid.
- **Stations** in the room can be built up to level 3 with marks and parts you bring home: the shelves (more stash), the strongbox (bigger lockbox), the bench (mends armor, packs rounds), the stove (a meal: more stamina next raid) and the radio (tells you the weather, which chance exits are open and whether the Lockkeeper is out).
- **Chart** is the tide chart of Brackwater, with the exits marked. **Settings** has sound, music, vibration, shake, left-handed layout, HUD size and hints.

### The Lockkeeper

He still keeps the sluices for an Authority that has gone. From your third raid he walks in three raids of ten, and always while you hold the task *Slack water*. He lives at the Pump House with two hands, walks and never runs, and has heavy plates under his coat. When he sees you, or hears a shot, he rings a handbell that every keeper hears. Hurt, he falls back into the Pump House; badly hurt, he opens the sluice and the lamps go out. He carries the Lock key and the Tide book. Waders are nervous and loud, Runners are quiet and patient; neither is half as dangerous as he is.

## Build and test

You need JDK 17 and the Android SDK (platform 36; Android Studio installs both). The Gradle wrapper does the rest.

```bash
./gradlew assembleDebug testDebugUnitTest     # debug APK: app/build/outputs/apk/debug/app-debug.apk, and the JVM tests
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- `./gradlew assembleDebug -PappSuffix=.yourname` builds a private copy that installs beside the real game as "Blarkov yourname", with its own save. Never install a test build over `com.blarkov.game`.
- The rules (`core/`) are plain Kotlin with JVM unit tests in `app/src/test`; there is nothing to run on a phone for them. A save written by any earlier version must keep loading: the format starts with `BLARKOV1` (`core/Save.kt`).
- `./gradlew testDebugUnitTest -Pblarkov.balance=true` plays 300 simulated raids per kit and prints a report ([docs/BALANCE.md](docs/BALANCE.md)).
- GitHub Actions (`.github/workflows/android.yml`) runs `assembleDebug testDebugUnitTest` on every push and pull request.

### Looking at a scene without playing to it

A debug build opens any screen or staged raid from the command line. Release builds ignore this, and a debug launch never reads or writes your save.

```bash
adb shell am start -n com.blarkov.game/com.blarkov.game.MainActivity --es scene raid --es mood rain --ei seed 7 --ez god true
```

Scenes: `title hideout stash traders deploy tasks settings chart raid loot death extract result lineup`. Options and what they do: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), "Debug launch". `bash tools/capture.sh <folder>` runs a fixed set of them on an emulator and writes small JPEGs and a contact sheet; the header of the script says what it needs.

## How the art and sound are made

Nothing is drawn or recorded by hand. Scripts make it all, are committed beside what they make, and can be run again.

- **Sprites, icons, props, the map, the title and cottage pictures** are modelled and lit in Blender 5.3 by Python scripts in `art/`, rendered flat (colour and surface normals), packed by `tools/pack-sprites.py` into atlas pages in `app/src/main/assets/sprites`, and lit again in the game by OpenGL ES shaders. The map is baked from the Kotlin map (`tools/export-map.sh` writes `art/map/brackwater.json`) into chunks in `assets/map`.
- **People** are stacks of rendered layers (legs, torso, arms, hands, gun, head) that follow every animation. **Interface pictures** are rendered scenes cut into layers.
- **Sound and music** are synthesised by Python (NumPy and SciPy) in `art/audio/` from noise, resonators and synthesised rooms, and encoded to Ogg Vorbis with FFmpeg. About 330 cues, no samples.

Needed: Blender 5.3 (set `BLENDER` to its path), Python 3.12 with `numpy`, `scipy` and `pillow`, and `ffmpeg` on the PATH. The commands for each part are in [art/README.md](art/README.md); the look is fixed in [docs/ART_BIBLE.md](docs/ART_BIBLE.md) and the sound in [docs/SOUND.md](docs/SOUND.md).

```bash
python tools/pack-sprites.py          # art/sprites and art/icons -> app/src/main/assets
python art/audio/build.py --check     # verify the sound files and their size budget
python art/audio/build.py "gun.harrier.*"   # rebuild some cues
```

## Where things are

| Path | What |
|---|---|
| `app/src/main/java/com/blarkov/game/core/` | the rules: simulation, map, bots, items, economy, tasks, save. Plain Kotlin, no Android |
| `.../render/` | OpenGL ES 3.0 renderer: atlas, map chunks, lights, sight, weather, people |
| `.../audio/` | mixer, voices, ambience, music, haptics |
| `.../raid/` | a raid's session, HUD, loot panel, pause |
| `.../ui/` | title, cottage, stash, traders, deploy, results, settings |
| `app/src/main/assets/` | sprites, map chunks, interface pictures, sound, item icons, licence texts |
| `art/` | the Blender and Python scripts that make all of it |
| `tools/` | packer, map export, test phone, capture, build queue and landing scripts |
| `docs/` | [CONTENT](docs/CONTENT.md) (what the game contains), [ARCHITECTURE](docs/ARCHITECTURE.md), [ART_BIBLE](docs/ART_BIBLE.md), [SCREENS](docs/SCREENS.md), [SOUND](docs/SOUND.md), [BALANCE](docs/BALANCE.md), [PERF](docs/PERF.md) |

## Making a release

1. `./gradlew assembleDebug testDebugUnitTest` must pass.
2. `./gradlew assembleRelease` builds the shrunk, non-debuggable APK at `app/build/outputs/apk/release/app-release.apk`. It is signed with the debug key that is committed to the repository, so it installs over earlier builds and keeps the save. **That key is public.** For a release other people should trust, replace the `signingConfig` of the `release` build type with a secret key; every build signed with another key has to be uninstalled before it installs, which deletes the save.
3. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
4. Merging to `main` publishes whatever the workflow builds as the `latest` release. It builds the **debug** APK today; changing `.github/workflows/android.yml` to build and upload the release APK is the step that makes the published game the release build.
5. Try the APK on a phone before you tell anyone: install it, start a new game, play a raid to an exit.

## Credits

Every library, font and tool with its licence: [CREDITS.md](CREDITS.md), and in the app under Credits on the title screen. There is no licence file for the game's own code and art yet.
