#!/usr/bin/env bash
# What CI runs once the emulator is up, named one by one: tests/device/ci.sh database smoke native places
#   database    the data module's own tests on the phone's SQLite (the JVM tests use a bundled SQLite, the phone has its own)
#   start-time  how long the app takes to start: a few starts of this build alone, for the job's summary. It judges no number
#               (the machines differ too much), it fails when it cannot measure. Two versions: start-time.yml
#   any other   that file of the adb-driven tests (run.sh)
set -euo pipefail
cd "$(dirname "$0")"
[ $# -gt 0 ] || { echo "what is to be run? see the head of $0" >&2; exit 2; }
mkdir -p out && touch out/started        # the emulator booted: a failure from here on is a test failure, not a boot to retry
export BITIK_KEEP_EVIDENCE=1; rm -rf out/failures out/passed
# everything, also after something that failed: a round takes long, and one is to tell it all
failed=
for part in "$@"; do
  case "$part" in
    database) (cd ../.. && ./gradlew --console=plain :core:data:connectedDebugAndroidTest) ;;
    start-time) node start-time.js ;;
    *) ./run.sh "$part" ;;
  esac || failed="$failed $part"
done
[ -z "$failed" ] || { echo "FAILED:$failed"; exit 1; }
