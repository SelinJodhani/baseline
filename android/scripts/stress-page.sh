#!/usr/bin/env bash
# Diagnosis only (branch diag/run-page): opens one workout page again and again, each time with a fresh app process and
# no cached shaders, and reports at which opening the emulator dies. Usage: stress-page.sh <row title> <times>
set -uo pipefail
TITLE=$1; TIMES=$2
PKG=app.baseline.debug; ACT=app.baseline.MainActivity
OUT=ui-tour; mkdir -p "$OUT"
adb() { timeout 60 adb "$@"; }

dump() { adb shell "rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml 2>/dev/null"; }
tap_text() {
  local b
  b=$(dump | tr '>' '\n' | grep -E "(text|content-desc)=\"($1)\"" | head -1 | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | grep -oE '[0-9]+')
  [ -z "$b" ] && return 1
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
}
find_and_tap() {
  local i
  for i in 1 2 3 4 5 6; do tap_text "$1" && return 0; adb shell input swipe 540 1700 540 700 300; sleep 1; done
  return 1
}
up() { [ "$(adb get-state 2>/dev/null)" = device ] && return 0; sleep 10; [ "$(adb get-state 2>/dev/null)" = device ]; }

adb install -r -g "$(ls app/build/outputs/apk/debug/*.apk | head -1)" || exit 1
command adb logcat > "$OUT/logcat.txt" 2>/dev/null &
trap 'kill %1 2>/dev/null' EXIT
# Same animation settings as the tour.
for s in window_animation_scale transition_animation_scale; do adb shell settings put global $s 0; done
adb shell settings put global animator_duration_scale 0
adb shell input keyevent KEYCODE_HOME; sleep 40
adb shell am start -n "$PKG/$ACT" >/dev/null; sleep 8
find_and_tap "Explore with demo data" || { echo "::error::no demo button"; exit 1; }
sleep 8

opened=0; missed=0
for n in $(seq 1 "$TIMES"); do
  if [ $((n % 2)) = 0 ]; then adb shell cmd uimode night yes; else adb shell cmd uimode night no; fi >/dev/null
  adb shell am force-stop "$PKG"
  adb shell "run-as $PKG sh -c 'rm -rf code_cache/*'"
  adb shell am start -n "$PKG/$ACT" --ei baseline.tab 3 -f 0x34000000 >/dev/null; sleep 5
  up || { echo "RESULT died before opening $n (not on the page)"; exit 1; }
  if ! find_and_tap "$TITLE"; then
    up || { echo "RESULT died on Move before opening $n"; exit 1; }
    missed=$((missed + 1)); echo "opening $n: row not found"; continue
  fi
  sleep 4
  if ! up; then
    echo "RESULT died on opening $n, after $opened good ones"
    sudo dmesg | grep -iE "segfault|trap|qemu|oom|killed" | tail
    ls -laR /tmp/android-runner 2>/dev/null | head -40
    exit 1
  fi
  if dump | grep -q 'content-desc="Heart rate during the workout\|content-desc="Back"'; then opened=$((opened + 1)); else missed=$((missed + 1)); echo "opening $n: page not seen"; fi
done
adb exec-out screencap -p > "$OUT/last.png"
echo "RESULT survived: $opened good openings, $missed missed"
