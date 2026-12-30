#!/usr/bin/env bash
# Lands this worktree's branch on claude/turbocharge-rebuild and pushes it. Run from your worktree in Git Bash:
#   git merge claude/turbocharge-rebuild     (settle conflicts here; for the atlas take either side and run the packer)
#   bash tools/heavy.sh gradle ./gradlew assembleDebug testDebugUnitTest
#   bash tools/land.sh
# It only ever fast-forwards, so what lands is exactly what you tested. It never touches main.
set -euo pipefail
target=claude/turbocharge-rebuild
main=/c/dev/active/blarkov-turbocharge
branch=$(git branch --show-current)
case "$branch" in wt/*) ;; *) echo "land.sh: run this from a wt/ branch, not '$branch'" >&2; exit 2;; esac
[ -z "$(git status --porcelain --untracked-files=no)" ] || { echo "land.sh: commit your changes first" >&2; exit 2; }

lock=/c/dev/active/blarkov-wt/.locks/land
waited=0
until mkdir "$lock" 2>/dev/null; do
  [ $waited -lt 300 ] || { echo "land.sh: $lock has been held for 5 minutes" >&2; exit 75; }
  sleep 3; waited=$((waited + 3))
done
trap 'rmdir "$lock"' EXIT

[ "$(git -C "$main" branch --show-current)" = "$target" ] || { echo "land.sh: $main is not on $target" >&2; exit 1; }
if ! git -C "$main" merge --ff-only -q "$branch"; then
  echo "land.sh: $target has moved on (or $main has local changes). Merge it into $branch, test, and run this again." >&2
  exit 1
fi
git -C "$main" push -q origin "$target" || { echo "land.sh: landed locally, but the push failed" >&2; exit 1; }
echo "landed $branch at $(git rev-parse --short HEAD)"
