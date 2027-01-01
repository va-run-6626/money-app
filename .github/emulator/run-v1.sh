#!/usr/bin/env bash
# Installs the version 1 release build, walks it, then closes it and checks that nothing was lost.
set -uo pipefail
ROOT="${GITHUB_WORKSPACE:-$PWD}"
. "$ROOT/.github/emulator/system-dialogs.sh"

mkdir -p "$ROOT/screens-out" && cd "$ROOT/screens-out" || exit 1
adb install "$ROOT/v1/build/outputs/apk/release/v1-release.apk" || exit 1
clear_system_dialogs
# Maestro keeps its pictures, the one of a failed step included, in its own folder.
trap 'cp -r "$HOME/.maestro/tests/." "$ROOT/screens-out/" 2>/dev/null || true' EXIT
if ! maestro test "$ROOT/.maestro/v1/walk.yaml"; then
  adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -60
  exit 1
fi
