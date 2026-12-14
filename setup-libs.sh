#!/usr/bin/env bash
# Downloads the viewer libraries that build.sh copies into assets/ (needs npm).
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p libs && cd libs
get(){ local spec=$1 dir=$2; [ -d "$dir/package" ] && return; local f; f=$(npm pack "$spec" --silent | tail -1); mkdir -p "$dir"; tar xzf "$f" -C "$dir"; rm "$f"; echo "ok: $spec"; }
get jszip@3.10.1          jszip-3.10.1
get mammoth@1.6.0         mammoth-1.6.0
get xlsx@0.18.5           xlsx-0.18.5
get docx-preview@0.4.1    docx-preview-0.4.1
get pptx-preview@1.0.7    pptx-preview-1.0.7
get pdfjs-dist@3.11.174   pdfjs-dist-3.11.174
get libarchive.js@2.0.2   libarchive
