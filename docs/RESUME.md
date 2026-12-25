# Where the work stands

Resumed on 2026-12-24 with Emmett's go-ahead. Branch `claude/turbocharge-rebuild`, draft PR 3. **Do not merge to `main`**: that publishes a public APK and needs Emmett's yes.

If you pick this up after a cut-off: read this file, `CONTENT.md` (what the game contains), `ARCHITECTURE.md` and `ART_BIBLE.md`, then look at each worktree in `C:/dev/active/blarkov-wt/` (`git log claude/turbocharge-rebuild..HEAD` and `git status`) for work that has not landed yet. Unlanded work exists only on this PC.

## Lanes

All six lanes were cut off by the 5-hour usage limit at about 18:30 on 24 December and restarted at 23:10 from where they stopped. Commits called "Work in progress" are those cut-off states: they have not been built or tested.

| Lane | Worktree | Done | Still to do |
|---|---|---|---|
| core | `core` | finished, reviewed and landed: 17 defects fixed, each with a test | nothing; balance is measured on simulated raids only |
| map | `building` | layout, all props, terrain, shells; the whole map is baked (140 chunks, 26 MB) and reviewed once | landing the bake, fixes from the first review (tree crowns, bushes, boats, wall tops), second review |
| people | `people` | seven looks with every animation, seven guns, all gear, icons, small sprites; reviewed once; nothing landed yet, so the game still shows the old people | fixes from the first review (guns from above, the Boar and Rook shapes, the Lockkeeper), renderer match, second review |
| audio | `audio` | finished and landed: 331 cues, music, mixer, haptics | ears: nobody has heard it; items under "For integration" |
| render | `render` | finished, reviewed and landed | the frame rate on a real phone; low health look, death pool and lamp shadows of people not seen on screen yet |
| ui | `ui` | all screens built and landed; reviewed once | fixes from the first review (menus showed old state after buying, 1920x1080 cut off, loading screen), title music, second review |
| then | main checkout | | merge, play on the emulator, judge, fix, repeat; README, credits, PR text |

## For integration

- Look at these after the full bake: roofs with missing sheets need torn edges and a dark lip, reeds are drawn as leafy bushes, and the Cannery at night is readable but rather blue.
- The test phone twice said "isn't responding" on older builds under heavy load. Watch for it.
- PR 3 lists the choices made. Add new ones there.
- `MusicStreamer` ignores the `gainDb` in cues.json.
- Shots, hurt, barks, bell, sluice and power on have not been played on the test phone; the automatic raid ended after about 21 seconds ("Left early"). Re-render the offline sound scenes after the last level changes.
- The loot fixes have not been tried on the test phone.

## Closed from the last pause

- Tests: all pass, on CI and locally.
- Loot during a search: items did move, but refusals were silent. "No room" was shown on the HUD behind the panel, and dropping on a taken cell sent nothing. Two real faults were found on the way: a refused drop swapped which items were revealed, and a fast swipe on a slow frame counted as a tap. Fixed, with tests in `LootWhileSearchingTest`.

## Working on this PC

- Builds and renders go through `tools/heavy.sh`. Finished work lands with `tools/land.sh`.
- Test phone: `tools/emu.sh boot` inside Ubuntu-24.04 WSL.

## Waits for Emmett

- Frame rate on a real Pixel 10.
- Merging PR 3.
