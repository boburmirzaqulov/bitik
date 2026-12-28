'use strict';
/* The comparison's mathematics on drawn pictures: no browser, no Gradle, no captures needed. Every kind of mistake the
   tool promises to see is made here on purpose, next to the differences it promises to forgive. The limits themselves are
   set on real pairs (thresholds.js, run.js --demo); this file shows that each check runs, sees and forgives. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const os = require('os');
const path = require('path');
const zlib = require('zlib');
const png = require('./lib/png');
const { compare, pixelsOf } = require('./lib/measure');
const fresh = require('./lib/fresh');
const { entry: entryOf, pieceHash, pictureHash } = require('./lib/accept');
const { run, PACKAGE } = require('./compare');
const T = require('./targets');
const { ASSETS } = require('../lib/app');

const DPR = 2.625, BEHIND = [228, 232, 230], FILL = [15, 110, 122], INK = [255, 255, 255], LINE = [210, 217, 214], MUTED = [130, 180, 190];
const hex = c => png.hex(c), round = Math.round;
/* A picture of shapes laid over each other, each pixel sampled 4 × 4. A shape is a rounded box in dp: [x, y, w, h, radius, colour]. */
function paint(w, h, ground, shapes, { dx = 0, dy = 0 } = {}) {
  const img = { w, h, data: Buffer.alloc(w * h * 4, 255) }, S = 4, list = shapes.map(([x, y, bw, bh, r, c]) => ({ l: x * DPR + dx, t: y * DPR + dy, r: (x + bw) * DPR + dx, b: (y + bh) * DPR + dy, rad: Math.min(r, bw / 2, bh / 2) * DPR, c }));
  const hit = (q, x, y) => { if (x < q.l || x >= q.r || y < q.t || y >= q.b) return false; const cx = Math.max(q.l + q.rad - x, x - (q.r - q.rad), 0), cy = Math.max(q.t + q.rad - y, y - (q.b - q.rad), 0); return cx * cx + cy * cy <= q.rad * q.rad; };
  for (let py = 0; py < h; py++) for (let px = 0; px < w; px++) {
    const near = list.filter(q => px + 1 > q.l && px < q.r && py + 1 > q.t && py < q.b), s = [0, 0, 0];
    for (let j = 0; j < S; j++) for (let i = 0; i < S; i++) { const x = px + (i + .5) / S, y = py + (j + .5) / S; let c = typeof ground === 'function' ? ground(x, y) : ground; for (const q of near) if (hit(q, x, y)) c = typeof q.c === 'function' ? q.c(c) : q.c; for (let k = 0; k < 3; k++) s[k] += c[k]; }
    for (let k = 0; k < 3; k++) img.data[(py * w + px) * 4 + k] = round(s[k] / S / S);
  }
  return img;
}
/* Letters of 5 × 8 dp and strokes of 1.2 dp, about a 15 px font, from the top of the ascenders (y) */
const ring = (x, y, w, h, t, c, on) => [[x, y, w, h, 9, c], [x + t, y + t, w - 2 * t, h - 2 * t, 9, on]];
const LETTERS = {
  l: (x, y, c) => [[x + 1.8, y, 1.4, 8, 0, c]], ı: (x, y, c) => [[x + 1.8, y + 2.6, 1.4, 5.4, 0, c]], i: (x, y, c) => [[x + 1.8, y, 1.4, 1.4, 0, c], [x + 1.8, y + 2.6, 1.4, 5.4, 0, c]],
  o: (x, y, c, on) => ring(x, y + 2.6, 5, 5.4, 1.2, c, on), ö: (x, y, c, on) => [...ring(x, y + 2.6, 5, 5.4, 1.2, c, on), [x + .8, y, 1.2, 1.2, 0, c], [x + 3, y, 1.2, 1.2, 0, c]], ':': (x, y, c) => [[x + 1.8, y + 2.8, 1.4, 1.4, 0, c], [x + 1.8, y + 6.6, 1.4, 1.4, 0, c]],
  p: (x, y, c, on) => [...ring(x, y + 2.6, 5, 5.4, 1.2, c, on), [x, y + 2.6, 1.2, 7.8, 0, c]]
};
const write = (text, x, y, c, on, step = 6) => [...text].flatMap((ch, i) => ch === ' ' ? [] : LETTERS[ch](x + i * step, y, c, on));
const line = (text, x, y) => ({ text, visible: { x, y: y - 3, w: text.length * 6, h: 14 }, ink: { x, y, w: text.length * 6 - 1, h: /p/.test(text) ? 10.4 : 8 }, glyphs: [...text].map((ch, i) => [ch, x + i * 6, 6]) });
const plain = bleed => ({ perDp: DPR, bleedPx: { left: bleed, top: bleed, right: bleed, bottom: bleed } });

/* a button: rounded box, 2 px border, an icon (a ring with a handle) and a word */
const W = round(100 * DPR), H = round(53.4 * DPR), PX2 = 2 / DPR;
function button(o = {}) {
  const { w = 100, h = 53.4, r = 12, fill = FILL, ink = INK, behind = BEHIND, edge = LINE, px = PX2, word = 'löoi', at = 40, step = 6, icon = ink, size = 1, ix = 0, dy = 0, noIcon } = o;
  const I = (x, y, a, b, rad, c) => [23 + ix + (x - 8) * size, 26 + (y - 8) * size, a * size, b * size, rad * size, c];
  return paint(round(w * DPR), round(h * DPR), behind, [[0, 0, w, h, r, edge], [px, px, w - 2 * px, h - 2 * px, r - px, fill], ...(noIcon ? [] : [I(0, 0, 12, 12, 6, icon), I(2, 2, 8, 8, 4, fill), I(11, 11, 5, 2, 0, icon)]), ...write(word, at, 22 + dy, ink, fill, step)]);
}
const BUTTON = { picture: plain(0), origin: { x: 0, y: 0 }, behind: hex(BEHIND), spec: { el: 'button', box: { x: 0, y: 0, w: 100, h: 53.4 }, radius: 12, background: hex(FILL), border: { width: .76, color: hex(LINE) }, font: { color: hex(INK) }, text: [line('löoi', 40, 22)], children: [{ el: 'svg', svg: '<svg>', color: hex(INK), box: { x: 15, y: 18, w: 16, h: 16 } }] } };
const WEB = button(), judge = o => compare(WEB, button(o), BUTTON);
const find = (r, re) => { const c = r.checks.filter(c => re.test(c.name)); assert.ok(c.length, 'no such check: ' + re + ' in ' + r.checks.map(c => c.name)); return c; };
const verdict = (r, re) => find(r, re).map(c => c.verdict).reduce((a, b) => a === 'FAIL' || b === 'FAIL' ? 'FAIL' : a === 'REVIEW' || b === 'REVIEW' ? 'REVIEW' : 'PASS');
const say = r => JSON.stringify(r.checks.filter(c => c.verdict !== 'PASS').map(c => [c.name, c.verdict, c.delta]));

test('the same picture passes, and every kind of check has really run', () => {
  const r = judge();
  assert.equal(r.verdict, 'PASS', say(r)); assert.equal(r.score, 100);
  for (const re of [/^size/, /^fill/, /edges$/, /border left$/, /button fill$/, /radius$/, /^behind/, /^text .*colour$/, /^text .*position$/, /length$/, /weight$/, /letters$/, /^icon colour/, /^icon position/, /^icon size/, /^icon ink/, /^icon drawing/, /^structure/, /^largest lump/]) find(r, re);
  assert.equal(find(r, /letters$/)[0].glyphs.length, 4); assert.ok(find(r, /letters$/)[0].glyphs.every(g => g.ink > 10), 'every cell has ink in it');
  assert.ok(r.structure.busy > 500, 'the picture has edges to compare');
  for (const [web, native] of find(r, /radius$/)[0].radii) { assert.ok(Math.abs(web - 12) < 0.4, 'the radius is measured as ' + web); assert.equal(web, native); }
});

test('letters: every wrong, missing or altered one fails by its own check, however small', () => {
  for (const [word, what] of [['löol', 'i → l'], ['löoı', 'i without its dot'], ['looi', 'ö without its dots'], ['lööi', 'o with dots'], ['iöoi', 'l → i'], ['löo:', 'i → :'], ['löo ', 'missing']]) {
    const r = judge({ word }), c = find(r, /letters$/)[0];
    assert.equal(c.verdict, 'FAIL', what); assert.equal(c.glyphs.filter(g => g.rest > .3).length, 1, what + ': only this letter is named: ' + c.native);
  }
});

