#!/usr/bin/env bash
# Takes the same fixed set of pictures of the game on the test phone every time, as small JPEGs in a folder.
#   bash tools/capture.sh <folder> [scene ...]             from Git Bash; scenes default to all (list: SCENES below)
#   bash tools/capture.sh --compare <folder1> <folder2>    how far two runs differ, scene by scene
# Needs a debug build installed as CAPTURE_PKG (default com.blarkov.game.capture: build with -PappSuffix=.capture).
# CAPTURE_INSTALL=1 installs app/build/outputs/apk/debug/app-debug.apk first, over CAPTURE_PKG only.
# The phone is held (tools/emu.sh lock) for one picture at a time, so other jobs take turns between pictures. Nothing
# on the phone changes except the app it starts, which is stopped again after each picture.
# CAPTURE_RAW=<dir> keeps the unpacked PNGs of a run somewhere else (default art-build/capture-raw), so two runs can be kept side by side.
# Also writes art-build/contact-sheet.jpg (git-ignored). The pictures show whatever art is current: never commit them as final.
set -euo pipefail
cd "$(dirname "$0")/.."

CAPTURE_PKG=${CAPTURE_PKG:-com.blarkov.game.capture}; PKG=$CAPTURE_PKG
RAW=${CAPTURE_RAW:-art-build/capture-raw}
PY=${CAPTURE_PYTHON:-/c/dev/active/blarkov-turbocharge/.venv/Scripts/python.exe}
SCENES=(title hideout stash traders deploy chart first_raid fight loot night fog rain boss result_got result_early result_lost result_left)
RAID_READY_SEC=150   # a raid builds its map before it fades in; software graphics need most of a minute
SETTLE_SEC=5         # menus: let the entry animation finish

# Same seed and place every time. KIND raid waits for "faded in" in logcat, then EXTRA seconds; menus wait EXTRA seconds.
scene_spec() {
  KIND=menu; EXTRA=$SETTLE_SEC
  case $1 in
    title)        ARGS=(--es scene title) ;;
    hideout)      ARGS=(--es scene hideout --ei seed 7) ;;
    stash)        ARGS=(--es scene stash --ei seed 7) ;;
    traders)      ARGS=(--es scene traders --ei seed 7) ;;
    deploy)       ARGS=(--es scene deploy --ei seed 7) ;;
    chart)        EXTRA=$((SETTLE_SEC + 3)); ARGS=(--es scene chart --ei seed 7) ;;
    result_got)   ARGS=(--es scene result --es result got --ei seed 7) ;;
    result_early) ARGS=(--es scene result --es result early --ei seed 7) ;;
    result_lost)  ARGS=(--es scene result --es result lost --ei seed 7) ;;
    result_left)  ARGS=(--es scene result --es result left --ei seed 7) ;;
    first_raid)   KIND=raid; EXTRA=0;  ARGS=(--es scene raid --es mood lowtide --ei seed 7 --ez god true --ef x 49.5 --ef y 41.5) ;;
    fight)        KIND=raid; EXTRA=10; ARGS=(--es scene raid --es mood lowtide --ei seed 7 --ez god true --ez auto true) ;;
    loot)         KIND=raid; EXTRA=2;  ARGS=(--es scene loot --es mood lowtide --ei seed 7 --ez god true) ;;
    night)        KIND=raid; EXTRA=2;  ARGS=(--es scene raid --es mood deadwater --ei seed 7 --ez god true --ef x 48.5 --ef y 56.9) ;;
    fog)          KIND=raid; EXTRA=2;  ARGS=(--es scene raid --es mood fret --ei seed 7 --ez god true --ef x 78.5 --ef y 47.5) ;;
    rain)         KIND=raid; EXTRA=2;  ARGS=(--es scene raid --es mood rain --ei seed 7 --ez god true --ef x 52.5 --ef y 12.5) ;;
    boss)         KIND=raid; EXTRA=2;  ARGS=(--es scene raid --es mood lowtide --ei seed 7 --ez god true --ez keeper true --ef x 96.5 --ef y 62.5) ;;
    *) echo "capture.sh: unknown scene '$1'; use one of ${SCENES[*]}" >&2; return 2 ;;
  esac
}

adb() { bash tools/emu.sh adb "$@"; }

