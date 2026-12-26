#!/usr/bin/env bash
# What CI runs once the emulator is up: first the data module's own tests on the phone's SQLite (the JVM tests
# use a bundled SQLite, the phone has its own), then the adb-driven tests: tests/device/ci.sh [oldest]
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out && touch out/started        # the emulator booted: a failure from here on is a test failure, not a boot to retry
(cd ../.. && ./gradlew --console=plain :core:data:connectedDebugAndroidTest)
if [ $# -gt 0 ]; then exec ./run.sh "$@"; fi
./run.sh
./run.sh native
./run.sh upgrade
# On the current Android also how long the app takes to start: a few starts of this build alone, for the job's summary. It
# judges no number (the machines differ too much), it fails when it cannot measure. Two versions: start-time.yml.
exec node start-time.js
