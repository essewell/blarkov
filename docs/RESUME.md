# Where the work stands

Resumed on 2026-12-24 with Emmett's go-ahead. Branch `claude/turbocharge-rebuild`, draft PR 3. **Do not merge to `main`**: that publishes a public APK and needs Emmett's yes.

If you pick this up after a cut-off: read this file, `CONTENT.md` (what the game contains), `ARCHITECTURE.md` and `ART_BIBLE.md`, then look at each worktree in `C:/dev/active/blarkov-wt/` (`git log claude/turbocharge-rebuild..HEAD` and `git status`) for work that has not landed yet. Unlanded work exists only on this PC.

## Lanes

| Lane | Worktree | What | State |
|---|---|---|---|
| core | `core` | progression, items, AI, Lockkeeper, first raid, balance | running |
| map | `building` | layout, dressing, full bake | running |
| people | `people` | characters, gear, guns, icons, small sprites | running |
| audio | `audio` | all sound, mixer, haptics | running |
| render | `render` | weather, layered people, effects, speed | running |
| ui | `ui` | title, hideout, stash, traders, deploy, map, result, settings, HUD, launcher icon | starts when the core API has landed |
| then | main checkout | merge, play on the emulator, judge, fix, repeat; README, credits, PR text | |

## Closed from the last pause

- Tests: all pass, on CI and locally.
- Loot during a search: items did move, but refusals were silent. "No room" was shown on the HUD behind the panel, and dropping on a taken cell sent nothing. Two real faults were found on the way: a refused drop swapped which items were revealed, and a fast swipe on a slow frame counted as a tap. Fixed, with tests in `LootWhileSearchingTest`.

## Working on this PC

- Builds and renders go through `tools/heavy.sh`. Finished work lands with `tools/land.sh`.
- Test phone: `tools/emu.sh boot` inside Ubuntu-24.04 WSL.

## Waits for Emmett

- Frame rate on a real Pixel 10.
- Merging PR 3.
