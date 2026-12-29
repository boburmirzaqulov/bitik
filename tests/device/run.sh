#!/usr/bin/env bash
# Device tests against the device adb sees (an emulator; a real phone only with BITIK_DEVICE_WIPE=1,
# because the tests reinstall Bitik and clear its data).
#   tests/device/run.sh          smoke.test.js: the whole app on a current Android (CI: API 35)
#   tests/device/run.sh native   native.test.js: the native home page over the WebView (an emulator only)
#   tests/device/run.sh viewer   viewer.test.js: the native bars and windows over an open document (an emulator only)
#   tests/device/run.sh heic     heic.test.js: HEIC photos, which Android unpacks for the page (an emulator only)
#   tests/device/run.sh places   places.test.js: the player, archives, passwords and the card of a file that does not open (an emulator only)
#   tests/device/run.sh upgrade  upgrade.test.js: a user's data through an update from Bitik-old.apk, Bitik-mid.apk and Bitik-last.apk, a kill, a backup (an emulator only)
#   tests/device/run.sh oldest   oldest.test.js: the Android part on the oldest Android the app supports (CI: API 24)
# Needs: Bitik-sinov.apk (./build.sh), the samples (python3 tests/make_samples.py), Node 22, adb, JDK + Android SDK
# for the test caller app. Evidence of failures goes to tests/device/out/failures/.
set -euo pipefail
cd "$(dirname "$0")"
[ -f out/caller.apk ] && [ -f out/reader.apk ] || ./build-caller.sh
[ -n "${BITIK_KEEP_EVIDENCE:-}" ] || rm -rf out/failures out/passed          # ci.sh runs several files, one after the other
mkdir -p out && touch out/started        # CI: the emulator booted (see the retry in .github/workflows/ci.yml)
exec node --test --test-concurrency=1 --test-reporter=spec "${1:-smoke}.test.js"