test('position: 1 px is forgiven and still reported; 1 dp is not; a line that is longer is not a line that moved', () => {
  for (const at of [40 + 1 / DPR, 40 - 1 / DPR]) { const r = judge({ at }); assert.equal(r.verdict, 'PASS', say(r)); assert.ok(Math.abs(find(r, /^text .*position$/)[0].worst - 1) < 0.15); }
  for (const o of [{ at: 41 }, { at: 39 }, { dy: 1 }]) { const r = judge(o); assert.equal(verdict(r, /^text .*position$/), 'FAIL'); assert.equal(verdict(r, /length$/), 'PASS', say(r)); assert.equal(verdict(r, /letters$/), 'PASS', 'the letters are right, only elsewhere'); }
  assert.equal(verdict(judge({ step: 6 + .4 / DPR }), /length$/), 'REVIEW', '0.4 px between the letters, 1.2 px in all');
  assert.equal(verdict(judge({ step: 6.3 }), /length$/), 'FAIL');
});

test('several lines: each is judged alone, also when all of them are 1 px lower and a tail of the line above comes near', () => {
  const words = ['poi', 'löp', 'oli'], page = (dy, w = words) => paint(120, 130, FILL, w.flatMap((t, i) => write(t, 6, 6 + i * 13, INK, FILL)), { dy });
  const sheet = { picture: plain(0), origin: { x: 0, y: 0 }, behind: hex(FILL), spec: { el: 'p', box: { x: 0, y: 0, w: 45, h: 49 }, font: { color: hex(INK) }, text: words.map((t, i) => line(t, 6, 6 + i * 13)) } };
  for (const dy of [0, 1, -1]) { const r = compare(page(0), page(dy), sheet); assert.equal(find(r, /position$/).length, 3); assert.equal(r.verdict, 'PASS', dy + ' ' + say(r)); }
  assert.equal(verdict(compare(page(0), page(3), sheet), /position$/), 'FAIL');
  const r = compare(page(0), page(1, ['poi', 'lop', 'oli']), sheet); assert.deepEqual(find(r, /letters$/).map(c => c.verdict), ['PASS', 'FAIL', 'PASS'], 'only the line with the mistake');
});

test('icons: colour, place, size, a mirrored and a missing one', () => {
  assert.equal(verdict(judge({ icon: [254, 255, 255] }), /^icon colour/), 'FAIL', 'one step');
  assert.equal(verdict(judge({ ix: 1 / DPR }), /^icon/), 'PASS'); assert.equal(verdict(judge({ ix: 2 / DPR }), /^icon position/), 'FAIL', '2 px');
  for (const size of [.9, 1.1]) { const r = judge({ size }); assert.equal(verdict(r, /^icon size/), 'FAIL'); assert.equal(verdict(r, /^icon ink/), 'FAIL'); }
  assert.equal(verdict(judge({ noIcon: true }), /^icon/), 'FAIL');
  const flip = button(); for (let y = 45; y < 92; y++) for (let x = 39; x < 60; x++) for (let k = 0; k < 4; k++) { const a = (y * W + x) * 4 + k, b = (y * W + 120 - x) * 4 + k, v = flip.data[a]; flip.data[a] = flip.data[b]; flip.data[b] = v; }
  assert.equal(verdict(compare(WEB, flip, BUTTON), /^icon drawing/), 'FAIL', 'mirrored');
});

test('a colour one step off fails in any channel; where something half transparent is mixed in, one step is rounding', () => {
  for (const [what, re] of [['behind', /^(fill|behind)/], ['fill', /button fill$/], ['ink', /^text .*colour$/], ['edge', /border/]]) for (let ch = 0; ch < 3; ch++) {
    const c = { behind: BEHIND, fill: FILL, ink: INK, edge: LINE }[what].slice(); c[ch] += c[ch] === 255 ? -1 : 1;
    assert.equal(verdict(judge({ [what]: c }), re), 'FAIL', `${what} channel ${ch}`);
  }
  const mixed = JSON.parse(JSON.stringify(BUTTON)); mixed.spec.opacity = .94; mixed.spec.background = '#000000';
  const off = n => compare(WEB, button({ fill: FILL.map(v => v + n) }), mixed); assert.equal(verdict(off(1), /fill$/), 'PASS'); assert.equal(verdict(off(2), /fill$/), 'FAIL');
});

test('a whole screen: the bands of a shadow may end elsewhere, a ground must be the very colour', () => {
  const SCRIM = [148, 151, 150], w = 400, h = 400, sheet = { picture: plain(0), origin: { x: 0, y: 0 }, behind: hex(SCRIM), leftToThePicture: [], spec: { el: 'div', box: { x: 0, y: 0, w: w / DPR, h: h / DPR } } };
  // two bands of a shadow over the dimmed page, each a step darker than the last, together `high` px high
  const page = (ends, { ground = SCRIM, step = 1, high = 7 } = {}) => paint(w, h, (x, y) => y > 100 && y < 100 + high ? ground.map(c => c - step - (y > ends ? step : 0)) : ground, []);
  const fills = (a, b, s = sheet) => compare(a, b, s).checks.filter(c => /^fill/.test(c.name)).map(c => c.verdict), fine = l => assert.ok(l.length && l.every(v => v === 'PASS'), l.join()), bad = l => assert.ok(l.includes('FAIL'), l.join());
  fine(fills(page(103), page(105))); fine(fills(page(200), page(105))); fine(fills(page(103), page(200)));          // a band is wider, or there is none at all in one of them
  bad(fills(page(103), page(105), { ...sheet, leftToThePicture: undefined }));          // a component is not judged so
  bad(fills(page(103), page(105, { step: 4 })));          // the pixels themselves differ by more than two shadows may
  bad(fills(page(103), page(103, { ground: SCRIM.map(c => c + 1) })));          // everything one step lighter: nobody's rounding
  bad(fills(page(300, { high: 150 }), page(110, { high: 150 })));          // too large for a band
  fine(fills(page(112, { high: 25 }), page(300, { high: 25 })));          // two shades of 3 % each, one step apart: the shadow of a dialog under its scrim
  bad(fills(page(112, { high: 25, step: 2 }), page(300, { high: 25, step: 2 })));          // two steps: a shade that is missing
});

test('a whole screen: a box that cannot be measured still has its colour, and what is a little off over an area is seen', () => {
  const G = [228, 232, 230], PAPER = [248, 249, 248], w = 400, h = 400, D = DPR;
  const page = ({ paper = PAPER, off = 0, tag = [38, 70, 140] } = {}) => paint(w, h, (x, y) => y > 300 ? G.map(c => c - Math.max(0, Math.round((340 - y) / 4) - off)) : G, [[20 / D, 20 / D, 60 / D, 60 / D, 0, paper], [100 / D, 20 / D, 12 / D, 8 / D, 0, tag]]);
  const sheet = { picture: plain(0), origin: { x: 0, y: 0 }, behind: hex(G), leftToThePicture: ['i', 'b'], coloursLeft: [hex(PAPER), hex([38, 70, 140])], spec: { el: 'div', box: { x: 0, y: 0, w: w / D, h: h / D } } };
  const bad = (o, s = sheet) => compare(page(), page(o), s).checks.filter(c => c.verdict !== 'PASS' && c.name !== 'spec sheet').map(c => c.name);          // (there is nothing else in this sheet)
  assert.deepEqual(bad({}), []);
  assert.ok(bad({ paper: PAPER.map(v => v - 5) }).includes('colour #F8F9F8'), 'askew paper, 5 steps darker');
  assert.ok(bad({ tag: [43, 75, 145] }).includes('colour #26468C'), 'a tag of 96 px, 5 steps lighter');
  assert.deepEqual(bad({ tag: [43, 75, 145] }, { ...sheet, coloursLeft: [] }), [], 'without its colour in the sheet nobody would know');
  const { leftToThePicture, ...piece } = sheet, cut = { ...piece, cutOff: leftToThePicture };          // a piece with things that are cut off: the same
  assert.ok(bad({ tag: [43, 75, 145] }, cut).includes('colour #26468C')); assert.ok(bad({ off: 4 }, cut).includes('calm areas'));
  assert.ok(bad({ off: 4 }).includes('calm areas'), 'four steps of a shadow gone'); assert.deepEqual(bad({ off: 1 }), []);
});

test('what lies over a page may have its corners a little off, not its place', () => {
  const page = JSON.parse(JSON.stringify(BUTTON)); page.leftToThePicture = []; page.spec.onThePage = true; (page.spec.children || []).forEach(c => { c.onThePage = true; });
  const v = (o, re) => verdict(compare(WEB, button(o), page), re);
  assert.equal(v({ r: 13 }, /radius$/), 'PASS'); assert.equal(v({ r: 15 }, /radius$/), 'FAIL');
});

