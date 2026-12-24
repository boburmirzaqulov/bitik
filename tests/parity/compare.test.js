'use strict';
/* The comparison's mathematics on drawn pictures: no browser, no Gradle, no captures needed. Every kind of mistake the
   tool promises to see is made here on purpose, next to the differences it promises to forgive. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const os = require('os');
const path = require('path');
const zlib = require('zlib');
const png = require('./lib/png');
const { compare } = require('./lib/measure');
const { run } = require('./compare');
const T = require('./targets');

const DPR = 2.625, BEHIND = [228, 232, 230], FILL = [15, 110, 122], INK = [255, 255, 255], LINE = [210, 217, 214];
/* A button drawn by sampling each pixel 4 × 4: a rounded box with a border and three "letters" (bars), all in dp. */
function draw(o = {}) {
  const { w = 88, h = 53.4, bleed = 0, radius = 12, dx = 0, dy = 0, text = 0, fill = FILL, ink = INK, behind = BEHIND, line = LINE, linePx = 2, bars = 3, shadow = 0, wide = 3 } = o;
  const B = Math.round(bleed * DPR), W = Math.round(w * DPR), H = Math.round(h * DPR), img = { w: W + 2 * B, h: H + 2 * B, data: Buffer.alloc((W + 2 * B) * (H + 2 * B) * 4, 255) }, S = 4;
  const inBox = (x, y, inset, r) => { const l = inset, t = inset, R = W - inset, D = H - inset; if (x < l || y < t || x >= R || y >= D) return false; const cx = Math.max(l + r - x, x - (R - r), 0), cy = Math.max(t + r - y, y - (D - r), 0); return cx * cx + cy * cy <= r * r; };
  const inBar = (x, y) => { for (let k = 0; k < bars; k++) { const l = (24 + k * 14 + text) * DPR; if (x >= l && x < l + wide * DPR && y >= 18 * DPR && y < 34 * DPR) return true; } return false; };
  for (let py = 0; py < img.h; py++) for (let px = 0; px < img.w; px++) {
    const sum = [0, 0, 0];
    for (let j = 0; j < S; j++) for (let i = 0; i < S; i++) {
      const x = px - B - dx + (i + .5) / S, y = py - B - dy + (j + .5) / S, r = radius * DPR;
      const out = Math.hypot(Math.max(0, -x, x - W), Math.max(0, -y, y - H)), dim = shadow * Math.max(0, 1 - out / (bleed * DPR || 1));
      const c = inBox(x, y, linePx, r - linePx) ? (inBar(x, y) ? ink : fill) : inBox(x, y, 0, r) ? line : behind.map(v => v - dim);
      for (let k = 0; k < 3; k++) sum[k] += c[k];
    }
    for (let k = 0; k < 3; k++) img.data[(py * img.w + px) * 4 + k] = Math.round(sum[k] / S / S);
  }
  return img;
}
const sheet = (bleed = 0) => ({
  picture: { perDp: DPR, bleedDp: bleed }, origin: { x: Math.round(bleed * DPR), y: Math.round(bleed * DPR) },
  spec: { el: 'button', box: { x: 0, y: 0, w: 88, h: 53.4 }, radius: 12, background: '#0F6E7A', border: { width: .76, color: '#D2D9D6' }, text: [{ text: 'III', visible: { x: 22, y: 16, w: 36, h: 20 } }] }
});
const WEB = draw(), judge = o => compare(WEB, draw(o), sheet());
const find = (r, re) => { const c = r.checks.filter(c => re.test(c.name)); assert.ok(c.length, 'no such check: ' + re + ' in ' + r.checks.map(c => c.name)); return c; };
const verdict = (r, re) => find(r, re).map(c => c.verdict);

test('the same picture passes, and every kind of check has really run', () => {
  const r = judge();
  assert.equal(r.verdict, 'PASS'); assert.equal(r.score, 100);
  for (const re of [/^size/, /^fill/, /edges$/, /border left$/, /radius$/, /colour$/, /position$/, /weight$/, /^structure/, /^largest lump/]) find(r, re);
  assert.deepEqual(find(r, /^fill/).map(c => c.web).sort(), ['#0F6E7A', '#E4E8E6', '#FFFFFF'].sort());
  assert.ok(r.structure.busy > 500, 'the picture has edges to compare');
  for (const [web, native] of find(r, /radius$/)[0].radii) { assert.ok(Math.abs(web - 12) < 0.3, 'the radius is measured as ' + web); assert.equal(web, native); }
});

