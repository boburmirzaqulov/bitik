#!/usr/bin/env bash
# Builds the two test-only helper apps: tests/device/caller hands files to Bitik like another app would, tests/device/reader tells what is on the screen.
# Output: tests/device/out/caller.apk and reader.apk, signed with a throwaway key made here. Needs the samples (tests/make_samples.py).
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-/opt/android}
BT=$SDK/build-tools/36.0.0
PLAT=$SDK/platforms/android-36/android.jar
K=out/caller-build
rm -rf "$K" && mkdir -p "$K/samples/samples"
for f in qidiruv.pdf qidiruv.docx qidiruv.txt data.json kop-varaq.xlsx jildli.zip parol.pdf buzuq.docx foto-kichik.jpg ovoz.wav video.mp4 video-ovoz.mp4 video.ts video-kesik.mp4; do cp "../.samples/$f" "$K/samples/samples/"; done
cp ../fixtures/rar/rar5-psw.rar "$K/samples/samples/"          # nothing free writes a locked RAR; its password is "password"
printf 'ism;soni\nolma;4711\n' > "$K/samples/samples/jadval.csv"          # a table that is changed on the phone
heic=../fixtures/heic/turned.heic          # as a phone names it, under a wrong name, and cut off before its picture
cp $heic "$K/samples/samples/foto.heic"; cp $heic "$K/samples/samples/nomi-jpg.jpg"; head -c 300 $heic > "$K/samples/samples/kesik.heic"
keytool -genkeypair -keystore "$K/k.jks" -storetype PKCS12 -alias t -keyalg RSA -keysize 2048 -validity 30 \
  -storepass testtest -dname "CN=Bitik test caller" >/dev/null 2>&1

app() { # its folder, more for aapt2 link
  local name=$1 B=$K/$1; shift
  mkdir -p "$B/classes" "$B/gen"
  if [ -d "$name/res" ]; then "$BT/aapt2" compile --dir "$name/res" -o "$B/res.zip"; set -- "$@" "$B/res.zip"; fi
  "$BT/aapt2" link -o "$B/unsigned.apk" -I "$PLAT" --manifest "$name/AndroidManifest.xml" \
    --java "$B/gen" --min-sdk-version 24 --target-sdk-version 34 --version-code 1 --version-name test "$@"
  javac -source 8 -target 8 -bootclasspath "$PLAT" -encoding UTF-8 -nowarn -Xlint:-options -d "$B/classes" $(find "$name/src" "$B/gen" -name '*.java')
  "$BT/d8" --release --lib "$PLAT" --min-api 24 --output "$B" $(find "$B/classes" -name '*.class')
  (cd "$B" && zip -q unsigned.apk classes.dex)
  "$BT/zipalign" -f -p 4 "$B/unsigned.apk" "$B/aligned.apk"
  "$BT/apksigner" sign --ks "$K/k.jks" --ks-pass pass:testtest --out "out/$name.apk" "$B/aligned.apk"
  echo "$name: $(ls -la "out/$name.apk")"
}
app caller -A "$K/samples"
app reader