test('the web pictures are taken only from assets/ that were built from the present web/', () => {
  const web = path.join(fresh.ROOT, 'web'), root = fs.mkdtempSync(path.join(os.tmpdir(), 'parity-web-')); fs.mkdirSync(path.join(root, 'web'));
  const files = fs.readdirSync(web).filter(f => /\.(js|html)$/.test(f)); for (const f of files) fs.copyFileSync(path.join(web, f), path.join(root, 'web', f));
  fs.copyFileSync(path.join(fresh.ROOT, 'version.properties'), path.join(root, 'version.properties'));
  const matches = () => fresh.assetsMatchWeb(ASSETS, root), after = (f, change) => { const p = path.join(root, 'web', f), was = fs.readFileSync(p, 'utf8'), now = change(was); assert.notEqual(now, was, f); fs.writeFileSync(p, now); const yes = matches(); fs.writeFileSync(p, was); return yes; };
  try {
    assert.ok(matches(), 'after "bash build.sh --assets" they match: if they do not, run it');
    for (const f of ['theme.js', 'textsize.js', 'thumbs.js', 'viewerbars.js', 'safe.js', 'errlog.js', 'i18n-dict.js', 'i18n-core.js']) assert.ok(!after(f, s => s + '\nvoid 0;\n'), f);
    assert.ok(!after('index.html', s => s.replace('</style>', '.x { color: red; }\n</style>')), 'a style'); assert.ok(!after('index.html', s => s.replace("'use strict';", "'use strict'; void 0;")), 'a script');
    assert.ok(after('safe.js', s => s.replace(/\n$/, ' // a comment is in no asset\n')) && after('index.html', s => s.replace("'use strict';", "'use strict'; /* nor here */")), 'a comment');
  } finally { fs.rmSync(root, { recursive: true }); }
});

test('the native pictures are out of date when a screen, the design system or a preview has changed', () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'parity-sources-')), put = (f, text) => { fs.mkdirSync(path.join(root, path.dirname(f)), { recursive: true }); fs.writeFileSync(path.join(root, f), text); };
  for (const f of ['feature/home/src/main/kotlin/HomeScreen.kt', 'core/design/src/main/kotlin/Buttons.kt', 'gallery/src/screenshotTest/kotlin/Screens.kt', 'feature/home/src/test/kotlin/HomeTest.kt']) put(f, 'a');
  const was = fresh.nativeHash(root), after = f => { put(f, 'b'); const now = fresh.nativeHash(root); put(f, 'a'); return now !== was; };
  assert.ok(after('feature/home/src/main/kotlin/HomeScreen.kt'), 'a screen'); assert.ok(after('core/design/src/main/kotlin/Buttons.kt')); assert.ok(after('gallery/src/screenshotTest/kotlin/Screens.kt'));
  assert.ok(!after('feature/home/src/test/kotlin/HomeTest.kt'), 'its tests draw nothing');
  fs.rmSync(root, { recursive: true });
});

test('size: 1 px is rounding, more is a mistake and nothing else is judged then', () => {
  assert.equal(verdict(judge({ w: 100.4 }), /^size/), 'PASS');
  for (const o of [{ w: 101 }, { h: 54.4 }, { w: 99 }, { w: 40 }]) { const r = judge(o); assert.equal(r.verdict, 'FAIL'); assert.equal(r.score, 0); assert.deepEqual(r.checks.map(c => c.name), ['size']); }
});

test('radius and border thickness', () => {
  for (const r of [14, 10, 13, 11]) assert.equal(verdict(judge({ r }), /radius$/), 'FAIL', 'radius ' + r);
  assert.equal(verdict(judge({ px: 3 / DPR }), /border/), 'FAIL'); assert.equal(verdict(judge({ px: 1 / DPR }), /border/), 'FAIL');
  // a border of 9 steps on its ground is too faint for the area it leaves empty: its corners are laid over each other
  const FAINT = BEHIND.map(c => c - 9), sheet = JSON.parse(JSON.stringify(BUTTON)); sheet.spec.border.color = hex(FAINT);
  const r = o => compare(button({ edge: FAINT }), button({ edge: FAINT, ...o }), sheet);
  assert.ok(!r({}).checks.some(c => /radius$/.test(c.name))); assert.equal(verdict(r({}), / corner /), 'PASS'); assert.equal(verdict(r({ r: 18 }), / corner /), 'FAIL');
});

test('a drawing that looks the same wherever it is moved to, such as the stripes of a flag, has not moved when it is equal', () => {
  const flag = () => { const img = button(); for (let y = 30; y < 110; y++) for (let x = 20; x < 90; x++) for (let k = 0; k < 3; k++) img.data[(y * W + x) * 4 + k] = (y < 70 ? [0, 60, 200] : [250, 250, 250])[k]; return img; };
  const sheet = JSON.parse(JSON.stringify(BUTTON)); sheet.spec.children[0].manyColours = true; const r = compare(flag(), flag(), sheet); for (const c of find(r, /^icon (position|drawing)/)) assert.equal(c.verdict, 'PASS', c.name + ' ' + c.delta);
});

test('a hairline on the very edge of the picture: its presence, colour and thickness', () => {
  const row = (px, c) => paint(200, 60, [248, 249, 248], [[0, 0, 77, px / DPR, 0, c], ...write('loi', 8, 9, FILL, [248, 249, 248])]);
  const sheet = { picture: plain(0), origin: { x: 0, y: 0 }, behind: '#F8F9F8', spec: { el: 'li', box: { x: 0, y: 0, w: 200 / DPR, h: 60 / DPR }, border: { width: { top: .76, right: 0, bottom: 0, left: 0 }, color: { top: '#E4E8E6', right: 'none', bottom: 'none', left: 'none' } }, font: { color: hex(FILL) }, text: [line('loi', 8, 9)] } };
  const web = row(2, BEHIND), v = o => verdict(compare(web, o, sheet), /border top$/);
  assert.equal(compare(web, web, sheet).verdict, 'PASS'); for (const o of [row(0, BEHIND), row(3, BEHIND), row(1, BEHIND), row(2, [228, 232, 231])]) assert.equal(v(o), 'FAIL');
});

test('shadows: around a piece, and under a knob inside it; a knob that moved on its switch', () => {
  const B = 60, w = 120 + 2 * B, h = 80 + 2 * B, box = { x: 0, y: 0, w: 120 / DPR, h: 80 / DPR };
  const card = (dark, y = 0) => paint(w, h, (x, Y) => { const d = Math.hypot(Math.max(0, B - x, x - B - 120), Math.max(0, B + y - Y, Y - y - B - 80)); return BEHIND.map(v => v - dark * Math.exp(-d * d / 500)); }, [[B / DPR, B / DPR, box.w, box.h, 8, FILL], ...write('loi', B / DPR + 9, B / DPR + 9, INK, FILL)]);
  const sheet = { picture: plain(B), origin: { x: B, y: B }, behind: hex(BEHIND), spec: { el: 'div', box, radius: 8, background: hex(FILL), shadow: [{ x: 0, y: 0, blur: 14, spread: 0, color: '#000000 @0.2' }], font: { color: hex(INK) }, text: [line('loi', 9, 9)] } };
  const web = card(40), v = o => compare(web, o, sheet); assert.equal(v(card(41)).verdict, 'PASS', say(v(card(41))));
  for (const o of [card(0), card(30), card(40, 6)]) { assert.equal(verdict(v(o), /shadow$/), 'FAIL'); assert.equal(verdict(v(o), /^surroundings/), 'FAIL'); }
  const sw = (dark, dx = 0) => paint(200, 110, [248, 249, 248], [[8, 5, 52, 32, 16, FILL], ...[2.4, 1.8, 1.2, .6].map(e => [10 + dx - e, 7 - e, 28 + 2 * e, 28 + 2 * e, 20, c => c.map(q => Math.max(0, q - dark))]), [10 + dx, 7, 28, 28, 14, INK]]);
  const knob = { picture: plain(0), origin: { x: 0, y: 0 }, behind: '#F8F9F8', spec: { el: 'span', box: { x: 0, y: 0, w: 200 / DPR, h: 110 / DPR }, children: [{ el: 'i', box: { x: 8, y: 5, w: 52, h: 32 }, radius: 16, background: hex(FILL), children: [{ el: '::after', box: { x: 10, y: 7, w: 28, h: 28 }, radius: 14, background: '#FFFFFF', shadow: [{ x: 0, y: 0, blur: 2, spread: 0, color: '#000000 @0.25' }] }] }] } };
  const k = o => compare(sw(5), o, knob); assert.equal(k(sw(5)).verdict, 'PASS', say(k(sw(5))));
  assert.equal(verdict(k(sw(0)), /::after shadow$/), 'FAIL'); assert.equal(verdict(k(sw(5, 1 / DPR)), /::after edges$/), 'REVIEW', '1 px'); assert.equal(verdict(k(sw(5, 1)), /::after edges$/), 'FAIL', '1 dp');
});