test('a shift of 1 px is forgiven and still reported; 1 dp is not forgiven', () => {
  const one = judge({ text: 1 / DPR });
  assert.equal(one.verdict, 'PASS', JSON.stringify(one.checks.filter(c => c.verdict !== 'PASS')));
  assert.ok(Math.abs(find(one, /position$/)[0].worst - 1) < 0.1, 'the shift is measured: ' + find(one, /position$/)[0].worst);
  for (const text of [1, -1]) { const dp = judge({ text }); assert.equal(dp.verdict, 'FAIL'); assert.deepEqual(verdict(dp, /position$/), ['FAIL']); assert.deepEqual(verdict(dp, /^structure/), ['FAIL']); }
  const whole = compare(draw({ bleed: 8 }), draw({ bleed: 8, dx: 3 }), sheet(8));
  assert.deepEqual(verdict(whole, /edges$/), ['FAIL'], 'the whole box 3 px to the right');
});

test('a colour one step off fails: background, fill, text and border, in any channel', () => {
  for (const [what, re] of [['behind', /^fill/], ['fill', /^fill/], ['ink', /colour$/], ['line', /border/]]) for (let ch = 0; ch < 3; ch++) {
    const c = { behind: BEHIND, fill: FILL, ink: INK, line: LINE }[what].slice(); c[ch] += c[ch] === 255 ? -1 : 1;
    const r = judge({ [what]: c });
    assert.equal(r.verdict, 'FAIL', what + ' channel ' + ch); assert.ok(verdict(r, re).includes('FAIL'), what + ' is caught by its own check'); assert.match(find(r, re).find(x => x.verdict === 'FAIL').delta, /^1 steps/);
  }
});

test('size: 1 px is rounding, more is a mistake and nothing else is judged then', () => {
  assert.deepEqual(verdict(judge({ w: 88.4 }), /^size/), ['PASS']);
  for (const o of [{ w: 89 }, { h: 54.4 }, { w: 87 }, { w: 40 }]) { const r = judge(o); assert.equal(r.verdict, 'FAIL'); assert.equal(r.score, 0); assert.deepEqual(r.checks.map(c => c.name), ['size']); }
});

test('radius, border thickness, a missing letter, a bolder letter, a missing shadow, no background', () => {
  for (const radius of [14, 10, 13, 11]) assert.deepEqual(verdict(judge({ radius }), /radius$/), ['FAIL'], 'radius ' + radius);
  assert.ok(verdict(judge({ linePx: 3 }), /border/).every(v => v === 'FAIL'));
  const gone = judge({ bars: 2 }); assert.equal(gone.verdict, 'FAIL'); assert.deepEqual(verdict(gone, /^largest lump/), ['FAIL']);
  assert.deepEqual(verdict(judge({ wide: 3.6 }), /weight$/), ['FAIL']);
  const flat = o => compare(draw({ bleed: 10, shadow: 30 }), draw({ bleed: 10, ...o }), sheet(10));
  assert.deepEqual(verdict(flat({ shadow: 31 }), /^shadow/), ['PASS']); assert.deepEqual(verdict(flat({ shadow: 0 }), /^shadow/), ['FAIL']);
  const clear = draw(); for (let i = 0; i < 40; i++) clear.data[i * 4 + 3] = 0;
  assert.deepEqual(verdict(compare(WEB, clear, sheet()), /^background/), ['FAIL']);
});

test('a hairline on the very edge of the picture: its presence, colour and thickness', () => {
  const row = (px, color) => { const img = { w: 200, h: 60, data: Buffer.alloc(200 * 60 * 4, 255) }; for (let y = 0; y < 60; y++) for (let x = 0; x < 200; x++) (y < px ? color : y > 20 && y < 40 && x > 20 && x < 60 ? INK : [248, 249, 248]).forEach((v, k) => { img.data[(y * 200 + x) * 4 + k] = v; }); return img; };
  const sh = { picture: { perDp: DPR, bleedDp: 0 }, origin: { x: 0, y: 0 }, spec: { el: 'li', box: { x: 0, y: 0, w: 200 / DPR, h: 60 / DPR }, border: { width: { top: .76, right: 0, bottom: 0, left: 0 }, color: { top: '#E4E8E6', right: 'none', bottom: 'none', left: 'none' } } } };
  const web = row(2, BEHIND), v = o => verdict(compare(web, o, sh), /border top$/);
  assert.deepEqual(v(web), ['PASS']); for (const o of [row(0, BEHIND), row(3, BEHIND), row(1, BEHIND), row(2, [228, 232, 231])]) assert.deepEqual(v(o), ['FAIL']);
});

