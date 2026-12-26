#!/usr/bin/env bash
# Queues memory-hungry jobs so parallel agents do not starve this PC: one Gradle build and two Blender renders at a time.
# Usage (Git Bash): bash tools/heavy.sh gradle ./gradlew testDebugUnitTest
#                   bash tools/heavy.sh blender "$BLENDER" -b --factory-startup -P script.py
set -u
MIN_FREE_MB=${HEAVY_MIN_FREE_MB:-3500}   # leaves room for the rest of the PC once the job has started
MAX_WAIT_S=${HEAVY_MAX_WAIT_S:-5400}
kind=${1:-}; shift || true
case "$kind" in gradle|blender) ;; *) echo "heavy.sh: first argument must be gradle or blender" >&2; exit 2;; esac
[ $# -gt 0 ] || { echo "heavy.sh: no command given" >&2; exit 2; }

root=${HEAVY_LOCK_DIR:-/c/dev/active/blarkov-wt/.locks}
# Renders mostly use the graphics card, so two fit; the free memory check below still holds the second one back.
case "$kind" in blender) slots=${HEAVY_BLENDER_SLOTS:-2};; *) slots=1;; esac
slot=1
lock=$root/$kind.$slot
mkdir -p "$root"
waited=0
pause() {
  [ "$waited" -lt "$MAX_WAIT_S" ] || { echo "heavy.sh: gave up after ${waited}s waiting for $1" >&2; exit 75; }
  [ $((waited % 60)) -ne 0 ] || echo "heavy.sh: waiting for $1" >&2
  sleep 5; waited=$((waited + 5))
}
until mkdir "$lock" 2>/dev/null; do
  owner=$(cat "$lock/pid" 2>/dev/null || true)
  # A killed job leaves its lock behind. Renaming first means only one waiter can clear it.
  if [ -n "$owner" ] && ! kill -0 "$owner" 2>/dev/null; then
    mv "$lock" "$lock.stale.$$" 2>/dev/null && rm -rf "$lock.stale.$$"
    continue
  fi
  if [ "$slot" -lt "$slots" ]; then slot=$((slot + 1)); lock=$root/$kind.$slot; continue; fi
  slot=1; lock=$root/$kind.$slot
  pause "the running $kind job (pid ${owner:-starting})"
done
echo $$ > "$lock/pid"
trap 'rm -rf "$lock"' EXIT
trap 'exit 130' INT TERM

free_mb() { awk '/^MemFree/ {print int($2/1024)}' /proc/meminfo; }
while [ "$(free_mb)" -lt "$MIN_FREE_MB" ]; do pause "free memory ($(free_mb) of $MIN_FREE_MB MB)"; done
"$@"
