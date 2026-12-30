# Where the work stands

Resumed on 2026-12-24 with the owner's go-ahead. Branch `claude/turbocharge-rebuild`, draft PR 3. A push to `main` publishes a public APK.

If you pick this up after a cut-off: read this file, `CONTENT.md` (what the game contains), `ARCHITECTURE.md` and `ART_BIBLE.md`, then look at each worktree in `C:/dev/active/blarkov-wt/` (`git log claude/turbocharge-rebuild..HEAD` and `git status`) for work that has not landed yet. Unlanded work exists only on this PC.

## Lanes

All six lanes were cut off by the 5-hour usage limit at about 18:30 on 24 December and restarted at 23:10 from where they stopped. Commits called "Work in progress" are those cut-off states: they have not been built or tested.

| Lane | Worktree | Done | Still to do |
|---|---|---|---|
| core | `core` | finished, reviewed and landed: 17 defects fixed, each with a test | nothing; balance is measured on simulated raids only |
| map | `building` | finished, reviewed twice, baked again in full and landed | judged in previews only; see "place" |
| people | `people` | finished, reviewed twice and landed: seven looks, seven guns, all gear and icons | nobody has judged them moving in the game yet; that is part of the joined build |
| audio | `audio` | finished and landed: 331 cues, music, mixer, haptics | ears: nobody has heard it; items under "For integration" |
| render | `render` | finished, reviewed and landed | the frame rate on a real phone; low health look, death pool and lamp shadows of people not seen on screen yet |
| ui | `ui` | finished, reviewed twice and landed (36 findings) | see "loose ends" |
| loose ends | `core`, `audio`, `ui`, `render` | finished and landed: raids, screens, sound events (366 of 377 staged events sound, 11 are silent by design), README, credits, release build | the 17 pictures of `tools/capture.sh` were never all taken |
| between raids | `ui` | second round played by hand on the phone and fixed: sell warnings at both places, a next-step line at the cottage (Hints setting hides it), overload wording from core, large-text fits | not played: the raid HUD at 1.15 and left-handed (raid screens are not `ui`) |
| whole review | `render` | finished and landed (012e95f2): 35 findings, nearly all true and fixed | Android parts not yet tried on a phone, see the next row |
| interruptions and loot | `core` | finished 25 December: tried on the test phone (see "Android parts tried"), one real fault fixed (the second raid ran out of memory), loot value brought down (docs/BALANCE.md) | split screen (the phone would not do it) and a whole raid by hand with the release build |
| in motion | `people` | two reviews, all fixes landed (25 December, 11:00) | see "runner look" |
| runner look | `people` | finished and landed (3132883f): Runner art, people show that they noticed you, all ten findings of the motion review | six of the ten fixes are checked by tests only; look at them in the joined build, see "For integration" |
| place | `building` | first review's fixes landed (5a0dd1e0); second review's 14 findings carried out and looked at on the test phone (25 December, evening): water without marble swirls, ponds still, calmer lamp glow at night, rain roads without speckle, decks without water tongues, no tree-stand stripes, paid exit without the bar, hall rooflight pools, roof names clear of rooflights and holes, smaller crowns on the border, finer loose-loot cut-outs; the whole map baked again from the current scripts (`webp.py` now refuses stale chunks). Then, the same night: every outside door shows from above by a notch in the eave with piers, a worn step and a path (`art/map/doors.py`, 29 chunks baked again); rain darkens mud and only puddles and potholes shine; sight rays stop where nothing is shown, and the compose pass skips sun, cloud and water reads that do nothing. All 16 doorways looked at on the test phone | not seen on a real GPU, and what the skipped work saves is not measured. Then, for the last round: plain marsh beyond the border in place of the mirrored map (`art/edge.py`, `EdgePath`), and rain, dusk and night lifted (mean level at the hostels 49/40/29 before, 62/56/43 after). Left out: lighter container lids, the staircase edges on the quay's cable spools and tarps |
| joined build | `people` | played and judged twice; the first review's 14 findings are fixed or partly fixed, leaving on foot, handing in and building were seen working | see "last round" |
| last round | `people`, `building`, `core` | landed; final check done (ready to try on a real phone, five faults); the faults are fixed at 654d789a, the rail bridge partly | see "first fight" |
| first fight | `people` | finished 26 December: of 200 beginners who only stand there 20 die (67, then 26 before), nobody meets a silent or hidden Wader for over 30 s any more, the looter meets a man too, the aim lesson stands while the man does, a surrendered man's gun is a find at home; seen on the test phone in two new saves | nobody has played it by hand on a real phone; a looter who never shoots back dies in 41 of 200 |
| then | none | the round that began on 24 December is finished: everything has landed, no agent is running, all worktrees are clean (26 December, 04:00) | the owner plays it on the Pixel; what he finds is the next work |

## For integration