test('the edge of a switch right next to the soft shadow of its knob: found where it is, however the shadow falls', () => {
  // the dark switch at 412 dp: five pixels of track between the ground and the white knob, none of them like the next. The two
  // renderers differ by one step there; the edge is at the same place in both, and the knob is not it
  const DARK = [25, 33, 31], TRACK = [117, 130, 127], page = (strip, shift = 0) => {
    const img = paint(200, 110, DARK, [[8 + shift / DPR, 5, 52 - shift / DPR, 32, 16, TRACK], [10, 7, 28, 28, 14, INK]]);
    for (let y = 40; y < 70; y++) strip.slice(shift).forEach((v, i) => { for (let k = 0; k < 3; k++) img.data[(y * 200 + 21 + shift + i) * 4 + k] = v + [0, 12, 9][k]; }); return img; };
  const sheet = { picture: plain(0), origin: { x: 0, y: 0 }, behind: hex(DARK), spec: { el: 'span', box: { x: 0, y: 0, w: 200 / DPR, h: 110 / DPR }, children: [{ el: 'i', box: { x: 8, y: 5, w: 52, h: 32 }, radius: 16, background: hex(TRACK) }] } };
  const web = page([110, 115, 112, 109, 105]), edges = o => find(compare(web, o, sheet), /edges$/)[0];
  for (const strip of [[111, 115, 113, 110, 105], [110, 115, 113, 111, 107], [110, 113, 110, 107, 104]]) { const c = edges(page(strip)); assert.equal(c.verdict, 'PASS', c.native); assert.match(c.native, /^left -?0\.[01] /); }
  // and it is still an edge that can be in the wrong place
  const moved = edges(page([111, 115, 113, 110, 105], 2)); assert.equal(moved.verdict, 'FAIL'); assert.match(moved.native, /^left (1\.9|2\.[01]) /);
});

test('an edge at exactly half a pixel is looked for where the browser paints it', () => {
  // the switch of a settings row on a screen of 394 dp at 3.25: from 962.5 px, 169 px wide, painted from 963 to 1132
  const at = x => pixelsOf({ x, y: 15.5385, w: 52, h: 32 }, { x: 0, y: 0 }, 3.25);
  assert.deepEqual(at(296.1538), { x: 963, y: 51, w: 169, h: 104 }, 'four decimals of a dp, which come to 962.49985');
  assert.equal(at(296.14).x, 962, '962.455 is another place');
});

test('an outline: colour, thickness, place, corners and sharp edges, outside a box and inside a row', () => {
  const ACCENT = [15, 110, 122], P = v => v / DPR, B = 24, bw = 210, bh = 116, BOX = [180, 200, 190];
  // everything in whole pixels: a ring of `wide` px whose inner edge is `gap` px outside the box (negative: its outer edge is inside)
  const draw = (gap0, r, { wide = 5, gap = gap0, dx = 0, color = ACCENT, rr = r, none } = {}) => { const o = gap + wide, R = v => rr ? P(rr + v) : 0; return paint(bw + 2 * B, bh + 2 * B, BEHIND, [
    ...(none || gap0 < 0 ? [] : [[P(B - o + dx), P(B - o), P(bw + 2 * o), P(bh + 2 * o), R(o), color], [P(B - gap + dx), P(B - gap), P(bw + 2 * gap), P(bh + 2 * gap), R(gap), BEHIND]]), [P(B), P(B), P(bw), P(bh), P(r), BOX],
    ...(none || gap0 > 0 ? [] : [[P(B - o + dx), P(B - o), P(bw + 2 * o), P(bh + 2 * o), 0, color], [P(B - gap + dx), P(B - gap), P(bw + 2 * gap), P(bh + 2 * gap), 0, BOX]]), ...write('loi', P(B) + 14, P(B) + 14, INK, BOX)]); };
  for (const [gap, r, offset] of [[5, 32, 2], [-5, 0, -2]]) {
    const sheet = { picture: plain(B), origin: { x: B, y: B }, behind: hex(BEHIND), spec: { el: 'button', box: { x: 0, y: 0, w: P(bw), h: P(bh) }, radius: P(r), background: hex(BOX), outline: { width: 1.9, color: hex(ACCENT), offset }, font: { color: hex(INK) }, text: [line('loi', 14, 14)] } };
    if (!r) delete sheet.spec.radius;
    const web = draw(gap, r), v = o => compare(web, draw(gap, r, o), sheet), ok = v({});
    assert.equal(ok.verdict, 'PASS', say(ok)); assert.equal(find(ok, /^outline/).length, 5, 'colour, thickness, place, sharpness, corners'); assert.match(find(ok, /^outline.*thickness/)[0].web, /^5\.0 5\.0 5\.0 5\.0/);
    for (const wide of [4, 6]) assert.equal(verdict(v({ wide, gap: gap < 0 ? gap + 5 - wide : gap }), /^outline.*thickness/), 'FAIL', wide + ' px thick');
    for (const o of [{ gap: gap - 1 }, { dx: 1 }, ...(gap > 0 ? [{ gap: gap + 1 }] : [])]) { const c = v(o); assert.equal(verdict(c, /^outline.*place/), 'FAIL', '1 px off'); assert.equal(verdict(c, /^outline.*thickness/), 'PASS', 'moved, not thicker'); }
    for (const color of [[15, 110, 123], [82, 181, 190], INK, [26, 36, 34]]) assert.equal(verdict(v({ color }), /^outline/), 'FAIL', 'colour ' + color);
    for (const q of [.25, .5]) assert.equal(verdict(v({ gap: gap - q }), /^outline.*sharpness/), 'FAIL', `not on whole pixels, off by ${q}: blurred, though hardly moved`);
    assert.equal(verdict(v({ none: true }), /^outline/), 'FAIL', 'no ring'); if (r) assert.equal(verdict(v({ rr: 20 }), /^outline.*corners/), 'FAIL', 'other corners');
  }
});

test('an outline that a round card cuts off at its corners, and one that lies over a border: the same on both sides, or a FAIL', () => {
  const ACCENT = [15, 110, 122], P = v => v / DPR, bw = 460, bh = 140, BOX = [180, 200, 190], sharp = [[0, 0], [bw - 45, 0], [bw - 45, bh - 45], [0, bh - 45]];
  // a row that fills a card: its ring (5 px, just inside its edge) is cut by the card's corners of r px; under the ring a line of 2 px at the bottom
  const draw = ({ r = 42, corner = -1, off = 0, over = 0, half = false, none = false } = {}) => paint(bw, bh, BEHIND, [
    [0, 0, P(bw), P(bh), P(r), BOX], ...(none ? [[0, P(bh - 2), P(bw), P(2), 0, LINE]] : [[0, 0, P(bw), P(bh - off), P(r), ACCENT], [P(5), P(5), P(bw - 10), P(bh - 10 - off), P(Math.max(0, r - 5)), BOX],
      ...(corner < 0 ? [] : [[P(sharp[corner][0]), P(sharp[corner][1]), P(45), P(45), 0, ACCENT], [P(Math.max(5, sharp[corner][0] - 5)), P(Math.max(5, sharp[corner][1] - 5)), P(45), P(45), 0, BOX]])]),
    ...(over ? [[P(half ? bw / 2 : 50), P(bh - 2), P(half ? bw / 2 - 50 : bw - 100), P(over), 0, LINE]] : []), ...(off ? [[P(50), P(bh - off), P(bw - 100), P(off), 0, LINE]] : []), ...write('loi', 20, 20, INK, BOX)]);
  const sheet = { picture: plain(0), origin: { x: 0, y: 0 }, behind: hex(BEHIND), spec: { el: 'div', box: { x: 0, y: 0, w: P(bw), h: P(bh) }, children: [{ el: 'button', box: { x: 0, y: 0, w: P(bw), h: P(bh) }, border: { width: { top: 0, right: 0, bottom: .76, left: 0 }, color: { top: 'none', right: 'none', bottom: hex(LINE), left: 'none' } }, outline: { width: 1.9, color: hex(ACCENT), offset: -2 }, font: { color: hex(INK) }, text: [line('loi', 20, 20)] }] } };
  const web = draw(), v = o => compare(web, draw(o), sheet), ok = v({});
  assert.equal(ok.verdict, 'PASS', say(ok)); assert.match(find(ok, /^outline.*corners/)[0].web, /4 of 4 cut off/); assert.equal(find(ok, /border bottom/)[0].web, 'under the ring');
  for (const corner of [0, 1, 2, 3]) assert.equal(verdict(v({ corner }), /^outline.*corners/), 'FAIL', 'the native side draws corner ' + corner);
  const square = draw({ r: 0 }), back = compare(square, draw(), sheet); assert.equal(verdict(back, /^outline.*corners/), 'FAIL', 'only the web draws the corners');
  const one = compare(draw({ corner: 2 }), draw({ corner: 2 }), sheet); assert.equal(verdict(one, /^outline/), 'PASS', say(one)); assert.match(find(one, /^outline.*corners/)[0].web, /3 of 4/);
  assert.equal(verdict(compare(draw({ corner: 2 }), web, sheet), /^outline.*corners/), 'FAIL', 'the one corner that the web shows');
  // the line
  for (const over of [1, 2]) assert.equal(verdict(v({ over }), /border bottom/), 'FAIL', `the native line lies over the ring, ${over} px`);
  assert.equal(verdict(v({ over: 2, half: true }), /border bottom/), 'FAIL', 'over a part of it');
  assert.equal(verdict(v({ off: 2 }), /border bottom/), 'FAIL', 'the native ring ends above the line');
  assert.equal(verdict(compare(draw({ over: 2 }), web, sheet), /border bottom/), 'FAIL', 'only the web shows the line');
  assert.equal(verdict(v({ none: true }), /border bottom/), 'FAIL', 'a line and no ring'); assert.equal(verdict(v({ none: true }), /^outline/), 'FAIL');
});

