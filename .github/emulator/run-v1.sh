#!/usr/bin/env bash
# Installs the version 1 release build, walks it, then removes the app with everything in it,
# installs it again, and restores the backup.
set -uo pipefail
ROOT="${GITHUB_WORKSPACE:-$PWD}"
. "$ROOT/.github/emulator/system-dialogs.sh"

mkdir -p "$ROOT/screens-out" && cd "$ROOT/screens-out" || exit 1
adb install "$ROOT/v1/build/outputs/apk/release/v1-release.apk" || exit 1
clear_system_dialogs
# Maestro keeps its pictures, the one of a failed step included, in its own folder.
trap 'cp -r "$HOME/.maestro/tests/." "$ROOT/screens-out/" 2>/dev/null || true' EXIT
walk() {
  maestro test "$ROOT/.maestro/v1/$1.yaml" && return
  echo "What the screen showed when $1 stopped:"
  adb shell dumpsys activity activities | grep -m1 -i "ResumedActivity"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null && adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]\+"'
  adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -60
  exit 1
}
walk walk
adb uninstall com.moneytracker.v1 || exit 1
adb install "$ROOT/v1/build/outputs/apk/release/v1-release.apk" || exit 1
walk restore
