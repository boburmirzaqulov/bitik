#!/usr/bin/env bash
# Builds Bitik for Google Play without Gradle:
#   aapt2 (proto) -> javac -> d8 -> bundletool build-bundle -> jarsigner  =>  Bitik.aab
#   bundletool build-apks --mode=universal                                 =>  Bitik-sinov.apk (for testing)
#   ./build.sh --assets  prepares only assets/ (web app + CSP), enough for the browser tests in tests/
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-/opt/android}
BT=$SDK/build-tools/36.0.0
PLAT=$SDK/platforms/android-36/android.jar
BUNDLETOOL="java -jar ${BUNDLETOOL_JAR:-$SDK/bundletool/bundletool-all.jar}"
LIBS=${LIBS:-$PWD/libs}   # filled by ./setup-libs.sh
VERSION_CODE=32
VERSION_NAME=3.8.0
KEYS=keys; KS=$KEYS/bitik-upload.jks; ALIAS=upload; PW=$KEYS/parol.txt

rm -rf build && mkdir -p build/gen build/classes build/dex build/base

# 1. web app into assets (offline: local libraries and fonts)
rm -rf assets/pdfjs assets/libarchive assets/*.js assets/*.html
mkdir -p assets/pdfjs assets/libarchive
cp "$LIBS/jszip-3.10.1/package/dist/jszip.min.js" assets/
cp "$LIBS/mammoth-1.6.0/package/mammoth.browser.min.js" assets/
cp "$LIBS/xlsx-0.20.3/package/dist/xlsx.full.min.js" assets/
cp "$LIBS/docx-preview-0.4.1/package/dist/docx-preview.min.js" assets/
cp "$LIBS/pptx-preview-1.0.7/package/dist/pptx-preview.umd.js" assets/
cp "$LIBS/pdfjs-dist-3.11.174/package/legacy/build/pdf.min.js" "$LIBS/pdfjs-dist-3.11.174/package/legacy/build/pdf.worker.min.js" assets/pdfjs/
cp -r "$LIBS/pdfjs-dist-3.11.174/package/cmaps" "$LIBS/pdfjs-dist-3.11.174/package/standard_fonts" assets/pdfjs/
cp "$LIBS/libarchive/package/dist/libarchive.js" "$LIBS/libarchive/package/dist/worker-bundle.js" "$LIBS/libarchive/package/dist/libarchive.wasm" assets/libarchive/
cp web/index.html assets/index.html
[ -f web/licenses.html ] && cp web/licenses.html assets/licenses.html
cat web/i18n-dict.js web/i18n-core.js > assets/i18n.js
cp web/safe.js assets/safe.js
cp web/imgworker.js assets/imgworker.js
cp web/errlog.js assets/errlog.js
cp web/theme.js assets/theme.js
cp web/thumbs.js assets/thumbs.js
sed -i "s/__VERSION__/$VERSION_NAME/g" assets/index.html assets/errlog.js
python3 - <<'PY'
import re
s = open('editor-src.html', encoding='utf-8').read()
s = re.sub(r'<link rel="preconnect"[^>]*>\n', '', s)
s = re.sub(r'<link rel="stylesheet" href="https://fonts\.googleapis\.com[^"]*">', '<link rel="stylesheet" href="fonts/fonts.css">', s)
s = s.replace('https://cdn.jsdelivr.net/npm/jszip@3.10.1/dist/jszip.min.js', 'jszip.min.js')
s = s.replace('https://cdn.jsdelivr.net/npm/mammoth@1.6.0/mammoth.browser.min.js', 'mammoth.browser.min.js')
# offline build: no internet hint (strings must match web/i18n-dict.js so the message is translated)
s = s.replace('Kutubxona yuklanmadi. Internetni tekşirib, qayta urining.', 'Içki kutubxona yuklanmadi. Ilovani qayta oçing.')
assert 'googleapis' not in s and 'jsdelivr' not in s and 'Internetni' not in s
page = ('<!doctype html>\n<html lang="uz"><head><meta charset="utf-8">'
        '<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,viewport-fit=cover">'
        '<style>:root{padding-top:env(safe-area-inset-top);padding-bottom:env(safe-area-inset-bottom)}body{margin:0}img{max-width:100%}</style>'
        '<script src="safe.js"></script><script src="errlog.js"></script><script src="theme.js"></script>'
        '</head><body>\n' + s + '\n</body></html>\n')
open('assets/editor.html', 'w', encoding='utf-8').write(page)
PY

# Content-Security-Policy: only the app's own script files may run (listed one by one; inline scripts by hash),
# so javascript: links, on*= handlers and any file the user opened (/__file/...) can never become code.
python3 - <<'PY'
import base64, glob, hashlib, re
ORIGIN = 'https://appassets.androidplatform.net'
scripts = sorted(f[len('assets/'):] for f in glob.glob('assets/**/*.js', recursive=True))
workers = [f for f in scripts if 'worker' in f]
assert scripts and workers, 'no scripts found in assets/'
src = lambda files: ' '.join('%s/%s' % (ORIGIN, f) for f in files)
for name in ('index.html', 'editor.html', 'licenses.html'):
    p = 'assets/' + name
    s = open(p, encoding='utf-8', newline='').read()
    assert '\r' not in s, p + ': CRLF line endings would change the script hash'
    inline = re.findall(r'<script>(.*?)</script>', s, re.S)
    tags = re.findall(r'<script\b[^>]*>', s)
    assert len([t for t in tags if 'src=' not in t]) == len(inline), p + ': an inline <script> with attributes would not be hashed'
    hashes = ' '.join("'sha256-%s'" % base64.b64encode(hashlib.sha256(m.encode('utf-8')).digest()).decode() for m in inline)
    csp = ("default-src 'self'; script-src %s %s 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; "
           "media-src 'self' blob:; font-src 'self' data: blob:; connect-src 'self' data: blob:; worker-src %s; "
           "frame-src 'self'; object-src 'none'; base-uri 'none'; form-action 'none'") % (src(scripts), hashes, src(workers))
    s, n = re.subn(r'(<meta charset="utf-8">)', lambda m: m.group(1) + '<meta http-equiv="Content-Security-Policy" content="%s">' % csp, s, count=1)
    assert n == 1, p + ': <meta charset="utf-8"> not found'
    open(p, 'w', encoding='utf-8', newline='').write(s)
    print('CSP', name, len(inline), 'inline script(s),', len(scripts), 'script files')
