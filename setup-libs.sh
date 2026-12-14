#!/usr/bin/env bash
# Downloads the viewer libraries that build.sh copies into assets/ (needs npm).
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p libs && cd libs
get(){ local spec=$1 dir=$2; [ -d "$dir/package" ] && return; local f; f=$(npm pack "$spec" --silent | tail -1); mkdir -p "$dir"; tar xzf "$f" -C "$dir"; rm "$f"; echo "ok: $spec"; }
get jszip@3.10.1          jszip-3.10.1
get mammoth@1.6.0         mammoth-1.6.0
# SheetJS is no longer published to npm; 0.20.3 fixes CVE-2023-30533 and CVE-2024-22363
if [ ! -d xlsx-0.20.3/package ]; then
  curl -sSfL -o xlsx-0.20.3.tgz https://cdn.sheetjs.com/xlsx-0.20.3/xlsx-0.20.3.tgz
  echo "8dc73fc3b00203e72d176e85b50938627c7b086e607c682e8d3c22c02bb99fe8  xlsx-0.20.3.tgz" | sha256sum -c - >/dev/null
  mkdir -p xlsx-0.20.3 && tar xzf xlsx-0.20.3.tgz -C xlsx-0.20.3 && rm xlsx-0.20.3.tgz && echo "ok: xlsx@0.20.3"
fi
get docx-preview@0.4.1    docx-preview-0.4.1
get pptx-preview@1.0.7    pptx-preview-1.0.7
get pdfjs-dist@3.11.174   pdfjs-dist-3.11.174
get libarchive.js@2.0.2   libarchive
