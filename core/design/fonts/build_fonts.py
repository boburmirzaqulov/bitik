#!/usr/bin/env python3
"""Builds and verifies the TrueType files of :core:design (src/main/res/font) from the web side's own woff2 files.

Android's font resources cannot be woff2, and the web side ships every weight as four files (Latin, Latin ext, Cyrillic,
Cyrillic ext) that the browser puts together by the unicode-range of each @font-face in assets/fonts/fonts.css. This
script does the same once: every character is taken from the file the browser would take it from, with its kerning and
features, and the four parts become one static file per weight (Android 7 cannot use variable fonts).

  build_fonts.py            build, then verify
  build_fonts.py --check    only verify the committed files (writes nothing)

Needs: pip install --break-system-packages fonttools brotli uharfbuzz ; node (to read the dictionary through the web's own code). See README.md.
"""
import argparse, io, json, re, subprocess, sys
from pathlib import Path

import uharfbuzz as hb
from fontTools import subset
from fontTools.merge import Merger
from fontTools.pens.recordingPen import DecomposingRecordingPen
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parents[3]
WEB_FONTS = ROOT / 'assets' / 'fonts'
OUT = ROOT / 'core' / 'design' / 'src' / 'main' / 'res' / 'font'

# output file: (CSS family, weight, characters to keep or None for all).
# The UI asks for 400, 500, 600 and 700; there is no 700 file, and the browser then draws the 600 one (no fake bold:
# 600 is already bold for it). Compose matches fonts the same way, so three files are enough.
# The reading view's "Aa", "A−" and "A+" buttons are the only UI text in another font (Tinos Bold, the document font).
FONTS = {
    'golos_text_regular.ttf':  ('Golos Text', 400, None),
    'golos_text_medium.ttf':   ('Golos Text', 500, None),
    'golos_text_semibold.ttf': ('Golos Text', 600, None),
    'tinos_reader_bold.ttf':   ('Tinos', 700, 'Aa+\u2212'),
}

# Characters of the dictionary that the web fonts do not have: the browser draws them with the phone's own font, and so
# does Compose. Listed so that a new gap (or a closed one) is noticed instead of passing silently.
KNOWN_GAPS = {
    '\u01F5': 'ǵ (Karakalpak)', '\u02BB': 'ʻ (old Uzbek alphabet, in the help texts)', '\u2192': '→', '\u2248': '≈',
}


def faces(family, weight):
    """The upright @font-face rules of one weight, in the order of the stylesheet: [(file, set of code points)]."""
    css = re.sub(r'/\*.*?\*/', '', (WEB_FONTS / 'fonts.css').read_text(), flags=re.S)
    found = []
    for body in re.findall(r'@font-face\s*\{(.*?)\}', css, re.S):
        d = {k.strip(): v.strip() for k, v in (x.split(':', 1) for x in body.split(';') if ':' in x)}
        if d['font-family'].strip('\'"') != family or d['font-weight'] != str(weight) or d['font-style'] != 'normal':
            continue
        chars = set()
        for part in d['unicode-range'].split(','):
            a, _, b = part.strip()[2:].partition('-')
            chars |= set(range(int(a, 16), int(b or a, 16) + 1))
        found.append((WEB_FONTS / re.search(r'url\(([^)]+)\)', d['src'])[1], chars))
    if not found:
        sys.exit(f'no @font-face for {family} {weight}')
    return found


def owners(family, weight, keep=None):
    """Code point -> the woff2 file it comes from: the LAST rule whose range has it (CSS), and for characters that are
    in a file but in no range (the web never uses those) the last file that has them."""
    fs = [(f, r, set(TTFont(f).getBestCmap())) for f, r in faces(family, weight)]
    own = {}
    for f, _, cmap in fs:
        for c in cmap:
            own[c] = f
    for f, rng, cmap in fs:
        for c in cmap & rng:
            own[c] = f
    if keep is not None:
        own = {c: own[c] for c in map(ord, keep)}
    return own