test('a ringed row that is 137 px high on one side and 136 on the other: the line at its foot is no lump', () => {
  // 52 dp are 136.5 px. The ring lies 2 px inside the row's edge, so the last rows of pixels are ring, line, line
  const ACCENT = [15, 110, 122], P = v => v / DPR, bw = 400, BOX = [180, 200, 190], DARK = [70, 20, 20];
  const draw = (h, foot = 2) => paint(bw, h, BOX, [[P(2), P(2), P(bw - 4), P(h - 4), 0, ACCENT], [P(7), P(7), P(bw - 14), P(h - 14), 0, BOX], [0, P(h - foot), P(bw), P(foot), 0, DARK], ...write('loi', 20, 20, INK, BOX)]);
  const sheet = { picture: plain(0), origin: { x: 0, y: 0 }, behind: hex(BOX), spec: { el: 'button', box: { x: 0, y: 0, w: P(bw), h: P(137) }, outline: { width: 1.9, color: hex(ACCENT), offset: -3 }, font: { color: hex(INK) }, text: [line('loi', 20, 20)] } };
  const lump = (a, b) => verdict(compare(draw(...a), draw(...b), { ...sheet, spec: { ...sheet.spec, box: { ...sheet.spec.box, h: P(a[0]) } } }), /^(structure|largest lump)/);
  assert.equal(lump([137], [136]), 'PASS'); assert.equal(lump([136], [137]), 'PASS'); assert.equal(lump([137], [136, 0]), 'FAIL', 'no line'); assert.equal(lump([136], [137, 0]), 'FAIL', 'no line');
});

test('a ring belongs to the outline checks only: 1 px off fails there and nowhere else, and the shadow behind it is still judged', () => {
  const ACCENT = [15, 110, 122], P = v => v / DPR, bw = 210, bh = 116, BOX = [180, 200, 190], failed = r => r.checks.filter(c => c.verdict !== 'PASS' && c.name !== 'spec sheet').map(c => c.name);          // (there is nothing else in this sheet)
  for (const [B, dark, r] of [[13, 0, 32], [13, 0, 0], [60, 40, 32]]) {
    const draw = ({ gap = 5, wide = 5, dx = 0, dy = 0, shade = dark, spread = 500, tint = 0 } = {}) => { const o = gap + wide, soft = BEHIND.map(v => v - tint), at = (x, y) => { const d = Math.hypot(Math.max(0, B - x, x - B - bw), Math.max(0, B - y, y - B - bh)); return d > B - .9 && !shade ? BEHIND : soft.map(v => v - shade * Math.exp(-d * d / spread)); };
      const img = paint(bw + 2 * B, bh + 2 * B, at, [[P(B), P(B), P(bw), P(bh), P(r), BOX], ...write('loi', P(B) + 14, P(B) + 14, INK, BOX)]);
      // the ring lies on the shadow, which shows between it and the box
      const inRing = (x, y, e) => { const R = r ? r + e : 0, l = B - e + dx, t = B - e + dy, cx = Math.max(l + R - x, x - (l + bw + 2 * e - R), 0), cy = Math.max(t + R - y, y - (t + bh + 2 * e - R), 0); return x >= l && x < l + bw + 2 * e && y >= t && y < t + bh + 2 * e && cx * cx + cy * cy <= R * R; };
      for (let y = 0; y < img.h; y++) for (let x = 0; x < img.w; x++) { let n = 0; for (let j = 0; j < 4; j++) for (let i = 0; i < 4; i++) { const u = x + (i + .5) / 4, v = y + (j + .5) / 4; if (inRing(u, v, o) && !inRing(u, v, gap)) n++; } if (n) for (let c = 0; c < 3; c++) { const k = (y * img.w + x) * 4 + c; img.data[k] = round(img.data[k] + (ACCENT[c] - img.data[k]) * n / 16); } }
      return img; };
    const sheet = { picture: plain(B), origin: { x: B, y: B }, behind: hex(BEHIND), spec: { el: 'button', box: { x: 0, y: 0, w: P(bw), h: P(bh) }, radius: P(r), background: hex(BOX), outline: { width: 1.9, color: hex(ACCENT), offset: 2 }, ...(dark ? { shadow: [{ x: 0, y: 0, blur: 14, spread: 0, color: '#000000 @0.2' }] } : {}), font: { color: hex(INK) }, text: [line('loi', 14, 14)] } };
    if (!r) delete sheet.spec.radius;
    const web = draw(), v = o => compare(web, draw(o), sheet), ok = v({}); assert.equal(ok.verdict, 'PASS', say(ok)); assert.equal(find(ok, /^surroundings/).length, 1); if (dark) find(ok, /shadow$/);
    for (const o of [{ dx: 1 }, { dy: -1 }, { gap: 4 }, { gap: 6 }]) { const l = failed(v(o)); assert.ok(l.length && l.every(n => /^outline/.test(n)) && l.some(n => /place$/.test(n)), `${JSON.stringify([B, r, o])}: ${l}`); }
    // what is not the ring is still seen beside it
    assert.equal(verdict(v({ tint: 8, ...(dark ? {} : { shade: .01 }) }), /^surroundings/), 'FAIL', 'the ground round it darker');
    if (dark) for (const o of [{ shade: 28 }, { shade: 0 }, { spread: 900 }]) { assert.equal(verdict(v(o), /shadow$/), 'FAIL', JSON.stringify(o)); assert.equal(verdict(v(o), /^surroundings/), 'FAIL', JSON.stringify(o)); }
  }
});

test('what cannot be measured is never a PASS; nor is an empty picture, a missing background or an empty sheet', () => {
  const faint = JSON.parse(JSON.stringify(BUTTON)); faint.spec.children.push({ el: '::before', background: '#FFFFFF', size: { w: 4, h: 4 } });
  const r = compare(WEB, WEB, faint); assert.equal(r.verdict, 'REVIEW'); assert.ok(r.checks.some(c => c.blind && c.verdict === 'REVIEW'));
  const blank = button({ word: '    ' }); for (const [a, b] of [[WEB, blank], [blank, WEB], [blank, blank]]) assert.equal(compare(a, b, BUTTON).verdict, 'FAIL');
  const clear = button(); for (let i = 0; i < 40; i++) clear.data[i * 4 + 3] = 0; assert.equal(verdict(compare(WEB, clear, BUTTON), /^background/), 'FAIL');
  assert.equal(verdict(judge({ behind: [250, 250, 250] }), /^behind/), 'FAIL', 'what the render tool paints under a preview without a background');
  assert.equal(compare(WEB, WEB, { ...BUTTON, spec: { el: 'div', box: BUTTON.spec.box } }).verdict, 'FAIL');
  const old = JSON.parse(JSON.stringify(BUTTON)); delete old.spec.text[0].glyphs; assert.equal(verdict(compare(WEB, WEB, old), /letters$/), 'FAIL', 'a sheet without letters');
});

