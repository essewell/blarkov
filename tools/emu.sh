#!/usr/bin/env bash
# Runs the Blarkov test phone inside WSL. Call from WSL:  bash tools/emu.sh <command>
#   boot            start the emulator in the foreground (keep it running in its own task)
#   wait            block until Android has finished booting
#   adb <args...>   run adb against it
#   shot <file>     save a screenshot (PNG)
#   video <s> <file>  record <s> seconds of video (MP4)
#   lock <cmd...>   run a command while holding the phone, so parallel jobs take turns
#   stop            shut the emulator down
set -euo pipefail

SDK="$HOME/android-sdk"
AVD_NAME="${BLARKOV_AVD:-blarkov_p10}"
AVD_DIR="$HOME/.android/avd/$AVD_NAME.avd"
PORT="${BLARKOV_PORT:-5554}"
SERIAL="emulator-$PORT"
LOCK_FILE="/tmp/blarkov-$SERIAL.lock"
LOCK_WAIT_SEC=1500
BOOT_WAIT_SEC=300
export ANDROID_SDK_ROOT="$SDK" ANDROID_HOME="$SDK" ANDROID_AVD_HOME="$HOME/.android/avd"
# Own adb server port: the default one may belong to another tool on this PC.
export ANDROID_ADB_SERVER_PORT="${BLARKOV_ADB_PORT:-5137}"
adb() { "$SDK/platform-tools/adb" -s "$SERIAL" "$@"; }

make_avd() {
  [ -f "$AVD_DIR/config.ini" ] && return
  mkdir -p "$AVD_DIR"
  printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-36\n' "$AVD_DIR" > "$ANDROID_AVD_HOME/$AVD_NAME.ini"
  # Screen matches a Pixel 10: 1080 x 2424 at 420 dpi.
  cat > "$AVD_DIR/config.ini" <<EOF
AvdId=$AVD_NAME
avd.ini.displayname=$AVD_NAME
abi.type=x86_64
hw.cpu.arch=x86_64
hw.cpu.ncore=4
hw.ramSize=3072
vm.heapSize=512
disk.dataPartition.size=6G
image.sysdir.1=system-images/android-36/google_apis/x86_64/
tag.id=google_apis
hw.lcd.width=1080
hw.lcd.height=2424
hw.lcd.density=420
hw.gpu.enabled=yes
hw.keyboard=yes
hw.audioOutput=yes
hw.audioInput=no
hw.camera.back=none
hw.camera.front=none
fastboot.forceColdBoot=yes
EOF
}

case "${1:-}" in
  boot)
    make_avd
    exec "$SDK/emulator/emulator" -avd "$AVD_NAME" -port "$PORT" -no-window -no-snapshot -no-boot-anim \
      -no-metrics -gpu "${BLARKOV_GPU:-swiftshader_indirect}" ;;
  wait)
    end=$((SECONDS + BOOT_WAIT_SEC))
    until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
      [ $SECONDS -lt $end ] || { echo "The emulator did not boot in ${BOOT_WAIT_SEC}s" >&2; exit 1; }
      sleep 2
    done
    echo "booted: $SERIAL" ;;
  adb) shift; adb "$@" ;;
  shot) adb exec-out screencap -p > "$2"; [ -s "$2" ] || { echo "Empty screenshot: $2" >&2; exit 1; } ;;
  video)
    adb shell screenrecord --time-limit "$2" /sdcard/blarkov.mp4
    adb pull -q /sdcard/blarkov.mp4 "$3"; adb shell rm /sdcard/blarkov.mp4 ;;
  lock) shift; exec flock -w "$LOCK_WAIT_SEC" "$LOCK_FILE" "$@" ;;
  stop) adb emu kill ;;
  *) sed -n '2,10p' "$0"; exit 2 ;;
esac