def part(path, chars):
    """One woff2 file reduced to the characters it is used for, as an uncompressed font."""
    o = subset.Options()
    o.layout_features = ['*']; o.name_IDs = ['*']; o.name_languages = ['*']; o.notdef_outline = True
    o.glyph_names = True; o.hinting = True; o.legacy_kern = True; o.recalc_timestamp = False
    o.drop_tables += ['vhea', 'vmtx', 'STAT']      # vertical writing and variable-font data: Android does not read them here
    f = TTFont(path, recalcTimestamp=False)
    s = subset.Subsetter(o); s.populate(unicodes=chars); s.subset(f)
    f.flavor = None
    b = io.BytesIO(); f.save(b); b.seek(0)
    return b


def same_features_in_every_language(font):
    """Language systems (Turkish, Kazakh ...) exist only in the Latin files. After the merge they would hide the Cyrillic
    and Latin ext kerning from phones set to those languages: give them the default's features, keeping their own 'locl'."""
    for tag in ('GSUB', 'GPOS'):
        if tag not in font:
            continue
        t = font[tag].table
        tag_of = lambda i: t.FeatureList.FeatureRecord[i].FeatureTag
        for sr in t.ScriptList.ScriptRecord:
            base = [i for i in sr.Script.DefaultLangSys.FeatureIndex if tag_of(i) != 'locl']
            for lr in sr.Script.LangSysRecord:
                own = [i for i in lr.LangSys.FeatureIndex if tag_of(i) == 'locl']
                lr.LangSys.FeatureIndex = sorted(base + own)
                lr.LangSys.FeatureCount = len(lr.LangSys.FeatureIndex)


def build(name):
    family, weight, keep = FONTS[name]
    own = owners(family, weight, keep)
    files = [f for f, _ in faces(family, weight)][::-1]            # Latin first: names and metrics come from it
    parts = [part(f, {c for c, o in own.items() if o == f}) for f in files if f in own.values()]
    if len(parts) == 1:
        font = TTFont(parts[0], recalcTimestamp=False)
    else:
        font = Merger().merge(parts)
        same_features_in_every_language(font)
    font.recalcTimestamp = False
    # the merger stamps the current time: with the source's own date the same input gives the same bytes
    font['head'].created = font['head'].modified = TTFont(files[0], recalcTimestamp=False)['head'].modified
    font['post'].formatType = 3.0                                  # glyph names: only for font editors
    OUT.mkdir(parents=True, exist_ok=True)
    font.save(OUT / name)


# ---------- verification: reads the written files again, knows nothing about how they were made ----------

def shape(path_or_bytes, text, features):
    data = path_or_bytes if isinstance(path_or_bytes, bytes) else Path(path_or_bytes).read_bytes()
    font = hb.Font(hb.Face(data))
    buf = hb.Buffer(); buf.add_str(text); buf.guess_segment_properties(); buf.language = 'uz'
    hb.shape(font, buf, features)
    return [(p.x_advance, p.x_offset, p.y_offset) for p in buf.glyph_positions]


def sfnt(path, cache={}):
    if path not in cache:
        f = TTFont(path); f.flavor = None; b = io.BytesIO(); f.save(b); cache[path] = b.getvalue()
    return cache[path]


def browser_positions(own, text, features):
    """The text as the browser sets it: cut into runs by the file each character comes from, every run shaped alone."""
    out, i = [], 0
    while i < len(text):
        j = i
        while j < len(text) and own[ord(text[j])] == own[ord(text[i])]:
            j += 1
        out += shape(sfnt(own[ord(text[i])]), text[i:j], features)
        i = j
    return out


def dictionary():
    """Every string of the UI in every language, through the web's own dictionary and transliteration."""
    js = r'''
    const fs = require('fs'), vm = require('vm');
    const el = () => new Proxy(function(){}, { get: (t, k) => k === Symbol.toPrimitive ? () => '' : el(), set: () => true, apply: () => el() });
    const w = { document: el(), navigator: { language: 'uz' }, localStorage: { getItem: () => null, setItem(){} }, addEventListener(){}, console, setTimeout(){}, MutationObserver: function(){ return el(); }, NodeFilter: {} };
    w.window = w; vm.createContext(w);
    for (const f of ['i18n-dict.js', 'i18n-core.js']) vm.runInContext(fs.readFileSync(process.argv[1] + '/web/' + f, 'utf8'), w);
    const D = w.BITIK_DICT, keys = Object.keys(D.en), out = { uz: keys, uzc: keys.map(k => (D.uzc && D.uzc[k]) || w.I18N.cyrUI(k)) };
    for (const l of ['en', 'ru', 'kaa']) out[l] = Object.values(D[l]);
    out.names = w.I18N.langs.flatMap(l => [l.name, l.short]);
    process.stdout.write(JSON.stringify(out));'''
    r = subprocess.run(['node', '-e', js, str(ROOT)], capture_output=True, text=True)
    if r.returncode:
        sys.exit('cannot read the dictionary with node:\n' + r.stderr)
    d = json.loads(r.stdout)
    assert len(d['uz']) > 300 and len(d['uzc']) == len(d['uz']) and any('ў' in s for s in d['uzc']), 'the dictionary was not read'
    return d