- Look at these after the full bake: roofs with missing sheets need torn edges and a dark lip, reeds are drawn as leafy bushes, and the Cannery at night is readable but rather blue.
- The test phone twice said "isn't responding" on older builds under heavy load. Watch for it.
- PR 3 lists the choices made. Add new ones there.
- Handed on by the whole review, open until done:
  - later, on the Pixel: the sprite pictures take about 220 MB of graphics memory; packing them as ASTC would make that about 55. Pace frames with Choreographer if a trace shows it is needed. The raid asks for 60 Hz; 120 is not offered.
- Music levels come from `play_db` in cues.json; `gainDb` only records what the build did (docs/SOUND.md).
- Sounds took 2 to 3 minutes to load on the busy test phone. Listen to the first seconds of a raid on the Pixel.
- Survival over 900 raids a kit on 26 December: 52 / 57 / 75%, first raid 82%, 28.7 starter raids for every build. All inside their targets, the best kit on the upper edge. See docs/BALANCE.md; 300 raids are too few to compare two builds.
- Not yet seen in the running game, tests only: enemies holding fire behind a friend, flankers stopping near the player, a man in a doorway opening the roof, the beat of automatic fire, the new blood, two men no longer overlapping. The lineup scene hides Waders and Keepers behind the wrecked tram (`LINEUP_X/Y` in `DebugScene.kt`).
- `CoursesTest.anAutomaticRaidIsAWholeRaid` accepts a run through as well as a survived raid, since the autopilot now leaves by the checkpoint in that seed.
- Real raids: 13 courses (`bash tools/play.sh all`, see ARCHITECTURE "Whole raids") play from start to end on the test phone and in `CoursesTest`. They are played by the autopilot at 10 times speed; nobody has played a whole raid by hand on a real phone.
- If the raid thread meets 30 broken frames in a row, the raid ends, the kit comes back and the title says so (`MainActivity.raidBroke`).
- From the whole review: a killed Wader who had given up costs Mira's hand-ins and order until the next raid is over; exits that open by chance read "not known" in a raid until level 2 of the radio or until the player is near them; losing window focus (notification shade, split screen) pauses the raid.
- After a merge to main, CI publishes the release build (it used to publish the debuggable one). Both are signed with the key in this repository; a store release needs a secret key.
- Opening the chart in a raid: a stall of about 14 s was seen once and not reproduced. The chart no longer rolls a new forecast; its 2200x1600 picture is still uploaded in one go. Trace it on the Pixel. On the test phone (debug build) the chart was on screen 0.6 s after the tap, three times in a row, with no stall; the raid went on under it and drawing stopped.
- Screens not checked: the raid HUD at size Large, left-handed and with text size 1.3 (part of the joined build). The menus hold at text size 1.3.

## Android parts tried on the test phone (25 December, debug build `com.blarkov.game.core` on a real save, logcat and pictures)

