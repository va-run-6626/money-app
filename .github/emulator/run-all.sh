#!/usr/bin/env bash
# The emulator step's whole job, in order: the screen walk on the debug app, then the restore
# drill on the ledger the walk left behind, then the release build on a wiped phone. Each part
# runs even if an earlier one failed, and the step fails at the end if any did.
set -uo pipefail
DIR="$(cd "$(dirname "$0")" && pwd)"

status=0
bash "$DIR/run-screens.sh" || status=1
bash "$DIR/run-restore-drill.sh" || status=1
bash "$DIR/run-release.sh" || status=1
exit $status