def outline(font, glyphs, name):
    pen = DecomposingRecordingPen(glyphs); glyphs[name].draw(pen)
    return pen.value


def verify(name, words):
    family, weight, keep = FONTS[name]
    own = owners(family, weight, keep)
    ttf = TTFont(OUT / name); cmap = ttf.getBestCmap(); gs = ttf.getGlyphSet()
    problems = []
    if 'fvar' in ttf or ttf.flavor:
        problems.append('must be a static, uncompressed TrueType font')
    if set(cmap) != set(own):
        problems.append(f'characters differ: missing {sorted(map(hex, set(own) - set(cmap)))}, extra {sorted(map(hex, set(cmap) - set(own)))}')
    web = {}
    for c, f in own.items():
        if f not in web:
            w = TTFont(f); web[f] = (w, w.getBestCmap(), w.getGlyphSet())
        w, wc, wg = web[f]
        if c not in cmap:
            continue
        if ttf['hmtx'][cmap[c]][0] != w['hmtx'][wc[c]][0]:
            problems.append(f'U+{c:04X}: advance width differs')
        if outline(ttf, gs, cmap[c]) != outline(w, wg, wc[c]):
            problems.append(f'U+{c:04X}: outline differs')
    metric = lambda f: (f['head'].unitsPerEm, f['hhea'].ascent, f['hhea'].descent, f['hhea'].lineGap, f['OS/2'].sTypoAscender,
                        f['OS/2'].sTypoDescender, f['OS/2'].sTypoLineGap, f['OS/2'].usWinAscent, f['OS/2'].usWinDescent,
                        f['OS/2'].usWeightClass, f['post'].underlinePosition, f['post'].underlineThickness)
    for f, (w, _, _) in web.items():
        if metric(w) != metric(ttf):
            problems.append(f'vertical metrics or weight differ from {f.name}: {metric(ttf)} / {metric(w)}')
    shaped = 0
    if keep is None:
        gaps = {ch for s in words for ch in s if ord(ch) not in own and ch != '\n'}
        if gaps != set(KNOWN_GAPS):
            problems.append(f'letters of the dictionary that the font lacks: {sorted(gaps)}, expected exactly {sorted(KNOWN_GAPS)}')
        for s in words:                                            # kerning and tabular digits, not only single letters
            s = ''.join(ch for ch in s if ord(ch) in own)
            for features in ({}, {'tnum': True}):
                shaped += 1
                if shape(OUT / name, s, features) != browser_positions(own, s, features):
                    problems.append(f'set differently than on the web ({features}): {s!r}')
    print(f'{name}: {(OUT / name).stat().st_size} bytes, {len(own)} characters from {len(web)} woff2 files compared '
          f'(advance, outline), metrics {metric(ttf)[1:3]}/{metric(ttf)[0]}, {shaped} dictionary lines set as on the web: '
          + ('OK' if not problems else f'{len(problems)} PROBLEMS'))
    for p in problems[:20]:
        print('  -', p)
    return not problems


def main():
    a = argparse.ArgumentParser(); a.add_argument('--check', action='store_true')
    if not a.parse_args().check:
        for n in FONTS:
            build(n)
    words = sorted({s for col in dictionary().values() for s in col})
    ok = [verify(n, words) for n in FONTS]
    extra = {p.name for p in OUT.iterdir()} - set(FONTS)
    if extra:
        print('files nobody builds:', sorted(extra)); ok.append(False)
    print('characters the phone\'s own font draws, on the web and here:', ', '.join(KNOWN_GAPS.values()))
    sys.exit(0 if all(ok) else 1)


if __name__ == '__main__':
    main()