test('PNG: what is written is read back; every row filter; damaged files are refused', () => {
  assert.deepEqual(png.decode(png.encode(WEB)), WEB);
  // a picture whose five rows use the five filters, made by hand (RGB)
  const w = 7, h = 5, px = Buffer.from(Array.from({ length: w * h * 3 }, (_, i) => i * 37 % 256)), raw = [];
  for (let y = 0; y < h; y++) { raw.push(y); for (let i = 0; i < w * 3; i++) {
    const g = (r, c) => r < 0 || c < 0 ? 0 : px[r * w * 3 + c], a = g(y, i - 3), b = g(y - 1, i), c = i < 3 ? 0 : g(y - 1, i - 3), q = a + b - c, [da, db, dc] = [a, b, c].map(v => Math.abs(q - v));
    raw.push((px[y * w * 3 + i] - [0, a, b, (a + b) >> 1, da <= db && da <= dc ? a : db <= dc ? b : c][y]) & 255); } }
  const chunk = (k, b) => { const o = Buffer.alloc(12 + b.length); o.writeUInt32BE(b.length); o.write(k, 4, 'latin1'); b.copy(o, 8); return o; }, hd = Buffer.from([0, 0, 0, w, 0, 0, 0, h, 8, 2, 0, 0, 0]);
  const file = Buffer.concat([png.encode(WEB).subarray(0, 8), chunk('IHDR', hd), chunk('IDAT', zlib.deflateSync(Buffer.from(raw))), chunk('IEND', Buffer.alloc(0))]), img = png.decode(file);
  assert.deepEqual([...img.data].filter((_, i) => i % 4 < 3), [...px]);
  assert.throws(() => png.decode(Buffer.from('not a picture')), /not a PNG/);
  assert.throws(() => png.crop(WEB, 1, 0, WEB.w, 5), /outside the picture/);
});

test('the command: expected, missing, doubled, stale and forgotten pictures; accepted reviews', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'parity-')), at = (...p) => path.join(dir, ...p), put = (f, b) => { fs.mkdirSync(path.dirname(at(f)), { recursive: true }); fs.writeFileSync(at(f), b); };
  const id = 'section-title', V = 'w360-light-t100-uz', shot = (fn, v, more = '') => `native/${PACKAGE}/${more}ShotsKt/${fn}_${v}_0a1b2c3d_0.png`, all = T.variantsOf(T.TARGETS[id]).map(T.variantId), had = Object.entries(T.TARGETS).map(([k, t]) => [k, t.native]);
  put('gallery/src/main/a.txt', 'x'); put('gallery/src/screenshotTest/a.kt', 'fun a()'); put('accepted.json', '[]');
  const stamp = () => fresh.writeStamp(at('render.json'), at('native'), dir), said = [], log = console.log;
  const go = (...args) => { said.length = 0; console.log = s => said.push(String(s)); try { return run([...args, '--web', at('web'), '--native', at('native'), '--out', at('report.html'), '--accepted', at('accepted.json'), '--stamp', at('render.json')], { root: dir, webHash: () => 'now' }); } finally { console.log = log; } };
  // (the usual variants have 130 % among them: such a sheet says whose text sizes the page had)
  const web = (v, more = {}) => { put(`web/${id}/${v}.png`, png.encode(WEB)); put(`web/${id}/${v}.json`, JSON.stringify({ ...BUTTON, target: id, variant: { id: v }, made: 'now', browser: 'chromium 1.2', picture: { ...BUTTON.picture, px: [W, H] }, ...(T.isLargeText(v) ? { textSizes: { android: T.ANDROID, percent: 130, sp14: '18.8px' } } : {}), ...more })); };
  try {
    for (const t of Object.values(T.TARGETS)) delete t.native;
    for (const v of all) { web(v); put(shot('SectionTitle', v), png.encode(WEB)); }
    assert.throws(() => go(), /stale: nobody knows/, 'without the record of a render nothing is judged');
    stamp(); assert.equal(go(), 1); assert.match(said.join('\n'), /does not say native: true for section-title/, 'a preview nobody expects'); assert.match(said.join('\n'), /NOT COMPARED .*still web only: .*btn-primary/);
    T.TARGETS[id].native = true; assert.equal(go(), 0, said.join('\n')); assert.equal(said.filter(s => /^PASS/.test(s)).length, all.length); assert.match(said.join('\n'), /web pictures by chromium 1\.2$/m);
    const page = fs.readFileSync(at('report.html'), 'utf8'); assert.ok(!/<img/.test(page), 'clean pairs come without pictures'); assert.ok(!/(src|href)="(?!data:|#)/.test(page), 'the report loads nothing'); assert.equal((page.match(/href="#section-title\./g) || []).length, all.length);
    // the other way round
    T.TARGETS['btn-primary'].native = true; assert.equal(go(), 1, 'a target whose preview was deleted'); assert.match(said.join('\n'), /is there a fun BtnPrimary\(\)/); delete T.TARGETS['btn-primary'].native;
    put(shot('Mystery', V), png.encode(WEB)); stamp(); assert.equal(go(), 1); assert.match(said.join('\n'), /not named after any target/); fs.rmSync(at(shot('Mystery', V)));
    put(`native/${PACKAGE}/ShotsKt/0-uz_0a1b2c3d_0.png`, png.encode(WEB)); stamp(); assert.equal(go(), 1, 'a preview without a proper name'); fs.rmSync(at(`native/${PACKAGE}/ShotsKt/0-uz_0a1b2c3d_0.png`));
    fs.rmSync(at(shot('SectionTitle', all[1]))); stamp(); assert.equal(go(), 1, 'one variant missing'); assert.equal(go('--variant', V), 0); assert.match(said.join('\n'), new RegExp('NOT COMPARED .*' + all[1])); put(shot('SectionTitle', all[1]), png.encode(WEB));
    put(shot('SectionTitle', V).replace('ShotsKt', 'OtherKt'), png.encode(WEB)); stamp(); assert.equal(go(), 1, 'two functions of one name'); fs.rmSync(at(`native/${PACKAGE}/OtherKt`), { recursive: true });
    // stale: the picture, the sources, the capture
    stamp(); assert.equal(go(), 0); put(shot('SectionTitle', V), png.encode(button({ fill: [15, 110, 123] }))); assert.equal(go(), 1); assert.match(said.join('\n'), /did not come from the last run/); put(shot('SectionTitle', V), png.encode(WEB));
    put('gallery/src/screenshotTest/a.kt', 'fun b()'); assert.throws(() => go(), /stale: the previews or the design system have changed/); put('gallery/src/screenshotTest/a.kt', 'fun a()'); assert.equal(go(), 0);
    web(V, { made: 'before' }); assert.equal(go(), 1); assert.match(said.join('\n'), /stale: web\//); web(V, { target: 'toast' }); assert.equal(go(), 1, 'a sheet in the wrong place'); web(V);
    // drawn with a font of this machine: shown, never counted as right
    web(V, { notComparable: 'no such letters' }); assert.equal(go(), 0); assert.match(said.join('\n'), /NOT COMPARABLE .*\n.*no such letters/); assert.throws(() => go('--variant', V), /nothing was judged/); web(V);
    // REVIEW fails until somebody has accepted it: this native picture, this web piece, these checks up to these numbers
    const spaced = (px, more) => button({ step: 6 + px / DPR, ...more }), off = spaced(.3), put2 = img => { put(shot('SectionTitle', V), png.encode(img)); stamp(); }, accepted = (...l) => put('accepted.json', JSON.stringify(l)), all1 = () => said.join('\n');
    put2(off); assert.equal(go(), 1); assert.match(all1(), /REVIEW .*section-title/);
    const entry = { ...JSON.parse(/for accepted\.json: (\{.*\})$/m.exec(all1())[1]), reason: 'looked at it' }, L = 'text "löoi" length';
    assert.equal(entry.native, pictureHash(off)); assert.deepEqual(Object.keys(entry.checks), [L]); assert.ok(entry.checks[L] > 0.8 && entry.checks[L] < 1.2, 'some room, but not up to FAIL: ' + entry.checks[L]);
    accepted(entry); assert.equal(go(), 0, all1()); assert.match(all1(), /ACCEPTED .*looked at it/);
    // another browser build: other smoothing, places a hair elsewhere, the same piece
    const soft = { ...WEB, data: Buffer.from(WEB.data) }; let touched = 0; for (let y = 50; y < 90; y++) for (let x = 90; x < 230; x++) { const o = (y * W + x) * 4, near = (o1, k) => WEB.data[o1 + k]; if (Math.abs(near(o - 4, 0) - near(o + 4, 0)) > 60) for (let k = 0; k < 3; k++) { const v = Math.round(near(o, k) * .94 + (near(o - 4, k) + near(o + 4, k)) * .03); if (v !== near(o, k)) touched++; soft.data[o + k] = v; } }
    const other = JSON.parse(JSON.stringify(BUTTON)); other.origin.x = .03; other.spec.text[0].glyphs.forEach(g => { g[1] += .02; }); other.spec.text[0].ink.w += .03; other.spec.box.h += .01;
    const redraw = (img, sheet = BUTTON) => { web(V, { browser: 'chromium 0.9', origin: sheet.origin, spec: sheet.spec }); put(`web/${id}/${V}.png`, png.encode(img)); };
    assert.ok(touched > 200 && pictureHash(soft) !== pictureHash(WEB)); redraw(soft, other); assert.equal(go(), 0, all1()); assert.match(all1(), /ACCEPTED .*looked at it/);
    // the web piece really changed, though nothing that is measured did
    for (const f of [s => { s.padding = 3; }, s => { s.text[0].text = 'lóoi'; }, s => { s.children[0].svg = '<svg r="1">'; }, s => { s.font.weight = 500; }]) { const n = JSON.parse(JSON.stringify(BUTTON)); f(n.spec); redraw(WEB, n); assert.equal(go(), 1); assert.match(all1(), /is void: the web piece has changed/); }
    // the same check, but further off (the web line has become shorter); another check that nobody accepted; another native picture
    redraw(button({ step: 6 - .06 / DPR })); assert.equal(go(), 1); assert.match(all1(), /is void: text "löoi" length is now [\d.]+, accepted was up to/);
    redraw(button({ r: 12.7 })); assert.equal(go(), 1); assert.match(all1(), /is void: it does not name box button radius/); web(V);
    accepted({ ...entry, checks: { ...entry.checks, [L]: 'look' } }); assert.equal(go(), 1, '"look" is no way round a number');
    put2(spaced(.3, { ix: .3 / DPR })); accepted(entry); assert.equal(go(), 1); assert.match(all1(), /is void: the native picture has changed/); put2(off);
    for (const e of [{ ...entry, reason: ' ' }, { ...entry, checks: {} }, { ...entry, checks: { [L]: 'much' } }, { target: id, variant: V, reason: 'old', web: 'x', native: 'y' }]) { accepted(e); assert.throws(() => go(), /an entry needs a known target, variant, reason/); }
    accepted(entry, entry); assert.throws(() => go(), /two entries/);
    const bad = button({ word: 'löol' }); put(shot('SectionTitle', V), png.encode(bad)); stamp(); accepted({ ...entry, native: pictureHash(bad), checks: { [L]: 99, 'text "löoi" letters': 99, 'largest lump': 9999 } }); assert.equal(go(), 1, 'a FAIL cannot be accepted'); assert.match(all1(), /accepted\.json has no say/);
    put('accepted.json', '[]'); put(shot('SectionTitle', V), 'rubbish'); stamp(); assert.equal(go(), 1, 'a damaged picture');
    assert.throws(() => go('nosuch'), /no target/); assert.throws(() => go('--what'), /unknown option/); delete T.TARGETS[id].native; assert.throws(() => go('--variant', V), /no target has native: true/);
  } finally { console.log = log; for (const [k, n] of had) if (n) T.TARGETS[k].native = n; else delete T.TARGETS[k].native; fs.rmSync(dir, { recursive: true, force: true }); }
});

