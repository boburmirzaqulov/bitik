#!/usr/bin/env bash
# Builds Bitik.
#   ./build.sh --assets  prepares only assets/ (the web app + its CSP): enough for the browser tests in tests/,
#                        needs no Android SDK and no signing key. Gradle calls it too (task :app:webAssets...).
#   ./build.sh           the release: Gradle compiles (Java + Kotlin), shrinks with R8, bundles and signs
#                        => Bitik.aab; bundletool then makes the APK exactly as Play would => Bitik-sinov.apk
set -euo pipefail
cd "$(dirname "$0")"
. ./version.properties   # VERSION_CODE, VERSION_NAME: the one place the version is written
LIBS=${LIBS:-$PWD/libs}   # filled by ./setup-libs.sh

if [ "${1:-}" = "--assets" ]; then

# 1. web app into assets (offline: local libraries and fonts)
# all of it is made anew, so nothing left over from an earlier build (or dropped here by hand) ships
mkdir -p assets
find assets -mindepth 1 -maxdepth 1 -exec rm -rf {} +
mkdir -p assets/pdfjs assets/libarchive
cp "$LIBS/jszip-3.10.1/package/dist/jszip.min.js" assets/
cp "$LIBS/mammoth-1.6.0/package/mammoth.browser.min.js" assets/
cp "$LIBS/xlsx-0.20.3/package/dist/xlsx.full.min.js" assets/
cp "$LIBS/docx-preview-0.4.1/package/dist/docx-preview.min.js" assets/
cp "$LIBS/pptx-preview-1.0.7/package/dist/pptx-preview.umd.js" assets/
cp "$LIBS/pdfjs-dist-3.11.174/package/legacy/build/pdf.min.js" "$LIBS/pdfjs-dist-3.11.174/package/legacy/build/pdf.worker.min.js" assets/pdfjs/
cp -r "$LIBS/pdfjs-dist-3.11.174/package/cmaps" "$LIBS/pdfjs-dist-3.11.174/package/standard_fonts" assets/pdfjs/
cp "$LIBS/libarchive/package/dist/libarchive.js" "$LIBS/libarchive/package/dist/worker-bundle.js" "$LIBS/libarchive/package/dist/libarchive.wasm" assets/libarchive/
cp -r web/fonts assets/fonts
cp web/index.html assets/index.html
[ -f web/licenses.html ] && cp web/licenses.html assets/licenses.html
cat web/i18n-dict.js web/i18n-core.js > assets/i18n.js
cp web/safe.js assets/safe.js
cp web/store.js assets/store.js
cp web/imgworker.js assets/imgworker.js
cp web/rarworker.js assets/rarworker.js
cp web/rarunpack.js assets/rarunpack.js
cp web/zipworker.js assets/zipworker.js
cp web/errlog.js assets/errlog.js
cp web/theme.js assets/theme.js
cp web/textsize.js assets/textsize.js
cp web/thumbs.js assets/thumbs.js
cp web/viewerbars.js assets/viewerbars.js
# -i.bak: the one spelling that both GNU and BSD (macOS) sed accept
sed -i.bak "s/__VERSION__/$VERSION_NAME/g" assets/index.html assets/errlog.js
rm -f assets/index.html.bak assets/errlog.js.bak
python3 - <<'PY'
import re
s = open('web/editor-src.html', encoding='utf-8').read()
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
        '<script src="safe.js"></script><script src="store.js"></script><script src="errlog.js"></script><script src="theme.js"></script><script src="textsize.js"></script>'
        '</head><body>\n' + s + '\n</body></html>\n')
open('assets/editor.html', 'w', encoding='utf-8').write(page)
PY

# The comments of our own files are for whoever reads web/: in the package they become blanks (every line and column stays). Before the policy is made, as it
# holds the hashes of the inline scripts; never the libraries, whose headers have to stay.
python3 tools/blank_comments.py assets/index.html assets/editor.html assets/licenses.html assets/i18n.js assets/safe.js assets/store.js assets/imgworker.js \
  assets/rarworker.js assets/rarunpack.js assets/zipworker.js assets/errlog.js assets/theme.js assets/textsize.js assets/thumbs.js assets/viewerbars.js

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

echo "assets ready"
exit 0
fi

