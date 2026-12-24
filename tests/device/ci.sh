#!/usr/bin/env bash
# What CI runs once the emulator is up: first the data module's own tests on the phone's SQLite (the JVM tests
# use a bundled SQLite, the phone has its own), then the adb-driven tests: tests/device/ci.sh [oldest]
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out && touch out/started        # the emulator booted: a failure from here on is a test failure, not a boot to retry
(cd ../.. && ./gradlew --console=plain :core:data:connectedDebugAndroidTest)
exec ./run.sh "$@"