test('the variants: 130 % is always compared, 200 % waits for --large-text and the other densities for --phone, and both sides of a pair stand for one Android', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'parity-')), at = (...p) => path.join(dir, ...p), put = (f, b) => { fs.mkdirSync(path.dirname(at(f)), { recursive: true }); fs.writeFileSync(at(f), b); };
  const id = 'section-title', shot = (fn, v) => `native/${PACKAGE}/ShotsKt/${fn}_${v}_0a1b2c3d_0.png`, had = Object.entries(T.TARGETS).map(([k, t]) => [k, { native: t.native, oneSize: t.oneSize }]);
  const usual = T.variantsOf(T.TARGETS[id]).map(T.variantId), AT130 = ['w360-light-t130-uz', 'w360-dark-t130-uz'], AT200 = ['w360-light-t200-uz', 'w360-dark-t200-uz'], PHONE = ['w394d325-light-t100-uz', 'w360d3-light-t100-uz'], BOTH = ['w394d325-light-t130-uz', 'w394d325-light-t200-uz', 'w360d3-light-t130-uz', 'w360d3-light-t200-uz'];
  put('gallery/src/main/a.txt', 'x'); put('gallery/src/screenshotTest/a.kt', 'fun a()'); put('accepted.json', '[]');
  const stamp = () => fresh.writeStamp(at('render.json'), at('native'), dir), said = [], log = console.log, all1 = () => said.join('\n');
  const go = (...args) => { said.length = 0; console.log = s => said.push(String(s)); try { return run([...args, '--web', at('web'), '--native', at('native'), '--out', at('report.html'), '--accepted', at('accepted.json'), '--stamp', at('render.json')], { root: dir, webHash: () => 'now' }); } finally { console.log = log; } };
  const sizes = v => /-t130-/.test(v) ? { textSizes: { android: T.ANDROID, percent: 130, sp14: '18.8px' } } : /-t200-/.test(v) ? { textSizes: { android: T.ANDROID, percent: 200, sp14: '26px' } } : {};
  const web = (v, more = sizes(v)) => { put(`web/${id}/${v}.png`, png.encode(WEB)); put(`web/${id}/${v}.json`, JSON.stringify({ ...BUTTON, target: id, variant: { id: v }, made: 'now', browser: 'chromium 1.2', picture: { ...BUTTON.picture, px: [W, H] }, ...more })); };
  const passes = () => said.filter(s => /^PASS/.test(s)).length;
  try {
    for (const t of Object.values(T.TARGETS)) delete t.native; T.TARGETS[id].native = true; assert.ok(!T.TARGETS[id].oneSize, 'the target of this test has all the variants');
    assert.deepEqual(usual.filter(v => /-t130-/.test(v)), AT130, '130 % is one of the usual variants');
    for (const v of [...usual, ...AT200, ...PHONE, ...BOTH]) { web(v); put(shot('SectionTitle', v), png.encode(WEB)); } stamp();
    // the default run has 100 % and 130 %; the pictures of the optional variants are there (every preview is rendered) and wait
    assert.equal(go(), 0, all1()); assert.equal(passes(), usual.length); assert.match(all1(), /NOT COMPARED {2}section-title: w360-light-t200-uz, w360-dark-t200-uz \(only with --large-text\)/); assert.match(all1(), /NOT COMPARED {2}section-title: w394d325-light-t100-uz, w360d3-light-t100-uz \(only with --phone\)/); assert.match(all1(), /w360d3-light-t200-uz \(only with --large-text --phone\)/);
    assert.match(all1(), /large text: both sides with the text sizes of Android 15 and later/);
    // with the options they are expected like every other variant
    assert.equal(go('--large-text'), 0, all1()); assert.equal(passes(), usual.length + 2); assert.match(all1(), /only with --phone/); assert.ok(!/only with --large-text\)/.test(all1())); assert.match(all1(), /w394d325-light-t130-uz, .*\(only with --large-text --phone\)/, 'one of the two options is not enough');
    assert.equal(go('--phone'), 0, all1()); assert.equal(passes(), usual.length + 2); assert.equal(go('--large-text', '--phone'), 0, all1()); assert.equal(passes(), usual.length + 8); assert.ok(!/only with/.test(all1()));
    fs.rmSync(at(shot('SectionTitle', AT200[0]))); stamp(); assert.equal(go(), 0, 'not missed by the default run'); assert.equal(go('--large-text'), 1, 'a preview without the 200 %'); assert.match(all1(), /FAIL .*section-title w360-light-t200-uz\n.*no picture/); put(shot('SectionTitle', AT200[0]), png.encode(WEB)); stamp();
    fs.rmSync(at(shot('SectionTitle', AT130[0]))); stamp(); assert.equal(go(), 1, 'a preview without the 130 % is missed by every run'); assert.match(all1(), /FAIL .*section-title w360-light-t130-uz\n.*no picture/); put(shot('SectionTitle', AT130[0]), png.encode(WEB)); stamp();
    fs.rmSync(at(shot('SectionTitle', PHONE[1]))); stamp(); assert.equal(go(), 0); assert.equal(go('--phone'), 1, 'a preview without the second density'); assert.match(all1(), /FAIL .*section-title w360d3-light-t100-uz\n.*no picture/); put(shot('SectionTitle', PHONE[1]), png.encode(WEB)); stamp();
    fs.rmSync(at(shot('SectionTitle', BOTH[3]))); stamp(); assert.equal(go('--phone'), 0); assert.equal(go('--large-text', '--phone'), 1, 'a preview without larger text at the second density'); put(shot('SectionTitle', BOTH[3]), png.encode(WEB)); stamp();
    // the web side must have been given the sizes of the Android that the previews stand for, and must have taken them
    web(AT130[0], { textSizes: { android: 13, percent: 130, sp14: '18.2px' } }); assert.equal(go(), 1); assert.match(all1(), /the page had the text sizes of Android 13; the previews have those of Android 15/);
    web(AT130[0], {}); assert.equal(go(), 1); assert.match(all1(), /the page had no text sizes of a phone/);
    web(AT130[0], { textSizes: { android: T.ANDROID, percent: 130, sp14: '' } }); assert.equal(go(), 1); assert.match(all1(), /and did not take them/); web(AT130[0]); assert.equal(go(), 0);
    web(AT200[0], {}); assert.equal(go(), 0, 'a pair that is not judged is not looked at'); assert.equal(go('--large-text'), 1); assert.match(all1(), /the page had no text sizes of a phone/); web(AT200[0]);
    // a variant that the capture could not photograph left its reason in the place of the sheet: the pair fails with it, the others are judged
    put(`web/${id}/${AT130[1]}.json`, JSON.stringify({ target: id, variant: { id: AT130[1] }, made: 'now', cannotCapture: 'the bottom edge of the picture is #939694, not the background #949796' })); fs.rmSync(at(`web/${id}/${AT130[1]}.png`));
    assert.equal(go('--large-text'), 1); assert.match(all1(), /FAIL .*section-title w360-dark-t130-uz\n.*the web piece could not be photographed: the bottom edge of the picture/); assert.equal(passes(), usual.length + 1); web(AT130[1]); assert.equal(go('--large-text'), 0);
    // a target that says it has one size is not expected at others, and says why in the list of what was not compared; its preview must not have them either
    T.TARGETS[id].oneSize = 'nothing in it follows the font size';
    assert.equal(go(), 1, all1()); assert.equal(passes(), usual.length - 2); assert.match(all1(), /NOT COMPARED {2}section-title: at 100 % only \(nothing in it follows the font size\)/); assert.match(all1(), /FAIL .*section-title w360-light-t130-uz\n.*it says oneSize/); assert.match(all1(), /only with --large-text/);
    for (const v of AT130) fs.rmSync(at(shot('SectionTitle', v))); stamp(); assert.equal(go(), 0, all1()); assert.equal(go('--large-text'), 1); assert.match(all1(), /FAIL .*section-title w360-light-t200-uz\n.*it says oneSize/);
    for (const v of [...AT200, ...BOTH]) fs.rmSync(at(shot('SectionTitle', v))); stamp(); assert.equal(go('--large-text'), 0, all1()); assert.equal(go('--large-text', '--phone'), 0, 'the other densities are every target\'s'); delete T.TARGETS[id].oneSize;
  } finally { console.log = log; for (const [k, o] of had) for (const [f, v] of Object.entries(o)) if (v === undefined) delete T.TARGETS[k][f]; else T.TARGETS[k][f] = v; fs.rmSync(dir, { recursive: true, force: true }); }
});

