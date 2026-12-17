#!/usr/bin/env bash
# The restore drill: proves a backup brings back everything, on a phone that has nothing.
#
# 1. Export the ledger the screen walk left behind (made-up accounts, entries and trackers) and
#    add a made-up plan to it, since no flow sets one.
# 2. Wipe the app, restore that file, open the app again and export once more.
# 3. The two exports must hold the same rows. Then a short flow checks the restored ledger shows.
#
# Uses the debug app's backup_to and restore_from switches, which a release build does not have.
set -uo pipefail

ROOT="${GITHUB_WORKSPACE:-$PWD}"
PKG=com.moneytracker
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

. "$(dirname "$0")/system-dialogs.sh"
echo "::group::restore drill"

fail() {
  echo "::error::Restore drill: $*"
  echo "What the app logged:"
  adb logcat -d -s MoneyBackup:I MoneyRestore:I AndroidRuntime:E | tail -n 40 || true
  adb shell run-as "$PKG" ls -la files 2>&1 | head -20 || true
  echo "::endgroup::"
  exit 1
}

# Writes a backup named $1 inside the app and copies it to $2. The app logs a line when the file
# is in place (MainActivity.backupTo), which is what this waits for.
export_to() {
  local name="$1" dest="$2" line=""
  adb logcat -c || true
  adb shell am start -W -n "$PKG/.ui.MainActivity" --es backup_to "$name" >/dev/null
  for _ in $(seq 1 30); do
    line="$(adb logcat -d -s MoneyBackup:I | grep "backup to $name:" | tail -n 1)"
    [ -n "$line" ] && break
    sleep 1
  done
  echo "$line"
  echo "$line" | grep -q 'Success' || return 1
  adb exec-out run-as "$PKG" cat "files/$name" > "$dest"
  [ -s "$dest" ]
}

# Rows only: the export time differs by design, and row order is the database's business.
normalise() {
  jq -S 'del(.exportedAt) | walk(if type == "array" then sort_by(tostring) else . end)' "$1"
}

adb shell am force-stop "$PKG"
export_to drill-a.json "$WORK/a.json" || fail "the first export did not appear"

# A made-up plan, so the plan's tables are part of what has to come back.
jq '.planSettings = {"id": 1, "netSalaryMinor": 8500000, "salaryDay": 1, "salaryMode": "FIXED",
                     "salaryWindowStart": 1, "salaryWindowEnd": 1, "funPerMonthMinor": 500000}
    | .dayTypes = [{"id": 901, "name": "Demo weekday", "amountMinor": 60000}]
    | .weekdays = [range(1; 8) | {"weekday": ., "dayTypeId": 901}]' \
  "$WORK/a.json" > "$WORK/source.json" || fail "could not add the demo plan"

for key in accounts transactions loans sips goals lendings; do
  n="$(jq ".$key | length" "$WORK/source.json")"
  echo "source $key: $n"
  [ "$n" -gt 0 ] || fail "the screen walk left no $key to restore; the drill would prove nothing"
done

# A phone that has never seen this ledger: the app removed and installed again.
adb uninstall "$PKG" >/dev/null || fail "could not remove the app"
adb install "$ROOT/app/build/outputs/apk/debug/app-debug.apk" >/dev/null || fail "could not install the app again"
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
adb push "$WORK/source.json" /data/local/tmp/drill-source.json >/dev/null || fail "push failed"
adb shell chmod 644 /data/local/tmp/drill-source.json
# Open the app once and wait until it has finished seeding its first-run rows (categories and
# the message rules),
# so nothing it seeds can land after the restore. The export also creates the files directory.
seeded=""
# Each try starts the app afresh: a backup is only written from a fresh start, so a try made while
# the app is already open would never answer, and the first try can land before the seeding is done.
for _ in $(seq 1 10); do
  adb shell am force-stop "$PKG"
  if export_to drill-seed.json "$WORK/seed.json" && [ "$(jq '(.categories | length) * (.parserRules | length)' "$WORK/seed.json")" -gt 0 ]; then
    seeded=yes; break
  fi
  sleep 2
done
[ -n "$seeded" ] || fail "the wiped app never finished its first start"
adb shell am force-stop "$PKG"
adb shell run-as "$PKG" cp /data/local/tmp/drill-source.json files/drill-source.json \
  || fail "could not hand the backup to the app"
adb shell rm -f /data/local/tmp/drill-source.json

adb logcat -c || true
adb shell am start -W -n "$PKG/.ui.MainActivity" --es restore_from "/data/data/$PKG/files/drill-source.json" >/dev/null
restored=""
for _ in $(seq 1 30); do
  restored="$(adb logcat -d -s MoneyRestore:I | grep 'restore of drill-source.json' | tail -n 1)"
  [ -n "$restored" ] && break
  sleep 1
done
echo "$restored"
echo "$restored" | grep -q 'Restored(' || fail "the restore did not report success"

# Opened again, the app sees the restored accounts and skips setup.
adb shell am force-stop "$PKG"
export_to drill-b.json "$WORK/b.json" || fail "the export after the restore did not appear"

if ! diff <(normalise "$WORK/source.json") <(normalise "$WORK/b.json") > "$WORK/diff.txt"; then
  echo "Rows that differ after the restore (made-up data):"
  head -80 "$WORK/diff.txt"
  fail "the restored ledger is not the one that was backed up"
fi
echo "Every row came back."
adb shell run-as "$PKG" rm -f files/drill-a.json files/drill-b.json files/drill-seed.json files/drill-source.json || true

cd "$WORK"
clear_system_dialogs
maestro test "$ROOT/.maestro/drill/restored.yaml" || fail "the restored ledger did not show in the app"
echo "::endgroup::"