- Pause and Go on five times: the raid stops drawing and stepping time while paused, and goes on at once, no second pause. With the debug broadcasts (no real second app was played): the sound taken for a moment (a call): pause, and "Go on" brings the sound back. Taking it for good: pause, and after "Go on" the game takes the focus again within about ten seconds. Headphones out: silent, pause, back. Debug broadcasts for these must be sent with `-p <package>`: they also reach every other lane's debug build.
- Notification shade, Home and back, screen off and on, recent apps, dark mode, text size 1.3: each pauses the raid, none crashes, the raid is drawn again afterwards. Chart: opens and closes three times, the raid goes on under it, drawing stops (drawn=0) and comes back.
- Screen stays on in a live raid with a 15 s timeout (45 s watched, no touches) and goes off after 15 s when paused. The phone has "stay on while plugged in" set, which hides this: turn it off for the test and put it back.
- Leaving right after "Go in" while the raid loads: the raid is there when you come back. The phone closing the game in the background: the title says so and the kit is back. `am send-trim-memory` in front (moderate, low, critical) changes nothing; in the background with COMPLETE the pictures are built again on return (about 10 s on this phone).
- Whole raids by the autopilot: the end music (`music.extract`) is played when the raid is won and `music.hideout` starts only when the player leaves the result. Three raids in a row: threads 42 to 46, no growth after the first. Java heap after three raids and a forced collection (`am broadcast ... STATE --ez gc true`): 132 MB live in the hprof of the old build after three short raids (the review saw 185 MB after longer ones), 84 MB after the memory work below (hprof: 68 MB of sample arrays, 66 MB of it the one-shots).
- Fault found: a raid after a raid ran out of memory in `MapField.blur` (a debug build has a 192 MB Java heap; the sound bank keeps up to 96 MB, building the map needs about 100 MB more) and the app closed. Now `android:largeHeap` is set and an out of memory error while the raid is built ends the raid like any broken raid (kit back, title says so). `MapField.blur` now works in place, so about half as many of the 9 MB arrays are alive at once; the picture is the same byte for byte. The new peak was not measured on the phone.
- Memory (B5): the holder was the sample bank, and 57 MB of the heap left after three raids were samples the bank had already dropped: the mixer's command ring (2048 entries) and idle voices kept the last sample they had used. Fixed in `Mixer`; the bank's budget is now `min(48 MB, maxMemory / 8)` for beds only (one-shots, 66 MB, always stay), beds are all given back when a raid closes (`RaidAudio.close`), and the beds every start wants are decoded while the map loads. `largeHeap` stays. Phone (debug, 576 MB limit), three pilot raids at speed 10: Java heap after each raid and a collection 55, 79, 84 MB (old build: 132 MB at the end of three raids, and 141 MB with only the bank changes before the mixer fix); peak while a raid runs about 130 MB (PSS). A drill run holds up to 36 MB of beds and about 100 MB of bank in a raid (`bank=` in the STATE line). Not measured: a phone with a 192 MB limit and no `largeHeap` (the budget would be 24 MB), and a real 20-minute raid.
- Real out of memory (temporary build, a loop of 1 MB arrays on the game thread four seconds into a raid, 576 MB limit): `OutOfMemoryError` logged by `RaidView`, the process stayed up, the title came back with "The phone closed the game during your last raid. What you took in is back. What you found there is not.", the two pockets items were back in the save and the raid count was unchanged. That wording is the one for a phone that killed the game; it is also what an out of memory shows.
- A BLARKOV1 save from the first core commit (`app/src/test/resources/saves/midraid-main.txt`, 60,000 mk, rook, rounds, armour) put into the `.core` debug app: title, cottage, stash and deploy show it right; with raids set to 0 the first start goes through the intro and a pilot raid runs to its result and is counted once.
- "Go in" tapped twice at once (two `input tap` in the same instant): one raid starts and one is counted, both on the deploy screen and on the first-start intro (`MainActivity.deploy` returns while a raid is on screen; the deploy screen's own `going` flag).
- Debug log: the per-sound lines (`play`, `begin`, `event`, `vibe`) are written only during a drill or with `--ez audiotrace true`. Three pilot raids wrote 2,709 `BlarkovAudio` lines, now 41. What is left of the 68,000 lines a visit is Android's own Codec2 chatter from decoding the 331 cues at start, which the app cannot switch off.
- Keys: "Take 7,000 mk for the Punt" shows only when the bag cannot pay, and after it the money counts as at risk; paying at the Punt takes the 7,000 and lets the boat leave (course `exit_boat`). "Load" on rounds in the bag fills the magazine from them (12 to 30 rounds), or moves them to the pockets when the magazine is full.
- Release build (R8, `.corer` suffix): first raid played with taps, pause, leave: the result "Left behind" shows, no R8 errors in logcat. Not done: a whole raid to the exit by hand, and split screen.

## Final check, second review (26 December)

- Fixed, each with a test where it is logic: the first Wader of a first raid carries the Tern pistol (`Spawner.spawnScav(gun = ...)`, a still beginner died in 67 of 200 raids before, 7 of 76 against the pistol); a Wader whose peeks twice end without a shot walks up instead of going back to the same cover (`Brain.peek`, `EMPTY_PEEKS_MAX`); a gun a Wader gives up or swaps out is found in the raid for whoever takes it (`World.dropOnGround`); "Take 7,000 mk for the Punt" sits under the open tasks, not at the end of the scrolling tide table, its row says the money is carried in the bag, and the exit strip does not name an exit he cannot pay for (`ExitMark.payable`).
- The girder of the rail bridge is now a wide band along the whole shut row (`rail_girder` in `art/map/areas/water.py`); only chunks 6_8 and 7_8 were baked again and exported. Every other chunk's `.key` in a full bake folder is now stale against `water.py`: bake the lot again before the next full `webp.py` export.
- Debug launch: `--es profile fresh` shows a new player (money at home, nothing in the bag).

## Closed from the last pause

- Tests: all pass, on CI and locally.
- Loot during a search: items did move, but refusals were silent. "No room" was shown on the HUD behind the panel, and dropping on a taken cell sent nothing. Two real faults were found on the way: a refused drop swapped which items were revealed, and a fast swipe on a slow frame counted as a tap. Fixed, with tests in `LootWhileSearchingTest`.

## Working on this PC

- Builds and renders go through `tools/heavy.sh`. Finished work lands with `tools/land.sh`.
- The test phone's emulator grows by 2 to 3 GB an hour; at 15 GB it filled WSL's memory and froze. Run `bash tools/emu.sh keep` in WSL as its own task instead of `boot`: it starts the phone, and starts it again between jobs when it passes 7 GB, stops answering or dies.
- Test phone: `tools/emu.sh boot` inside Ubuntu-24.04 WSL.

## Waits for the owner

- Frame rate on a real Pixel 10.
- Listening to the sound: nobody has heard it.
- Nothing about merging: PR 3 is on main as one commit.
- A licence for the game's own code.
- Deleting the stray folder `C:\art-build` by hand.

To try it without merging: the newest run of "Build APK" for PR 3 on GitHub keeps `blarkov-release-apk`. It has the same name and key as the released game, so it installs over it.
