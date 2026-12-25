#!/usr/bin/env bash
# Plays a whole raid by itself on the test phone and says how it ended. Run from Git Bash in your worktree, after installing your build:
#   bash tools/play.sh <course> [out folder]     a course from core/Courses.kt: first long fight surrender keeper death exit_... timeout
#   bash tools/play.sh all [out folder]          every course, one after the other
#   PKG=com.blarkov.game.you SPEED=4 EXTRA="--ef rscale 0.5" bash tools/play.sh ...
# The folder gets a picture of every moment, run.log (what happened) and logcat.txt. Exit 0: ended as the course says, with no
# exception, "isn't responding", GL error, or anybody in a wall or walking on the spot.
set -uo pipefail
here=$(cd "$(dirname "$0")/.." && pwd)
if [ "${1:-}" != --inside ]; then
  [ $# -ge 1 ] || { sed -n '2,8p' "$0"; exit 2; }
  out=${2:-$here/build/play}; mkdir -p "$out"; out=$(cd "$out" && pwd)
  win() { cygpath -m "$1" | sed -E 's#^([A-Za-z]):#/mnt/\L\1#'; }
  MSYS_NO_PATHCONV=1 exec wsl.exe -d Ubuntu-24.04 --cd "$(win "$here")" -- env PKG="${PKG:-com.blarkov.game.core}" SPEED="${SPEED:-10}" EXTRA="${EXTRA:-}" \
    bash tools/emu.sh lock bash tools/play.sh --inside "$1" "$(win "$out")"
fi

# ── inside WSL, holding the phone ──
MAX_WAIT_S=${MAX_WAIT_S:-1500}
adb() { bash tools/emu.sh adb "$@" < /dev/null; }
courses=$2
[ "$courses" != all ] || courses=$(grep -oE '"[a-z_]+", [0-9]+, (OUT|setOf)|byExit\("[a-z]+", [0-9]' app/src/main/java/com/blarkov/game/core/Courses.kt | sed -E 's/byExit\("/"exit_/; s/^"([a-z_]+)".*/\1/')

memory() { echo "$1 (KB): $(adb shell dumpsys meminfo "$PKG" | grep -E 'Native Heap:|Java Heap:|TOTAL PSS' | awk '{ printf "%s %s %s  ", $1, $2, $3 }')"; }

play() {
  local course=$1 out=$3 bad=0 end=""
  mkdir -p "$out"; rm -f "$out"/*.png "$out"/*.txt "$out"/run.log
  local since; since=$(adb shell "date '+%m-%d %H:%M:%S.000'" | tr -d '\r')
  adb shell am force-stop "$PKG"
  # shellcheck disable=SC2086
  adb shell am start -W -n "$PKG/com.blarkov.game.MainActivity" --es course "$course" --ef speed "$SPEED" $EXTRA > /dev/null
  local n=0 from=$SECONDS seen=0 mem=0
  while [ $((SECONDS - from)) -lt "$MAX_WAIT_S" ]; do
    adb logcat -d -T "$since" -s BlarkovRun:I AndroidRuntime:E -v raw > "$out/run.log" 2>/dev/null
    # One picture per new moment; when several came at once the latest is the one on screen.
    local now; now=$(grep -c '^MOMENT' "$out/run.log")
    if [ "$now" -gt "$seen" ]; then
      # The first moment can come while the loading card still covers the raid: wait for the raid, or for the next moment.
      if [ $seen = 0 ]; then
        for _ in $(seq 60); do
          [ -z "$(adb logcat -d -T "$since" -s BlarkovGl:I -v raw | grep 'faded in')" ] || break
          [ "$(adb logcat -d -T "$since" -s BlarkovRun:I -v raw | grep -c '^MOMENT')" = "$now" ] || break
          sleep 0.5
        done
      fi
      seen=$now; n=$((n + 1))
      bash tools/emu.sh shot "$out/$(printf %02d $n)-$(grep '^MOMENT' "$out/run.log" | tail -1 | cut -d' ' -f2).png"
    fi
    grep -q '^RESULT' "$out/run.log" && break
    if [ $((SECONDS - from)) -ge $mem ]; then mem=$((SECONDS - from + 20)); memory "during the raid, $((SECONDS - from)) s in" >> "$out/memory.txt"; fi
    [ -n "$(adb shell pidof "$PKG" | tr -d '\r')" ] || { echo "  the app is gone"; bad=1; break; }
    sleep 0.5
  done
  sleep 3; bash tools/emu.sh shot "$out/99-result.png"
  adb logcat -d -T "$since" -v time > "$out/logcat.txt"
  adb logcat -b events -d -T "$since" -v time | grep -E "am_(anr|crash|kill).*$PKG[],]" > "$out/system.txt"
  memory "after the raid" >> "$out/memory.txt"
  end=$(grep '^RESULT' "$out/run.log" | tail -1)
  [ -n "$end" ] || { echo "  never ended"; bad=1; }
  grep -E '^(WRONG|VERDICT)' "$out/run.log" && grep -q '^WRONG\|^VERDICT not' "$out/run.log" && bad=1
  local pid; pid=$(grep -m1 -oE 'BlarkovRun\( *[0-9]+' "$out/logcat.txt" | grep -oE '[0-9]+')
  if grep -E "\( *$pid\)" "$out/logcat.txt" | grep -E 'E/(RaidView|AndroidRuntime|BlarkovGl)|GL error|glGetError|0x050[0-9]|Exception|the game thread stopped' | sort | uniq -c | head -10 | grep .; then bad=1; fi
  if grep -E 'am_(anr|crash)' "$out/system.txt"; then bad=1; fi
  echo "$([ $bad = 0 ] && echo ok || echo BAD) $course: ${end:-no result} ($n pictures, $((SECONDS - from)) s)"
  adb shell am force-stop "$PKG"
  return $bad
}

rc=0
for c in $courses; do play "$c" x "$3/$c" || rc=1; done
exit $rc