test('an empty picture or one without the text cannot pass', () => {
  const blank = draw({ bars: 0 });
  assert.equal(compare(WEB, blank, sheet()).verdict, 'FAIL'); assert.equal(compare(blank, WEB, sheet()).verdict, 'FAIL');
  assert.equal(compare(blank, blank, sheet()).verdict, 'FAIL', 'the spec sheet promises text that neither picture has');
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

test('the command: a missing, doubled or wrong picture is a failure, an empty list is an error', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'parity-')), v = 'w360-light-t100-uz', put = (f, b) => { fs.mkdirSync(path.dirname(path.join(dir, f)), { recursive: true }); fs.writeFileSync(path.join(dir, f), b); };
  const log = console.log; const go = (pairs, ...more) => { put('pairs.json', JSON.stringify(pairs)); console.log = () => {}; try { return run(['--pairs', dir + '/pairs.json', '--web', dir + '/web', '--native', dir + '/native', '--out', dir + '/report.html', ...more]); } finally { console.log = log; } };
  const one = { 'btn-primary': { shot: 'a/ShotsKt/Btn', variants: [v] } };
  try {
    put(`web/btn-primary/${v}.png`, png.encode(WEB)); put(`web/btn-primary/${v}.json`, JSON.stringify(sheet()));
    assert.equal(go(one), 1, 'no native picture');
    put(`native/a/ShotsKt/Btn_${v}_0a1b2c3d_0.png`, png.encode(WEB)); assert.equal(go(one), 0);
    const page = fs.readFileSync(path.join(dir, 'report.html'), 'utf8'); assert.equal((page.match(/<img src="data:image\/png/g) || []).length, 4); assert.ok(!/(src|href)="(?!data:)/.test(page), 'the report loads nothing');
    assert.equal(go({ 'btn-primary': 'a/ShotsKt/Btn' }), 1, 'the other variants are expected, not skipped');
    put(`native/a/ShotsKt/BtnOther_${v}_0a1b2c3d_0.png`, png.encode(WEB)); assert.equal(go(one), 0, 'a longer function name is another preview');
    put(`native/a/ShotsKt/Btn_${v}_ffffffff_0.png`, png.encode(WEB)); assert.equal(go(one), 1, 'two pictures of one preview');
    fs.rmSync(path.join(dir, `native/a/ShotsKt/Btn_${v}_ffffffff_0.png`)); put(`native/a/ShotsKt/Btn_${v}_0a1b2c3d_0.png`, 'rubbish'); assert.equal(go(one), 1, 'a damaged picture');
    assert.throws(() => go({}), /nothing to compare/); assert.throws(() => go({ nosuch: 'a/B/C' }), /no "nosuch"/); assert.throws(() => go(one, 'toast'), /not in/);
    assert.throws(() => go(one, '--variant', 'w360-dark-t100-uz'), /no pair fits/); assert.throws(() => go({ 'btn-primary': { shot: 'a/b/c', variants: ['w1'] } }), /does not capture/);
  } finally { fs.rmSync(dir, { recursive: true, force: true }); }
});

test('the lists: every target has a state, every pair a target, variant names are safe for the render tool', () => {
  const targets = Object.entries(T.TARGETS); assert.ok(targets.length >= 20);
  const used = new Set();
  for (const [id, t] of targets) {
    assert.match(id, /^[a-z]+(-[a-z]+)*$/); assert.ok(T.STATES[t.state], `${id}: no state ${t.state}`); used.add(t.state);
    const ids = T.variantsOf(t).map(T.variantId); assert.equal(new Set(ids).size, ids.length); assert.equal(ids.length, 8 + (t.langs || []).length); for (const v of ids) assert.match(v, /^[a-z0-9-]+$/);
  }
  assert.deepEqual(Object.keys(T.STATES).filter(s => !used.has(s)), [], 'states without a target');
  for (const f of ['pairs.json', 'demo.pairs.json']) for (const id of Object.keys(JSON.parse(fs.readFileSync(path.join(__dirname, f), 'utf8')))) assert.ok(T.TARGETS[id], `${f}: ${id}`);
});