SDK=${ANDROID_HOME:-/opt/android}; export ANDROID_HOME=$SDK
BT=$SDK/build-tools/36.0.0
BUNDLETOOL="java -jar ${BUNDLETOOL_JAR:-$SDK/bundletool/bundletool-all.jar}"
KEYS=keys; KS=$KEYS/bitik-upload.jks; ALIAS=upload; PW=$KEYS/parol.txt
OUT=app/build/bitik
rm -rf "$OUT" Bitik.aab Bitik-sinov.apk && mkdir -p "$OUT"

# 1. upload key (created once; keep keys/ safe — every future update must be signed with it).
#    Where there is none (CI, a fresh clone) a throwaway key is made, and the result is not a release.
have_ks=0; have_pw=0
if [ -f "$KS" ]; then have_ks=1; fi
if [ -f "$PW" ]; then have_pw=1; fi
if [ "$have_ks" != "$have_pw" ]; then
  echo "keys/: the key ($KS) and its password file ($PW) must both be there, or neither" >&2; exit 1
fi
if [ ! -f "$KS" ]; then
  # made next to keys/ and moved in only when complete: a failure must not leave half a pair behind.
  # What a killed run left is removed first: this block runs only while there is no key, so it was never used.
  rm -rf "$PWD"/.keys-new.*
  NEW=$(mktemp -d "$PWD/.keys-new.XXXXXX")
  trap 'rm -rf "$NEW"' EXIT
  python3 -c "import secrets,string; a=string.ascii_letters+string.digits; print(''.join(secrets.choice(a) for _ in range(32)))" > "$NEW/${PW##*/}" \
    || { echo "the password for a new upload key could not be made; nothing was written to $KEYS/" >&2; exit 1; }
  keytool -genkeypair -keystore "$NEW/${KS##*/}" -storetype PKCS12 -alias "$ALIAS" -keyalg RSA -keysize 4096 -validity 12000 \
    -storepass:file "$NEW/${PW##*/}" -dname "CN=Bitik, O=Bitik, L=Tashkent, C=UZ" > "$NEW/keytool.txt" 2>&1 \
    || { cat "$NEW/keytool.txt" >&2; echo "keytool could not create the upload key; nothing was written to $KEYS/" >&2; exit 1; }
  chmod 600 "$NEW/${KS##*/}" "$NEW/${PW##*/}"
  made_keys=0
  if [ ! -d "$KEYS" ]; then mkdir -m 700 "$KEYS"; made_keys=1; fi   # the modes of an existing keys/ are its owner's choice
  mv "$NEW/${KS##*/}" "$NEW/${PW##*/}" "$KEYS/" \
    || { rm -f "$KS" "$PW"; if [ "$made_keys" = 1 ]; then rmdir "$KEYS" || true; fi
         echo "the new upload key could not be moved into $KEYS/; nothing was left there" >&2; exit 1; }
  rm -rf "$NEW"; trap - EXIT
fi

# 2. the app bundle: web assets (this script again, with --assets), Java + Kotlin, R8, signed with keys/
# no configuration cache for the build that signs: what Gradle keeps of a configuration must not include the key's password
./gradlew --console=plain --no-configuration-cache ${GRADLE_ARGS:-} :app:bundleRelease
cp app/build/outputs/bundle/release/app-release.aab Bitik.aab
# not "unzip | grep -q": grep stops at the first match, unzip dies of SIGPIPE and pipefail calls a signed bundle unsigned
ENTRIES=$(unzip -Z1 Bitik.aab) || { echo "Bitik.aab cannot be read" >&2; exit 1; }
grep -Eq '^META-INF/.*\.(RSA|EC|DSA)$' <<< "$ENTRIES" || { echo "Bitik.aab is not signed" >&2; exit 1; }
$BUNDLETOOL validate --bundle=Bitik.aab > "$OUT/validate.txt" 2>&1 || { cat "$OUT/validate.txt" >&2; exit 1; }
echo "bundle valid: $(grep -c 'Feature modules' "$OUT/validate.txt") module(s) listed"

# 3. test APK built from the bundle exactly as Play would (universal)
$BUNDLETOOL build-apks --bundle=Bitik.aab --output="$OUT/universal.apks" --mode=universal --overwrite \
  --ks="$KS" --ks-pass="file:$PW" --ks-key-alias="$ALIAS" --key-pass="file:$PW" --aapt2="$BT/aapt2" > "$OUT/build-apks.txt" 2>&1 \
  || { cat "$OUT/build-apks.txt" >&2; exit 1; }
(cd "$OUT" && unzip -q -o universal.apks universal.apk && mv universal.apk "$OLDPWD/Bitik-sinov.apk")
ls -la Bitik.aab Bitik-sinov.apk
