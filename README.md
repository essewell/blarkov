# Blarkov

A top-down 2D extraction shooter for Android.

## Install on your phone

You don't need Android Studio. Every push to `main` builds the app and publishes it as `blarkov.apk` on the [latest release](https://github.com/essewell/blarkov/releases/tag/latest).

1. On your phone, open the [latest release](https://github.com/essewell/blarkov/releases/tag/latest) in Chrome and tap **blarkov.apk** to download it.
2. Open the downloaded file. Android asks to allow installs from Chrome: tap **Settings**, turn on **Allow from this source**, then go back.
3. Tap **Install**. If Play Protect warns about an unknown app, tap **More details**, then **Install anyway**.
4. To update, download and install the new `blarkov.apk` the same way; it installs over the old version.

## Building it yourself (optional)

GitHub Actions builds the APK with `./gradlew assembleDebug` (JDK 17, Android SDK 34). Locally, open the folder in Android Studio and press **Run**.

## How to play

From the hideout, gear up (GEAR tab), buy or sell (TRADERS), then tap **Deploy** to raid Brackwater.

- **Left stick** moves. **Right stick** aims; push it past the edge to fire. **Crouch** tightens spread.
- **R** reloads from your rig and pockets, **Swap** switches weapon, **Mode** changes fire mode, **Heal** uses a med.
- The context button opens doors (some need keys), searches crates and bodies, flips the power switch, or pays at the boat.
- **BAG** opens your inventory. Items in the secure container survive death.
- Reach an extract and stay inside it for 7 seconds. Open the extract list to see which ones are available this raid.

Dying loses everything you carried except the secure container. Your stash and roubles are saved on the phone and kept across updates.

## Code layout

- `core/` is the pure Kotlin simulation (items, inventory grids, map, gunplay, bot AI, economy, save format) with JVM unit tests in `app/src/test`.
- `raid/` is the in-raid Android layer (game thread, renderer, HUD, loot panel, sound).
- `ui/` is the hideout (stash, traders).
