# Where the work stands

Resumed on 2026-12-24 with Emmett's go-ahead. Branch `claude/turbocharge-rebuild`, draft PR 3. **Do not merge to `main`**: that publishes a public APK and needs Emmett's yes.

If you pick this up after a cut-off: read this file, `CONTENT.md` (what the game contains), `ARCHITECTURE.md` and `ART_BIBLE.md`, then look at each worktree in `C:/dev/active/blarkov-wt/` (`git log claude/turbocharge-rebuild..HEAD` and `git status`) for work that has not landed yet. Unlanded work exists only on this PC.

## Lanes

All six lanes were cut off by the 5-hour usage limit at about 18:30 on 24 December and restarted at 23:10 from where they stopped. Commits called "Work in progress" are those cut-off states: they have not been built or tested.

| Lane | Worktree | Done | Still to do |
|---|---|---|---|
| core | `core` | progression, items, saves, bot behaviour and the Lockkeeper (landed); first raid and Coach (not landed) | balance, review, fixes |
| map | `building` | layout with tests, first pass of the props | rest of the props, terrain, building shells, full bake, two judging rounds |
| people | `people` | people as stacked parts, new Harrier | everything else: looks, six guns, gear, icons, small sprites, judging |
| audio | `audio` | all cues, music, mixer engine (not landed, nobody has heard them) | review, fixes, a run on the test phone |
| render | `render` | weather, water, wind, lamps, layered people (not landed) | speed, judging, fixes |
| ui | `ui` | art direction, backdrops, portraits, icon, wordmark; menu screens half written | menus, raid HUD, results, two judging rounds |
| then | main checkout | | merge, play on the emulator, judge, fix, repeat; README, credits, PR text |

## Closed from the last pause

- Tests: all pass, on CI and locally.
- Loot during a search: items did move, but refusals were silent. "No room" was shown on the HUD behind the panel, and dropping on a taken cell sent nothing. Two real faults were found on the way: a refused drop swapped which items were revealed, and a fast swipe on a slow frame counted as a tap. Fixed, with tests in `LootWhileSearchingTest`.

## Working on this PC

- Builds and renders go through `tools/heavy.sh`. Finished work lands with `tools/land.sh`.
- Test phone: `tools/emu.sh boot` inside Ubuntu-24.04 WSL.

## Waits for Emmett

- Frame rate on a real Pixel 10.
- Merging PR 3.
