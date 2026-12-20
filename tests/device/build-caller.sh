#!/usr/bin/env bash
# Builds the test-only helper app (tests/device/caller) that hands files to Bitik like another app would.
# Output: tests/device/out/caller.apk, signed with a throwaway key made here. Needs the samples (tests/make_samples.py).
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-/opt/android}
BT=$SDK/build-tools/36.0.0
PLAT=$SDK/platforms/android-36/android.jar
B=out/caller-build
rm -rf "$B" && mkdir -p "$B/classes" "$B/assets/samples" "$B/gen"
for f in qidiruv.pdf qidiruv.docx qidiruv.txt; do cp "../.samples/$f" "$B/assets/samples/"; done
"$BT/aapt2" link -o "$B/unsigned.apk" -I "$PLAT" --manifest caller/AndroidManifest.xml -A "$B/assets" \
  --java "$B/gen" --min-sdk-version 24 --target-sdk-version 34 --version-code 1 --version-name test
javac -source 8 -target 8 -bootclasspath "$PLAT" -encoding UTF-8 -nowarn -Xlint:-options -d "$B/classes" $(find caller/src "$B/gen" -name '*.java')
"$BT/d8" --release --lib "$PLAT" --min-api 24 --output "$B" $(find "$B/classes" -name '*.class')
(cd "$B" && zip -q unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 "$B/unsigned.apk" "$B/aligned.apk"
keytool -genkeypair -keystore "$B/k.jks" -storetype PKCS12 -alias t -keyalg RSA -keysize 2048 -validity 30 \
  -storepass testtest -dname "CN=Bitik test caller" >/dev/null 2>&1
"$BT/apksigner" sign --ks "$B/k.jks" --ks-pass pass:testtest --out out/caller.apk "$B/aligned.apk"
echo "caller: $(ls -la out/caller.apk)"
