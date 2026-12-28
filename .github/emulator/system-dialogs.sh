#!/usr/bin/env bash
# Sourced by the emulator scripts. The CI emulator's own launcher sometimes hangs just after
# boot and Android puts "Pixel Launcher isn't responding" over everything, which fails every
# flow behind it. That is the emulator, not the app, so press Wait and carry on.
clear_system_dialogs() {
  local tries=0 xml bounds
  while [ $tries -lt 3 ]; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 0
    xml="$(adb shell cat /sdcard/ui.xml 2>/dev/null)"
    grep -q "isn't responding" <<<"$xml" || return 0
    # The Wait button's bounds look like [x1,y1][x2,y2]; tap its middle.
    bounds="$(grep -o 'text="Wait"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' <<<"$xml" \
      | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | head -1)"
    if [ -n "$bounds" ]; then
      read -r x1 y1 x2 y2 <<<"$(tr '[],' '   ' <<<"$bounds")"
      echo "Emulator launcher hung; pressing Wait."
      adb shell input tap $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 ))
    else
      adb shell input keyevent KEYCODE_BACK
    fi
    sleep 3
    tries=$((tries + 1))
  done
}
