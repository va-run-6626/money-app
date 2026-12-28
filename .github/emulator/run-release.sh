#!/usr/bin/env bash
# The release build on a wiped phone: the shrunk, signed app has to install, start and get through
# setup, logging, every tab, settings and the trackers, the same flows the debug app walks.
# Shrinking can break code that is only reached by name, and this is where that would show.
#
# The flows take screenshots as they go; they are written to a scratch folder that is deleted at
# the end, since the debug walk already keeps the set for comparing with the design.
set -uo pipefail

ROOT="${GITHUB_WORKSPACE:-$PWD}"
PKG=com.moneytracker
APK="$ROOT/app/build/outputs/apk/release/app-release.apk"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

. "$(dirname "$0")/system-dialogs.sh"
echo "::group::release build"
[ -f "$APK" ] || { echo "::error::No signed release APK at $APK"; echo "::endgroup::"; exit 1; }

# The debug and release builds are signed by different keys, so one cannot replace the other.
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install "$APK" || { echo "::error::The release APK did not install"; echo "::endgroup::"; exit 1; }
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
echo "::endgroup::"

status=0
cd "$WORK"
for flow in "$ROOT"/.maestro/0[1-6]_*.yaml; do
  name="$(basename "$flow" .yaml)"
  echo "::group::release $name"
  clear_system_dialogs
  if ! maestro test "$flow"; then
    echo "::error::Release build: flow $name failed"
    status=1
    adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -60 || true
    app_hangs
  fi
  echo "::endgroup::"
done
# Anything Maestro wrote elsewhere for these runs goes too.
find "$HOME/.maestro" -name 'screen-*.png' -newer "$APK" -delete 2>/dev/null || true
exit $status