# Another lane's app may show "isn't responding" over the screen: press Wait and leave it alone.
press_wait_if_not_responding() {
  local dump at
  dump=$(timeout 25 bash tools/emu.sh adb shell uiautomator dump /dev/tty 2>/dev/null | tr -d '\r' | tr '>' '\n') || return 0
  printf '%s' "$dump" | grep -qF "isn't responding" || return 0
  at=$(printf '%s' "$dump" | grep -F 'text="Wait"' | head -1 \
    | sed -nE 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/p' | awk '{ printf "%d %d", ($1 + $3) / 2, ($2 + $4) / 2 }')
  [ -n "$at" ] || { echo "capture.sh: a not-responding dialog is showing but has no Wait button" >&2; return 0; }
  echo "capture.sh: pressing Wait on a not-responding dialog at $at" >&2
  adb shell input tap $at
  sleep 2
}

# One picture, run while the phone is held.
shoot_one() {
  local name=$1
  scene_spec "$name"
  mkdir -p "$RAW"
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell am force-stop "$PKG"
  adb logcat -c
  adb shell am start -n "$PKG/com.blarkov.game.MainActivity" "${ARGS[@]}" >/dev/null
  if [ "$KIND" = raid ]; then
    local waited=0
    until adb logcat -d -s BlarkovGl:I | grep -q 'faded in'; do
      if [ $waited -ge $RAID_READY_SEC ]; then
        echo "capture.sh: $name: no 'faded in' after ${RAID_READY_SEC}s" >&2
        adb logcat -d -s BlarkovGl:V Blarkov:V AndroidRuntime:E | tail -15 >&2
        adb shell am force-stop "$PKG"
        return 1
      fi
      sleep 2; waited=$((waited + 2))
    done
    # A debug build prefers art pushed to files/dev-assets on the phone: such pictures would not show what the APK contains.
    if adb logcat -d -s BlarkovGl:W | grep -q 'using dev assets'; then
      echo "capture.sh: $PKG draws from files/dev-assets on the phone, not from the APK. Remove that folder and run again." >&2
      adb shell am force-stop "$PKG"
      return 1
    fi
  fi
  sleep "$EXTRA"
  press_wait_if_not_responding
  bash tools/emu.sh shot "$RAW/$name.png"
  adb shell am force-stop "$PKG"
}

# Takes the pictures one by one; each takes the phone's lock for itself.
shoot_all() {
  local list=("$@") s
  [ ${#list[@]} -gt 0 ] || list=("${SCENES[@]}")
  for s in "${list[@]}"; do scene_spec "$s"; done
  rm -rf "$RAW"; mkdir -p "$RAW"
  printf '%s\n' "${list[@]}" > "$RAW/order.txt"
  if [ "${CAPTURE_INSTALL:-}" = 1 ]; then
    bash tools/emu.sh lock bash tools/emu.sh adb install -r -g app/build/outputs/apk/debug/app-debug.apk
  fi
  for s in "${list[@]}"; do
    echo "capture.sh: $s" >&2
    # A lock wait that runs out (25 min) looks like a failed picture; only then try again.
    for attempt in 1 2 3 4 5 6; do
      t0=$SECONDS
      bash tools/emu.sh lock bash tools/capture.sh --one "$s" && continue 2
      [ $((SECONDS - t0)) -ge 1400 ] || break
      echo "capture.sh: $s waited too long for the phone, trying again" >&2
    done
    echo "capture.sh: $s failed" >&2; exit 1
  done
}

case "${1:-}" in
  --one) shoot_one "$2"; exit ;;
  --shoot) shift; shoot_all "$@"; exit ;;
  --compare) shift; exec "$PY" tools/capture-pack.py --compare "$@" ;;
  ""|-h|--help) sed -n 2,10p "$0"; exit 2 ;;
esac

out=$1; shift
mkdir -p "$out"
if [ -x "$HOME/android-sdk/platform-tools/adb" ]; then
  # Called inside WSL: there is no Python here, so the PNGs stay in $RAW for tools/capture-pack.py.
  shoot_all "$@"
  echo "capture.sh: PNGs are in $RAW; from Git Bash run: python tools/capture-pack.py $RAW $out art-build/contact-sheet.jpg" >&2
  exit 0
fi
# From Git Bash the phone tools live in WSL: take the pictures there, then make the JPEGs and the sheet here.
here=$(pwd -W)
export CAPTURE_PKG CAPTURE_INSTALL CAPTURE_RAW="$RAW" WSLENV="${WSLENV:+$WSLENV:}CAPTURE_PKG:CAPTURE_INSTALL:CAPTURE_RAW"
MSYS_NO_PATHCONV=1 wsl.exe -d Ubuntu-24.04 --cd "/mnt/$(printf '%s' "${here:0:1}" | tr A-Z a-z)${here:2}" -- bash tools/capture.sh --shoot "$@"
"$PY" tools/capture-pack.py "$RAW" "$out" art-build/contact-sheet.jpg
rm -rf "$RAW"
