#!/usr/bin/env bash
# What CI runs once the emulator is up: first the data module's own tests on the phone's SQLite (the JVM tests
# use a bundled SQLite, the phone has its own), then the adb-driven tests: tests/device/ci.sh [oldest]
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out && touch out/started        # the emulator booted: a failure from here on is a test failure, not a boot to retry
# everything, also after something that failed: a round takes long, and one is to tell it all
failed=
(cd ../.. && ./gradlew --console=plain :core:data:connectedDebugAndroidTest) || failed=" database"
export BITIK_KEEP_EVIDENCE=1; rm -rf out/failures out/passed
if [ $# -gt 0 ]; then ./run.sh "$@" || failed="$failed $1"; [ -z "$failed" ] || { echo "FAILED:$failed"; exit 1; }; exit; fi
for file in "" native viewer heic upgrade; do ./run.sh $file || failed="$failed ${file:-smoke}"; done
# On the current Android also how long the app takes to start: a few starts of this build alone, for the job's summary. It
# judges no number (the machines differ too much), it fails when it cannot measure. Two versions: start-time.yml.
node start-time.js || failed="$failed start-time"
[ -z "$failed" ] || { echo "FAILED:$failed"; exit 1; }
