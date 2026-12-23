#!/usr/bin/env bash
# Diagnosis only (branch diag/run-page): opens one workout page again and again, each time with a fresh app process and
# no cached shaders, and reports at which opening the emulator freezes. Usage: stress-page.sh <row title> <times>
set -uo pipefail
TITLE=$1; TIMES=$2
PKG=app.baseline.debug; ACT=app.baseline.MainActivity
OUT=ui-tour; mkdir -p "$OUT"
adb() { timeout 25 adb "$@"; }

# Alive means it still answers: a frozen emulator stays listed as a device for about a minute.
up() { [ "$(adb shell echo ok 2>/dev/null | tr -d '\r')" = ok ]; }
froze() {
  echo "RESULT froze $1, after $opened good openings"
  local pid; pid=$(pgrep -f qemu-system | head -1)
  if [ -n "$pid" ]; then
    top -H -b -n 1 -p "$pid" | head -20 | tee "$OUT/threads.txt"
    sudo timeout 40 gdb -p "$pid" -batch -ex "thread apply all bt 25" > "$OUT/backtrace.txt" 2>&1
    echo "backtrace: $(wc -l < "$OUT/backtrace.txt") lines"
  else echo "emulator process already gone"; fi
  exit 1
}
dump() { adb shell "rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml 2>/dev/null"; }
tap_text() {
  local b
  b=$(dump | tr '>' '\n' | grep -E "(text|content-desc)=\"($1)\"" | head -1 | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | grep -oE '[0-9]+')
  [ -z "$b" ] && return 1
  set -- $b
  echo "tap at $(date +%T)"
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
}
find_and_tap() {
  local i
  for i in 1 2 3 4 5 6; do tap_text "$1" && return 0; up || return 1; adb shell input swipe 540 1700 540 700 300; sleep 1; done
  return 1
}

opened=0; missed=0
timeout 120 adb install -r -g "$(ls app/build/outputs/apk/debug/*.apk | head -1)" || exit 1
command adb logcat > "$OUT/logcat.txt" 2>/dev/null &
trap 'kill %1 2>/dev/null' EXIT
# Same animation settings as the tour.
for s in window_animation_scale transition_animation_scale; do adb shell settings put global $s 0; done
adb shell settings put global animator_duration_scale 0
adb shell input keyevent KEYCODE_HOME; sleep 40
adb shell am start -n "$PKG/$ACT" >/dev/null; sleep 8
find_and_tap "Explore with demo data" || { echo "::error::no demo button"; exit 1; }
sleep 8

for n in $(seq 1 "$TIMES"); do
  if [ $((n % 2)) = 0 ]; then adb shell cmd uimode night yes; else adb shell cmd uimode night no; fi >/dev/null
  adb shell am force-stop "$PKG"
  adb shell "run-as $PKG sh -c 'rm -rf code_cache/*'"
  adb shell am start -n "$PKG/$ACT" --ei baseline.tab 3 -f 0x34000000 >/dev/null; sleep 5
  up || froze "on the Move list, before opening $n"
  if ! find_and_tap "$TITLE"; then
    up || froze "while tapping the row, opening $n"
    missed=$((missed + 1)); echo "opening $n: row not found"; continue
  fi
  sleep 4
  up || froze "on opening $n"
  if dump | grep -q 'content-desc="Back"'; then opened=$((opened + 1)); else missed=$((missed + 1)); echo "opening $n: page not seen"; fi
done
adb exec-out screencap -p > "$OUT/last.png"
echo "RESULT survived: $opened good openings, $missed missed"
