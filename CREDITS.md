# Credits

Every picture, sound and piece of music in Blarkov was made by the scripts in this repository: Blender and Python scripts under `art/`, packed by `tools/`. Nothing was drawn, photographed, recorded or sampled elsewhere, and nothing comes from another game or from a sound, image or model library. The wordmark's letters are drawn stroke by stroke in `art/ui/sign.py`; the sound is built from noise, resonators and synthesised rooms in `art/audio/`.

What comes from outside is the type, the code libraries and the tools, listed here. The same list, and the full licence texts, are in the app under Credits on the title screen (`app/src/main/assets/licenses/`).

## Type (shipped in the app)

**Sofia Sans Semi Condensed** and **Sofia Sans Extra Condensed**, variable weight, unmodified. Copyright 2019 The Sofia Sans Project Authors. SIL Open Font License 1.1; full text in `docs/OFL-SofiaSans.txt`, and the same file ships in the app. Source: https://github.com/google/fonts/tree/main/ofl/sofiasanssemicondensed and `.../sofiasansextracondensed`, files `SofiaSans[wght].ttf`. Bundled in `app/src/main/res/font/`. The tide chart (`art/ui/chart.py`) is lettered with the same font.

## Libraries (shipped in the app)

All Apache License 2.0 (full text in `app/src/main/assets/licenses/Apache-2.0.txt`, shown in the app). Versions are those in `app/build.gradle.kts`.

| Library (artifact) | Version | Used for |
|---|---|---|
| Kotlin standard library (Kotlin Gradle plugin) | 2.2.20 | the language |
| `kotlinx-coroutines-android` | 1.7.3 | game thread and UI hand-over |
| `kotlinx-serialization-json` | 1.6.2 | reading the sprite atlas and sound manifest |
| `core-ktx` | 1.16.0 | AndroidX core |
| `lifecycle-runtime-ktx`, `lifecycle-runtime-compose` | 2.9.4 | AndroidX lifecycle |
| `activity-compose` | 1.10.1 | the activity and the back key |
| Jetpack Compose `ui`, `ui-graphics`, `ui-tooling-preview`, `material3` | BOM 2025.09.00 | the screens and the HUD |

The release build is shrunk by R8, which is part of the Android Gradle Plugin 8.13.0 (Apache License 2.0).

## Debug builds only

`ui-tooling` and `ui-test-manifest` (Apache License 2.0) are in debug builds and not in release builds.

## Tests only (not in any APK)

`junit` 4.13.2 (Eclipse Public License 1.0); `androidx.test.ext:junit`, `espresso-core`, Compose `ui-test-junit4` (Apache License 2.0).

## Tools used to make the game (not shipped)

| Tool | Licence | Used for |
|---|---|---|
| Blender 5.3.1 | GPL 3 or later; renders are not covered by it | modelling and rendering every sprite, icon, map chunk and scene |
| Python 3.12 | PSF License | all generators and the packer |
| NumPy 2.5, SciPy 1.18 | BSD 3-Clause | sound synthesis, image maths |
| Pillow 13 | MIT-CMU (HPND) | image work, the chart, WebP files |
| FFmpeg 8.1 with libvorbis | LGPL 2.1 or later and GPL, depending on the build; libvorbis is BSD 3-Clause | encoding Ogg Vorbis |
| Gradle 8.13, Android SDK 36 | Apache License 2.0 | building the app |

None of these is part of the app. Their licences do not extend to what they made.

Brackwater, the cottage and everyone in them are invented.
