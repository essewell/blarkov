# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

The owner and a few friends, playing on their own phones, held in landscape with two thumbs, in sessions of 5 to 25 minutes. (From the owner's brief. "A few friends" is inferred from the README and the signing comment in `app/build.gradle.kts`.)

## Product Purpose

A top-down 2D extraction shooter made for fun. You gear up, enter Brackwater, take what you can carry, and try to leave with it. If you die, you lose what you brought and what you found.

Success, in the owner's words: someone picks up the phone and thinks a studio made this. It should feel tense: the dread of carrying loot you could lose, and the relief of getting out.

## Positioning

A complete extraction loop that works offline, on one hand-made map worth learning, with a real simulation underneath: per-part health, armor and penetration, grid inventory, and bots that see and hear.

## Operating Context

- Installed as a debug-signed APK from the repository's `latest` release, over the top of the previous build. A push to `main` publishes that release.
- Played with sound or on mute, indoors or in daylight, so nothing important may depend on sound alone.

## Capabilities and Constraints

- Offline. No accounts, ads, analytics or paid services.
- Existing `BLARKOV1` saves must keep working or be migrated, including after a raid interrupted by the app closing.
- `core/` stays pure Kotlin with JVM tests.
- 60 fps on a Pixel 10, with measured frame times and the test device named.
- Minimum Android 8.0 (API 26). Landscape only. Notches, gesture bars and different aspect ratios must work.
- Everything is original. The genre is the inspiration; no names, logos, maps, art or sounds come from Escape from Tarkov or any other game. Outside assets need a compatible license and an entry in `CREDITS.md`.

## Brand Commitments

- The names Blarkov and Brackwater stay.

## Evidence on Hand

- The game itself. There are no reviews, players or numbers to cite, and none may be invented.

## Product Principles

1. The player should always know why they died.
2. Weight is the drama: the more you carry, the more the game leans on you.
3. Threats are readable before they are lethal.
4. Teach by playing. The README is never required.
5. Quality before quantity: one place worth learning beats three that are not.

## Accessibility & Inclusion

Controls are designed for thumbs, with targets of at least 48 dp. State is never carried by color alone. System font scale and Remove Animations are respected in menus. Screen shake and haptics can be turned down.