PY

# "./build.sh --assets" stops here: the web app is complete in assets/ and can be tested in a browser
# (tests/), without the Android SDK or the signing key.
if [ "${1:-}" = "--assets" ]; then echo "assets ready"; exit 0; fi

# 2. upload key (created once; keep keys/ safe — every future update must be signed with it)
if [ ! -f "$KS" ]; then
  mkdir -p "$KEYS"
  python3 -c "import secrets,string; a=string.ascii_letters+string.digits; print(''.join(secrets.choice(a) for _ in range(32)))" > "$PW"
  keytool -genkeypair -keystore "$KS" -storetype PKCS12 -alias "$ALIAS" -keyalg RSA -keysize 4096 -validity 12000 \
    -storepass:file "$PW" -dname "CN=Bitik, O=Bitik, L=Tashkent, C=UZ" >/dev/null 2>&1
fi

# 3. resources + manifest in protobuf form (what an app bundle needs)
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link --proto-format -o build/proto.zip -I "$PLAT" --manifest AndroidManifest.xml -A assets \
  --java build/gen build/res.zip --min-sdk-version 24 --target-sdk-version 36 \
  --version-code $VERSION_CODE --version-name $VERSION_NAME

# 4. code
javac -source 8 -target 8 -bootclasspath "$PLAT:$BT/core-lambda-stubs.jar" -encoding UTF-8 -nowarn -Xlint:-options \
  -d build/classes $(find src build/gen -name '*.java')
(cd build/classes && jar cf ../classes.jar .)
"$BT/d8" --release --lib "$PLAT" --min-api 24 --output build/dex build/classes.jar

# 5. base module: manifest/, dex/, res/, assets/, resources.pb
(cd build/base && unzip -q ../proto.zip && mkdir -p manifest dex && mv AndroidManifest.xml manifest/ && cp ../dex/classes.dex dex/)
(cd build/base && zip -qr ../base.zip .)
cat > build/BundleConfig.json <<'JSON'
{ "compression": { "uncompressedGlob": ["assets/**/*.woff2", "assets/**/*.wasm", "assets/**/*.bcmap"] } }
JSON
$BUNDLETOOL build-bundle --modules=build/base.zip --config=build/BundleConfig.json --output=build/unsigned.aab 2>&1 | grep -v "^Picked up" || true

# 6. sign the bundle with the upload key, check it
jarsigner -keystore "$KS" -storepass:file "$PW" -sigalg SHA256withRSA -digestalg SHA-256 \
  -signedjar Bitik.aab build/unsigned.aab "$ALIAS" 2>&1 | grep -v "^Picked up" | grep -iv "warning\|timestamp\|POSIX\|signer\|jar signed\|^$\|-tsa\|No -tsa" || true
$BUNDLETOOL validate --bundle=Bitik.aab > build/validate.txt 2>&1 || { cat build/validate.txt; exit 1; }
echo "bundle valid: $(grep -c 'Feature modules' build/validate.txt) module(s) listed"

# 7. test APK built from the bundle exactly as Play would (universal)
$BUNDLETOOL build-apks --bundle=Bitik.aab --output=build/universal.apks --mode=universal --overwrite \
  --ks="$KS" --ks-pass="file:$PW" --ks-key-alias="$ALIAS" --key-pass="file:$PW" --aapt2="$BT/aapt2" 2>&1 | grep -v "^Picked up" || true
(cd build && unzip -q -o universal.apks universal.apk && mv universal.apk ../Bitik-sinov.apk)
ls -la Bitik.aab Bitik-sinov.apk
