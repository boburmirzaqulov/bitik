#!/usr/bin/env bash
# Downloads the viewer libraries that build.sh copies into assets/ (needs npm).
# Each one is pinned by the sha256 of its published tarball: this code runs on the user's phone.
# The pin is written into the unpacked directory (.sha256) and a library is skipped only while the two agree, so a
# changed pin replaces it. This does not notice files edited inside libs/ later: tests/check_package.py does, it
# compares every third-party file in the built package with tests/assets.sha256.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p libs && cd libs
# everything is downloaded, checked and unpacked in here; only a complete library is moved into libs/
rm -rf .new.*   # left by a run that was killed
NEW=$(mktemp -d "$PWD/.new.XXXXXX")
trap 'rm -rf "$NEW"' EXIT
sha256(){ # file; read from stdin, so its path is not in the output
  if command -v sha256sum >/dev/null; then sha256sum < "$1"
  elif command -v shasum >/dev/null; then shasum -a 256 < "$1"
  else echo "neither sha256sum nor shasum was found: the downloads cannot be checked" >&2; return 1; fi
}
have(){ # directory, sha256
  [ -d "$1/package" ] && [ -f "$1/.sha256" ] && [ "$(cat "$1/.sha256")" = "$2" ]
}
unpack(){ # tarball, name@version, directory, sha256
  local f=$1 spec=$2 dir=$3 want=$4 got
  got=$(sha256 "$f") || { echo "$spec: not checked, nothing was unpacked" >&2; exit 1; }
  got=${got%% *}
  if [ "$got" != "$want" ]; then
    printf '%s: the downloaded file is not the pinned one, nothing was unpacked\n  expected sha256 %s\n  got      sha256 %s\n' "$spec" "$want" "$got" >&2
    exit 1
  fi
  mkdir "$NEW/$dir"
  (cd "$NEW/$dir" && tar xzf -) < "$f" || { echo "$spec: cannot unpack the download" >&2; exit 1; }
  echo "$want" > "$NEW/$dir/.sha256"
  rm -rf "$dir"; mv "$NEW/$dir" "$dir"
  echo "ok: $spec"
}
get(){ # name@version, directory, sha256
  local spec=$1 dir=$2 want=$3 f
  if have "$dir" "$want"; then return; fi
  f=$(cd "$NEW" && npm pack "$spec" --ignore-scripts --loglevel=error --no-update-notifier | tail -1) || { echo "$spec: npm could not download it" >&2; exit 1; }
  if [ ! -f "$NEW/$f" ]; then echo "$spec: npm did not produce a tarball" >&2; exit 1; fi
  unpack "$NEW/$f" "$spec" "$dir" "$want"
}
get jszip@3.10.1          jszip-3.10.1          5117f4a2a645aeb307bf3b829c575ad58135cc97e75291e594532ab5b5b21b23
get mammoth@1.6.0         mammoth-1.6.0         2b5ec836989c3c8cfb3df047d305899dfd4c2d6669bc8bfdb2b1ba05d81155c9
# SheetJS is no longer published to npm; 0.20.3 fixes CVE-2023-30533 and CVE-2024-22363
XLSX=8dc73fc3b00203e72d176e85b50938627c7b086e607c682e8d3c22c02bb99fe8
if ! have xlsx-0.20.3 "$XLSX"; then
  curl -sSfL -o "$NEW/xlsx-0.20.3.tgz" https://cdn.sheetjs.com/xlsx-0.20.3/xlsx-0.20.3.tgz || { echo "xlsx@0.20.3: curl could not download it" >&2; exit 1; }
  unpack "$NEW/xlsx-0.20.3.tgz" xlsx@0.20.3 xlsx-0.20.3 "$XLSX"
fi
get docx-preview@0.4.1    docx-preview-0.4.1    b5c34d9fb04b3d70ba8cde8a71e2d361325993652ea917817654ed9431750432
get pptx-preview@1.0.7    pptx-preview-1.0.7    93e7e270f93305a5238894760862a0e4471529cea5ee1dec8991cfa415c3b1b0
get pdfjs-dist@3.11.174   pdfjs-dist-3.11.174   11402926f38e7d5c71e63f4c3fdcfcb9172afd5bd202900994cecfa8ee7a98c4
get libarchive.js@2.0.2   libarchive            bdcc65af6654b4adbb6cad203272d045d2e25a4cb4281be05b37cc877de92584
