#!/usr/bin/env bash
# UI tour on an emulator: install the debug APK, enter the demo, visit every main screen in light and dark (plus the
# four tabs and a run with large text), save screenshots, and fail on a missing screen or any crash / ANR of the app.
# Run from android/ with an emulator attached (see .github/workflows/ui-tour.yml). Made for a 1080x2400 Pixel 7.
set -uo pipefail
PKG=app.baseline.debug
ACT=app.baseline.MainActivity
OUT=${OUT:-ui-tour}
mkdir -p "$OUT"
APK=$(ls app/build/outputs/apk/debug/*.apk | head -1)

# No single adb call may hang the tour: without a device, "adb shell settings" waits for ever.
adb() { timeout 90 adb "$@"; }

adb install -r -g "$APK" || { echo "::error::Could not install $APK"; exit 1; }
adb logcat -c
# Written as it happens, so the log survives when the emulator doesn't.
command adb logcat > "$OUT/logcat.txt" 2>/dev/null &
LOGCAT=$!
trap 'kill $LOGCAT 2>/dev/null' EXIT

# Stop at once when the emulator is gone, with what the host knows about why.
alive() {
  [ "$(adb get-state 2>/dev/null)" = device ] && return 0
  sleep 10
  [ "$(adb get-state 2>/dev/null)" = device ] && return 0
  echo "::error::The emulator went away ($1)"
  echo "--- emulator process"; pgrep -af qemu | cut -c1-160
  echo "--- memory"; free -m
  echo "--- kernel"; sudo dmesg 2>/dev/null | tail -15
  echo "--- last lines from the app and system"
  grep -E "app.baseline|FATAL|ANR|lowmemory|SurfaceFlinger|RenderThread|HWUI" "$OUT/logcat.txt" | tail -60
  exit 1
}
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

# A failed dump must not leave the previous screen's file behind.
dump() { adb shell "rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml 2>/dev/null"; }

# Tap the first node whose whole text or content-desc matches $1 (extended regex). Returns 1 when not on screen.
tap_text() {
  local xml b
  xml=$(dump)
  b=$(printf '%s' "$xml" | tr '>' '\n' | grep -E "(text|content-desc)=\"($1)\"" | head -1 | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | grep -oE '[0-9]+')
  [ -z "$b" ] && return 1
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
}

# System "isn't responding" dialogs (slow CI emulators) block the screen: wait them out.
clear_dialogs() {
  local i
  for i in 1 2 3; do
    dump | grep -q "isn.t responding" || return 0
    tap_text "Wait" || adb shell input keyevent KEYCODE_BACK
    sleep 2
  done
}

FAILS=0
fail() { echo "::error::$1"; FAILS=$((FAILS + 1)); }
shot() { sleep "${2:-3}"; alive "before $1"; clear_dialogs; adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1"; }
# The screen on display must contain $2 (a piece of the UI dump), else the tour fails at the end.
expect() {
  local i
  for i in 1 2 3; do
    dump | grep -qE "$2" && return 0
    sleep 2
  done
  fail "$1: expected '$2' on screen"
}
# An inner page: its title, and the back arrow that no tab has.
expect_page() { expect "$1" "text=\"$2\""; expect "$1 back arrow" 'content-desc="Back"'; }

swipe_up() { adb shell input swipe 540 1700 540 700 300; sleep 1; }
# Scroll until nothing moves any more.
to_end() {
  local i before now
  before=$(dump)
  for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
    swipe_up; now=$(dump)
    [ "$now" = "$before" ] && break
    before=$now
  done
}
# Scroll down until $1 shows, then tap it.
find_and_tap() {
  local i
  for i in 1 2 3 4 5 6 7 8; do
    tap_text "$1" && return 0
    swipe_up
  done
  return 1
}

start_tab() { adb shell am start -n "$PKG/$ACT" --ei baseline.tab "$1" -f 0x34000000 >/dev/null; }
# Tab n (0 Today, 1 Sleep, 2 Body, 3 Move) at its top, with any page above it closed. Going through another tab
# first resets the scroll position.
open_tab() { alive "opening tab $1"; start_tab $(( ($1 + 1) % 4 )); sleep 2; start_tab "$1"; sleep 3; }

# One text per tab that sits near the top and, unlike the tab's name, isn't in the bottom bar.
TAB_NAMES=(today sleep body move)
TAB_TEXTS=('text="Last night' 'content-desc="Sleep stages' 'text="Body fat"' 'active minutes"')

tabs() {
  local mode=$1 i
  for i in 0 1 2 3; do
    open_tab "$i"
    shot "$mode-tab$i-${TAB_NAMES[$i]}"
    expect "$mode ${TAB_NAMES[$i]}" "${TAB_TEXTS[$i]}"
    to_end
    shot "$mode-tab$i-${TAB_NAMES[$i]}-end" 1
  done
}

# page <mode> <name> <tab> <text to tap> <title of the page it opens>
page() {
  local mode=$1 name=$2
  open_tab "$3"
  if find_and_tap "$4"; then
    shot "$mode-$name"
    expect_page "$mode $name" "$5"
    to_end
    shot "$mode-$name-end" 1
  else
    fail "$mode $name: '$4' not found on the ${TAB_NAMES[$3]} tab"
  fi
}

pages() {
  local mode=$1
  page "$mode" hrv        2 "HRV" "HRV"
  page "$mode" healthspan 2 "Healthspan estimate|Healthspan" "Healthspan"
  page "$mode" labs       2 "[0-9]+ of [0-9]+ labs in range" "Lab reports"
  page "$mode" bodycomp   2 "Body fat" "Body composition"
  page "$mode" all        2 "See all" "All metrics"
  page "$mode" settings   0 "Settings" "Settings"
}

# Scroll down until the screen contains $2, else fail. For cards further down a page.
expect_below() {
  local i
  for i in 1 2 3 4 5 6 7 8; do
    dump | grep -qE "$2" && return 0
    swipe_up
  done
  fail "$1: '$2' not found further down"
}

# workout <mode> <name> <row to tap on Move, also the page's title> <what must show further down>...
# After it, Back must return to the list where it was left, so the tapped row is on screen without scrolling.
workout() {
  local mode=$1 name=$2 title=$3 want
  shift 3
  open_tab 3
  if ! find_and_tap "$title"; then fail "$mode $name: '$title' not found on Move"; return; fi
  shot "$mode-$name"
  expect_page "$mode $name" "$title"
  for want in "$@"; do expect_below "$mode $name" "$want"; done
  to_end
  shot "$mode-$name-end" 1
  adb shell input keyevent KEYCODE_BACK; sleep 2
  expect "$mode $name, back on Move" "text=\"$title\""
  dump | grep -q 'content-desc="Back"' && fail "$mode $name: Back did not close the page"
}

HEART='content-desc="Heart rate during the workout'
run_page() { workout "$1" run "Running" "$HEART" 'text="Time in each zone"' 'text="Splits"'; }
strength_page() { workout "$1" strength "Strength training" "$HEART" 'text="Time in each zone"'; }

# Let the freshly booted system settle so the launcher doesn't ANR over the app.
adb shell input keyevent KEYCODE_HOME; sleep 45; clear_dialogs
adb shell cmd uimode night no
adb shell am start -n "$PKG/$ACT" >/dev/null
shot 00-welcome 8
expect "welcome" 'text="Connect your bridge"'
# The demo button may sit below the fold on small screens.
find_and_tap "Explore with demo data" || fail "welcome: no demo button"
sleep 8
clear_dialogs
if ! dump | grep -q 'content-desc="Settings"'; then
  echo "::error::Could not enter the demo"; dump > "$OUT/no-demo.xml"; adb exec-out screencap -p > "$OUT/no-demo.png"
  grep -A25 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -60
  exit 1
fi

adb shell cmd uimode night no;  sleep 3; tabs light; pages light; run_page light; strength_page light
adb shell cmd uimode night yes; sleep 3; tabs dark;  pages dark;  run_page dark;  strength_page dark
adb shell cmd uimode night no
adb shell settings put system font_scale 1.3; sleep 3
tabs font130; run_page font130
adb shell settings put system font_scale 1.0

alive "at the end"
# Only the app's own crashes: system apps on a CI emulator crash now and then.
if grep -A3 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "Process: $PKG" || grep -q "ANR in $PKG" "$OUT/logcat.txt"; then
  echo "::error::Crash or ANR during the UI tour"
  grep -E -A25 "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" | head -80
  exit 1
fi
if [ "$FAILS" -gt 0 ]; then echo "::error::$FAILS screen check(s) failed"; exit 1; fi
echo "UI tour clean: $(ls "$OUT"/*.png | wc -l) screenshots"
