#!/usr/bin/env bash
# Sourced by the emulator scripts. The CI emulator's own launcher sometimes hangs just after
# boot and Android puts "Pixel Launcher isn't responding" over everything, which fails every
# flow behind it. That is the emulator, not the app.
#
# Pressing Wait only brings it back a few seconds later, so the launcher is closed instead, and
# Android is told not to show these pop-ups again. That would hide one about Money too, so a flow
# that fails reports any hang of Money's from the log: see app_hangs.
clear_system_dialogs() {
  local tries=0 xml bounds
  adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1 || true
  while [ $tries -lt 3 ]; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 0
    xml="$(adb shell cat /sdcard/ui.xml 2>/dev/null)"
    grep -q "isn't responding" <<<"$xml" || return 0
    # One about Money is the app's own fault and has to be seen, so it stays up.
    if grep -q "Money isn't responding" <<<"$xml"; then
      echo "::error::Money stopped responding"
      return 0
    fi
    # The button's bounds look like [x1,y1][x2,y2]; tap its middle.
    bounds="$(grep -o 'text="Close app"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' <<<"$xml" \
      | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | head -1)"
    if [ -n "$bounds" ]; then
      read -r x1 y1 x2 y2 <<<"$(tr '[],' '   ' <<<"$bounds")"
      echo "Emulator launcher hung; closing it."
      adb shell input tap $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 ))
    else
      adb shell input keyevent KEYCODE_BACK
    fi
    sleep 3
    tries=$((tries + 1))
  done
}

# Any time Money itself stopped responding, from the device log.
app_hangs() {
  adb logcat -d 2>/dev/null | grep -A12 "ANR in com.moneytracker" | head -40 || true
}