test('the lists: every target has a state and says what it must contain; names are safe for the render tool', () => {
  const targets = Object.entries(T.TARGETS); assert.ok(targets.length >= 20);
  const used = new Set(), names = new Set();
  for (const [id, t] of targets) {
    assert.match(id, /^[a-z]+(-[a-z]+)*$/); assert.ok(T.STATES[t.state], `${id}: no state ${t.state}`); used.add(t.state); names.add(T.previewName(id));
    assert.ok(Array.isArray(t.expect) ? t.expect.length : t.expect && t.expect.label, id + ' says nothing about what it is');
    // always: 100 % at two widths in two colour schemes and in the target's languages, and 130 % in both colour schemes unless the target says why not
    if (t.screen) continue;          // a whole screen has its own variants: the next test
    const ids = T.variantsOf(t).map(T.variantId); assert.equal(new Set(ids).size, ids.length); assert.equal(ids.length, 4 + (t.langs || []).length + (t.oneSize ? 0 : 2) + (t.small ? 1 : 0)); for (const v of ids) { assert.match(v, /^[a-z0-9-]+$/); assert.match(v, /-t(85|100|130)-/, '200 % is off by default'); }
    assert.deepEqual(ids.filter(T.isLargeText), [...(t.small ? ['w360-light-t85-uz'] : []), ...(t.oneSize ? [] : ['w360-light-t130-uz', 'w360-dark-t130-uz'])], id); assert.ok(!(t.small && t.oneSize), id + ': one size, or a smaller one as well');
    // the optional ones: 200 % in both colour schemes unless the target says why not, two other densities for every target, and larger text at those with both options
    const large = T.variantsOf(t, { largeText: true }).map(T.variantId).filter(v => !ids.includes(v)), phone = T.variantsOf(t, { phone: true }).map(T.variantId).filter(v => !ids.includes(v));
    assert.deepEqual(large, t.oneSize ? [] : ['w360-light-t200-uz', 'w360-dark-t200-uz'], id); assert.deepEqual(phone, ['w394d325-light-t100-uz', 'w360d3-light-t100-uz'], id);
    for (const v of ids) assert.equal(T.optionOf(v), null); for (const v of large) { assert.equal(T.optionOf(v), '--large-text'); assert.ok(T.isLargeText(v)); } for (const v of phone) { assert.equal(T.optionOf(v), '--phone'); assert.ok(!T.isLargeText(v)); }
    const both = T.variantsOf(t, { largeText: true, phone: true }).map(T.variantId).filter(v => ![...ids, ...large, ...phone].includes(v)); assert.deepEqual(both, t.oneSize ? [] : ['w394d325-light-t130-uz', 'w394d325-light-t200-uz', 'w360d3-light-t130-uz', 'w360d3-light-t200-uz'], id);
    for (const v of both) { assert.equal(T.optionOf(v), '--large-text --phone'); assert.ok(T.isLargeText(v)); }
    if (t.oneSize) { assert.ok(t.native, id + ': oneSize is about a preview'); assert.ok(t.oneSize.length > 10, id + ': oneSize says why'); }
    assert.ok(!(t.whole && t.wholeTop), id + ': either all of it or its top');
    if (t.whole) assert.ok(!t.move, id + ': a piece that is put on whole pixels is not moved by a part of one as well');
  }
  assert.equal(names.size, targets.length, 'two targets with one preview name'); assert.equal(T.previewName('fav-cover-table'), 'FavCoverTable');
  assert.deepEqual(Object.keys(T.STATES).filter(s => !used.has(s)), [], 'states without a target');
  // the annotations of the gallery name exactly the variants that exist
  const kt = fs.readFileSync(path.join(fresh.ROOT, 'gallery/src/screenshotTest/kotlin/uz/bitik/gallery/parity/Parity.kt'), 'utf8'), named = [...new Set([...kt.matchAll(/@Preview\(name = "([^"]+)"/g)].map(m => m[1]))].sort();          // the screens have an annotation of their own, and some variants with the others in common
  assert.deepEqual(named, [...new Set(targets.flatMap(([, t]) => T.variantsOf(t, { largeText: true, phone: true }).map(T.variantId)))].sort());
  for (const id of T.DEMO) assert.ok(T.TARGETS[id], id);
});

test('the whole screens: few pictures, for they are large, and every size of a screen among them', () => {
  const screens = Object.entries(T.TARGETS).filter(([, t]) => t.screen); assert.ok(screens.length >= 9);
  for (const [id, t] of screens) {
    assert.match(id, /^screen-/); assert.ok(Array.isArray(t.expect), id + ' names texts, not one label'); assert.ok(!t.oneSize && !t.whole && !t.move, id);
    const of = o => T.variantsOf(t, o).map(T.variantId), langs = (t.langs || []).map(l => `w360-light-t100-${l}`), always = ['w360-light-t100-uz', 'w360-dark-t100-uz', 'w360-light-t130-uz', ...langs], PHONE = ['w394d325', 'w320d2', 'w800d2'];
    const sorted = l => [...l].sort(); assert.deepEqual(sorted(of()), sorted(always), id); assert.deepEqual(sorted(of({ largeText: true })), sorted([...always, 'w360-light-t200-uz']), id);
    assert.deepEqual(sorted(of({ phone: true })), sorted([...always, ...PHONE.map(p => p + '-light-t100-uz')]), id);
    assert.deepEqual(sorted(of({ largeText: true, phone: true })), sorted([...always, 'w360-light-t200-uz', ...PHONE.flatMap(p => [100, 200].map(z => `${p}-light-t${z}-uz`))]), id);
    for (const v of T.variantsOf(t, { largeText: true, phone: true })) assert.ok(T.HEIGHT[v.width], id);
  }
});
