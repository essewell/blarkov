# Paused: where to pick up

Paused on 2026-12-22 at Emmett's request, so other projects get the PC. Do not restart until Emmett says so. Nothing here is merged to `main`.

## State

Branch `claude/turbocharge-rebuild` holds everything: the core changes, art pipeline, OpenGL renderer, Chandlery bake, Wader and Runner, Harrier and Tern, enamel HUD and loot screen. All the `wt/*` branches are fully merged into it. The merge is complete, but the merged game has **not been checked properly**: that step was stopped part way.

Unfinished, in order:

1. Last local test run: 98 of 99 passed. `RenderTest.aBodyDoesNotLieAcrossAWall` failed because its test body stood in front of a window. The test was moved to solid brick afterwards and not rerun locally. Check the GitHub Actions result.
2. On the loot screen, tapping or dragging an item while the box is still being searched did nothing in three tries (`--es scene loot --ei revealed 2`). An earlier freeze in the same situation is also unexplained. Find the cause and add a test.
3. The merge kept the plainer armor, cap, rig, bag and Harrier icons from `wt/people`. The ones from `wt/ui` were better for gear. The `wt/ui` Harrier looks too much like a real rifle, so do not bring that one back; it needs a new design.
4. The Runner reads badly from above: head and hat merge, and the chalk band looks like a ring.
5. `tools/capture.sh` is not written.

## Next

Run the steps after "Merge slice" as planned: full map and bake; people, gear and guns; combat and AI; progression and saves; sound; then merge, play and judge. After that: title, hideout, stash, trader and result screens, first raid, launcher icon, README, credits, clip, and the Pixel 10 frame rate check. None of these have been started.

## Working on this PC

- Agents run on Sonnet unless a job truly needs more.
- Run builds and renders through `tools/heavy.sh`. Check free memory first; the PC is shared.
- Test phone: `tools/emu.sh boot` inside Ubuntu-24.04 WSL. It was stopped for the pause.
