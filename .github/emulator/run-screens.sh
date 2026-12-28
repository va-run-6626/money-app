#!/usr/bin/env bash
# Runs inside the emulator step: installs the debug APK, sets the screen to the design's
# 390 x 844 dp frame, runs each Maestro flow in order and gathers the screenshots.
# One flow failing does not stop the others; the step fails at the end if any did.
set -uo pipefail

ROOT="${GITHUB_WORKSPACE:-$PWD}"
OUT="$ROOT/screens-out"
mkdir -p "$OUT/screens" "$OUT/maestro"
touch "$OUT/.started"

adb wait-for-device
. "$(dirname "$0")/system-dialogs.sh"
# The emulator starts with a 1170 x 2532 screen (-skin in the workflow); 480 dpi makes it 390 x 844 dp.
adb shell wm density 480
adb shell wm size
adb install -r "$ROOT/app/build/outputs/apk/debug/app-debug.apk" || { echo "::error::APK install failed"; exit 1; }
# Android 13 and later ask for notifications at run time; the nudge flow needs them on.
adb shell pm grant com.moneytracker android.permission.POST_NOTIFICATIONS || true

adb logcat -c || true
adb logcat -v time > "$OUT/logcat.txt" 2>&1 &
LOGCAT_PID=$!

status=0
cd "$OUT/screens"
for flow in "$ROOT"/.maestro/[0-9]*.yaml; do
  name="$(basename "$flow" .yaml)"
  echo "::group::$name"
  clear_system_dialogs
  if ! maestro test --format junit --output "$OUT/maestro/$name.xml" \
      --debug-output "$OUT/maestro/$name" "$flow"; then
    echo "::error::Flow $name failed"
    status=1
    # Enough to tell a crash from a slow screen without opening the run's files.
    echo "App crashes so far:"
    grep -A25 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -80 || true
    app_hangs
    echo "On screen now:"
    if adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; then
      adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]*"\|content-desc="[^"]*"' | grep -v '=""' | head -60 || true
    fi
  fi
  echo "::endgroup::"
done

kill "$LOGCAT_PID" 2>/dev/null || true

# Maestro versions differ on where takeScreenshot writes; gather them wherever they landed.
find "$HOME/.maestro" "$ROOT" -name 'screen-*.png' -newer "$OUT/.started" \
  -not -path "$OUT/screens/*" -exec cp {} "$OUT/screens/" \; 2>/dev/null || true

echo "Screenshots:"
ls -1 "$OUT/screens"
exit $status
