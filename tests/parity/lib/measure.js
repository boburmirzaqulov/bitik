'use strict';
/* The mathematics of the comparison: pictures in, numbers out. No files, no browser. compare() returns
   { verdict, score, checks: [{ name, verdict, web, native, delta, note }], bad } where bad marks the pixels without a
   counterpart (for the report's difference picture).
   `sheet` (the web capture's JSON) says where boxes and texts are; without it only size, fills and structure are compared. */
const { at, hex } = require('./png');
const TH = require('../thresholds');

const RANK = { PASS: 0, REVIEW: 1, FAIL: 2 };
const worst = l => l.reduce((a, b) => RANK[b] > RANK[a] ? b : a, 'PASS');
const grade = (v, t) => !Number.isFinite(v) ? 'FAIL' : v <= t.pass + 1e-9 ? 'PASS' : v <= t.review + 1e-9 ? 'REVIEW' : 'FAIL';
const steps = (a, b) => Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1]), Math.abs(a[2] - b[2]));
const f1 = v => (Math.round(v * 10) / 10).toFixed(1), f2 = v => (Math.round(v * 100) / 100).toFixed(2);
const key = (d, o) => d[o] << 16 | d[o + 1] << 8 | d[o + 2], unkey = k => [k >> 16, k >> 8 & 255, k & 255];
const inside = (img, x, y) => x >= 0 && y >= 0 && x < img.w && y < img.h;

/* ---------- flat colours ---------- */
/** Colours of areas where a pixel and its eight neighbours are equal: fills, never smoothed edges. Map colour -> pixels. */
function flats(img, a) {
  const m = new Map(), { w, data: d } = img;
  for (let y = a.y + 1; y < a.y + a.h - 1; y++) for (let x = a.x + 1; x < a.x + a.w - 1; x++) {
    const k = key(d, (y * w + x) * 4); let same = true;
    for (let j = -1; j <= 1 && same; j++) for (let i = -1; i <= 1; i++) if (key(d, ((y + j) * w + x + i) * 4) !== k) { same = false; break; }
    if (same) m.set(k, (m.get(k) || 0) + 1);
  }
  return m;
}
function checkFills(W, N, area) {
  const min = Math.max(TH.flatMinPx, TH.flatShare * area.w * area.h), a = flats(W, area), b = flats(N, area), out = [], done = new Set();
  const big = m => [...m].filter(([, n]) => n >= min).sort((p, q) => q[1] - p[1]).map(([k]) => k);
  const near = (k, m) => [...m].filter(([, n]) => n >= min / 4).map(([c]) => c).sort((p, q) => steps(unkey(p), unkey(k)) - steps(unkey(q), unkey(k)))[0];
  if (!big(a).length || !big(b).length) return [{ name: 'fills', verdict: 'FAIL', web: big(a).length + ' flat colours', native: big(b).length + ' flat colours', delta: '', note: 'no flat colour to compare: is this the right picture?' }];
  for (const [from, to, web] of [[a, b, true], [b, a, false]]) for (const k of big(from)) {
    // the same colour must be there in a comparable amount, not as a crumb
    if ((to.get(k) || 0) >= from.get(k) / 4) { if (web) out.push({ name: 'fill', verdict: 'PASS', web: hex(unkey(k)), native: hex(unkey(k)), delta: '0' }); continue; }
    const o = near(k, to), pair = o === undefined ? 'none' : web ? k + '/' + o : o + '/' + k; if (done.has(pair) && o !== undefined) continue; done.add(pair);
    const dl = o === undefined ? 255 : steps(unkey(k), unkey(o)), mine = hex(unkey(k)), other = o === undefined ? '—' : hex(unkey(o));
    out.push({ name: 'fill', verdict: grade(Math.max(dl, 1), TH.colorSteps), web: web ? mine : other, native: web ? other : mine, delta: dl + ' steps', note: `${web ? 'web' : 'native'} colour has no equal area in the other picture` });
  }
  return out;
}

/* ---------- text ---------- */
/** Background, ink colour (exact when enough pixels are fully covered) of a small region with one line of text. */
function inkOf(img, a) {
  const m = new Map(); let bg = 0, n = 0;
  for (let y = a.y; y < a.y + a.h; y++) for (let x = a.x; x < a.x + a.w; x++) { const k = key(img.data, (y * img.w + x) * 4), c = (m.get(k) || 0) + 1; m.set(k, c); if (c > n) { n = c; bg = k; } }
  const B = unkey(bg); let far = 0; for (const k of m.keys()) far = Math.max(far, steps(unkey(k), B));
  if (far < 8) return null;          // nothing written here
  const dark = [...m].filter(([k]) => steps(unkey(k), B) >= far * 0.9).sort((p, q) => q[1] - p[1]);
  return { bg: B, ink: unkey(dark[0][0]), exact: dark[0][1] >= 8 };
}
const cover = (p, c) => { let s = 0, n = 0; for (let i = 0; i < 3; i++) { const v = c.ink[i] - c.bg[i]; s += (p[i] - c.bg[i]) * v; n += v * v; } return Math.max(0, Math.min(1, s / n)); };
/** Where the ink begins and ends in region a, to a fraction of a pixel, and how much of it there is. */
function inkBox(img, a, c) {
  const cols = new Float64Array(a.w), rows = new Float64Array(a.h); let mass = 0;
  for (let y = 0; y < a.h; y++) for (let x = 0; x < a.w; x++) { const v = cover(at(img, a.x + x, a.y + y), c); mass += v; if (v > cols[x]) cols[x] = v; if (v > rows[y]) rows[y] = v; }
  const first = v => { const i = v.findIndex(q => q >= 0.5); return i < 0 ? NaN : i + 1 - v[i] - (i ? v[i - 1] : 0); };
  return { l: a.x + first(cols), t: a.y + first(rows), r: a.x + a.w - first(cols.slice().reverse()), b: a.y + a.h - first(rows.slice().reverse()), mass };
}
/** The region of a line of text, wider by up to 6 px on each side as long as the web picture has no other ink there: text that moved is still found. */
function roomAround(W, a, c) {
  const clean = (x, y, w, h) => { for (let j = y; j < y + h; j++) for (let i = x; i < x + w; i++) if (!inside(W, i, j) || cover(at(W, i, j), c) >= 0.3 || steps(at(W, i, j), c.bg) > 0.5 * steps(c.ink, c.bg)) return false; return true; };
  const grow = strip => { let m = 0; while (m < 6 && (strip(m + 1, false))) m++; return m; };
  const L = grow(m => clean(a.x - m, a.y, 1, a.h)), R = grow(m => clean(a.x + a.w - 1 + m, a.y, 1, a.h)), T = grow(m => clean(a.x, a.y - m, a.w, 1)), B = grow(m => clean(a.x, a.y + a.h - 1 + m, a.w, 1));
  return { x: a.x - L, y: a.y - T, w: a.w + L + R, h: a.h + T + B };
}
function checkText(W, N, line, px) {
  const name = `text "${line.text.trim().slice(0, 24)}"`, a = px(line.visible), out = [];
  a.x = Math.max(0, a.x); a.y = Math.max(0, a.y); a.w = Math.min(a.w, W.w - a.x, N.w - a.x); a.h = Math.min(a.h, W.h - a.y, N.h - a.y);
  if (a.w < 3 || a.h < 3) return [];
  const w = inkOf(W, a);
  if (!w) return [{ name, verdict: 'FAIL', web: 'no ink', native: '', delta: '', note: 'the spec sheet has text here, the web picture does not: capture again' }];
  const room = roomAround(W, a, w); room.w = Math.min(room.w, N.w - room.x); room.h = Math.min(room.h, N.h - room.y);
  const n = inkOf(N, room);
  if (!n) return [{ name, verdict: 'FAIL', web: hex(w.ink), native: 'no ink', delta: '', note: 'nothing is written here' }];
  const ds = steps(w.ink, n.ink), exact = w.exact && n.exact;
  out.push({ name: name + ' colour', verdict: grade(ds, exact ? TH.colorSteps : TH.thinTextSteps), web: hex(w.ink), native: hex(n.ink), delta: ds + ' steps', ...(exact ? {} : { note: 'thin letters: compared roughly' }) });
  const p = inkBox(W, room, w), q = inkBox(N, room, n), d = ['l', 't', 'r', 'b'].map(k => q[k] - p[k]), m = Math.max(...d.map(Math.abs));
  out.push({ name: name + ' position', verdict: grade(m, TH.textPx), web: '', native: `left ${f1(d[0])} top ${f1(d[1])} right ${f1(d[2])} bottom ${f1(d[3])} px`, delta: f1(m) + ' px', worst: m });
  const r = q.mass / p.mass;
  out.push({ name: name + ' weight', verdict: grade(Math.abs(r - 1), TH.inkMass), web: '100 %', native: Math.round(r * 100) + ' % of the ink', delta: Math.round(Math.abs(r - 1) * 100) + ' %' });
  return out;
}

/* ---------- boxes: edges, borders, corners ---------- */
/** One side of a box: where it starts (distance inwards from the expected place, px) and the colour it starts with.
 *  want: the border's colour, when the side has one. The border may be far fainter than the fill behind it, so it is looked
 *  for by its colour (the nearest there is within the first pixels), and `color` says what was really found. */
function side(img, b, which, outsideAt, want, r) {
  const horiz = which === 'left' || which === 'right', sx = which === 'left' ? 1 : which === 'right' ? -1 : 0, sy = which === 'top' ? 1 : which === 'bottom' ? -1 : 0;
  const len = horiz ? b.h : b.w, found = [];
  // several places along the side, the middle value counts: spread out, so that letters near the edge meet only a few of
  // them; close to the middle where the corners are so round that the rest of the side is curved
  for (const f of r > 0.25 * len ? [0.42, 0.46, 0.5, 0.54, 0.58] : [0.28, 0.32, 0.36, 0.5, 0.64, 0.68, 0.72]) {
    const along = Math.floor(len * f), ox = horiz ? (sx > 0 ? b.x : b.x + b.w - 1) : b.x + along, oy = horiz ? b.y + along : (sy > 0 ? b.y : b.y + b.h - 1);
    let from = -5; while (from < 0 && !inside(img, ox + sx * from, oy + sy * from)) from++;
    const o = from <= -2 ? at(img, ox + sx * from, oy + sy * from) : outsideAt; if (!o && !want) continue;
    const line = []; for (let i = from; i <= 8 && inside(img, ox + sx * i, oy + sy * i); i++) line.push(at(img, ox + sx * i, oy + sy * i));
    const runAt = k => { let n = 1; while (k + n < line.length && steps(line[k + n], line[k]) <= 1) n++; return n; };
    if (!o) { const k = [0, 1, 2].sort((p, q) => steps(line[p], want) - steps(line[q], want) || p - q)[0]; found.push({ pos: k, color: line[k], run: runAt(k) }); continue; }          // a hairline on the very edge of the picture
    const ds = line.map(p => steps(p, o)), max = Math.max(...ds); if (max < 8) continue;          // the same colour in and out: there is no edge to see
    // the box's own colour: the first that lasts two pixels and clearly is not the outside (letters farther in may differ more, a shadow outside less)
    let k = want ? line.map((p, i) => [steps(p, want), i]).filter(([, i]) => i + from >= -2 && i + from <= 3 && ds[i] >= 4).sort((p, q) => p[0] - q[0] || p[1] - q[1]).map(([, i]) => i)[0] ?? -1 : ds.findIndex((v, i) => v >= Math.max(8, 0.15 * max) && i + 1 < line.length && steps(line[i], line[i + 1]) <= 2); if (k < 0) k = ds.indexOf(max);
    const C = ds[k], i = ds.findIndex(v => v >= C / 2);
    found.push({ pos: from + i + (i ? 1 - Math.min(1, ds[i] / C) - Math.min(1, ds[i - 1] / C) : 0), color: line[k], run: runAt(k) });
  }
  if (found.length < 3) return null;
  return found.sort((p, q) => p.pos - q.pos)[found.length >> 1];
}
/** The radius of a corner, dp, from the area it leaves empty: (1 − π/4) r². cx, cy: the box's corner; dx, dy: the way inwards. */
function corner(img, cx, cy, dx, dy, size, dpr) {
  if (!inside(img, cx, cy) || !inside(img, cx + dx * size, cy + dy * size)) return NaN;
  const o = at(img, cx, cy), edge = at(img, cx + dx * size, cy), C = steps(edge, o); if (C < 8) return NaN;
  let empty = 0;
  for (let j = 0; j < size; j++) for (let i = 0; i < size; i++) { const c = Math.min(1, steps(at(img, cx + dx * i, cy + dy * j), o) / C); empty += 1 - c; if (c >= 0.5) break; }
  return Math.sqrt(empty / (1 - Math.PI / 4)) / dpr;
}
function checkBox(W, N, node, px, dpr) {
  const b = px(node.box), out = [], name = 'box ' + node.el, radii = node.radius ? [].concat(node.radius) : [0];
  if (b.x < 0 || b.y < 0 || b.x + b.w > W.w || b.y + b.h > W.h || b.w < 8 || b.h < 8) return out;
  const r = Math.min(Math.max(...radii.map(v => typeof v === 'number' ? v : 1e3)), node.box.w / 2, node.box.h / 2);
  const outsideAt = img => r >= 3 && inside(img, b.x, b.y) ? at(img, b.x, b.y) : null;
  const S = {}, moved = [], bd = node.border;
  for (const k of ['left', 'top', 'right', 'bottom']) {
    // at the far sides the native picture may be a pixel longer: its box ends with it
    const bn = { ...b }; if (b.x + b.w === W.w) bn.w += N.w - W.w; if (b.y + b.h === W.h) bn.h += N.h - W.h;
    const wide = bd && (typeof bd.width === 'number' ? bd.width : bd.width[k]), col = bd && (typeof bd.color === 'string' ? bd.color : bd.color[k]), line = wide && col !== node.background && /^#[0-9A-F]{6}$/.test(col) ? unkey(parseInt(col.slice(1), 16)) : null;
    const p = side(W, b, k, outsideAt(W), line, r * dpr), q = side(N, bn, k, outsideAt(N), line, r * dpr); S[k] = [p, q, bn];
    if (line && !(p && steps(p.color, line) <= 1)) out.push({ name: `${name} border ${k}`, verdict: 'PASS', web: col + ' by the spec', native: 'not measured', delta: '', note: 'the web picture does not show this border clearly: look at it yourself', blind: true });
    if (p && !q) { moved.push([k, NaN]); continue; } if (!p) continue;
    moved.push([k, q.pos - p.pos]);
    if (line && steps(p.color, line) <= 1) {
      const ds = steps(p.color, q.color), dt = Math.abs(p.run - q.run);
      out.push({ name: `${name} border ${k}`, verdict: worst([grade(ds, TH.colorSteps), grade(dt, TH.borderPx)]), web: `${hex(p.color)} ${p.run} px`, native: `${hex(q.color)} ${q.run} px`, delta: `${ds} steps, ${dt} px` });
    }
  }
  if (moved.length) { const m = Math.max(...moved.map(([, v]) => Math.abs(v))); out.unshift({ name: name + ' edges', verdict: grade(m, TH.boxPx), web: '', native: moved.map(([k, v]) => `${k} ${f1(v)}`).join(' ') + ' px', delta: f1(m) + ' px' }); }
  if (r >= 3) {
    const size = Math.min(Math.ceil(r * dpr) + 7, Math.floor(b.w / 2) - 1, Math.floor(b.h / 2) - 1), off = (k, i) => S[k][i] ? Math.round(S[k][i].pos) : 0;
    const four = (img, i) => { const B = i ? { ...b, w: S.right[2].w, h: S.bottom[2].h } : b, L = B.x + off('left', i), T = B.y + off('top', i), R = B.x + B.w - 1 - off('right', i), D = B.y + B.h - 1 - off('bottom', i);
      return [corner(img, L, T, 1, 1, size, dpr), corner(img, R, T, -1, 1, size, dpr), corner(img, R, D, -1, -1, size, dpr), corner(img, L, D, 1, -1, size, dpr)]; };
    const p = four(W, 0), q = four(N, 1), seen = p.map((v, i) => [v, q[i]]).filter(([v]) => Math.abs(v - r) <= 0.3 + r * 0.07);
    // the method is trusted only where it finds, in the web picture, the radius the CSS says; a faint edge inside a shadow is left to `structure`
    if (!seen.length) out.push({ name: name + ' radius', verdict: 'PASS', web: r + ' dp by the spec', native: 'not measured', delta: '', note: 'too little contrast here to measure it: look at the corners yourself', blind: true });
    else { const m = Math.max(...seen.map(([v, u]) => Math.abs(v - u))); out.push({ name: name + ' radius', verdict: grade(m, TH.radiusDp), web: seen.map(([v]) => f1(v)).join(' ') + ' dp', native: seen.map(([, u]) => f1(u)).join(' ') + ' dp', delta: f2(m) + ' dp', radii: seen }); }
  }
  return out;
}

/* ---------- structure ---------- */
/** A channel after a small (1-2-1) blur, with the least and greatest value among each pixel's neighbours within r px. */
function channel(img, c, w, h) {
  const v = new Float32Array(w * h), t = new Float32Array(w * h), cl = (i, n) => i < 0 ? 0 : i >= n ? n - 1 : i;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const g = i => img.data[(y * img.w + cl(i, w)) * 4 + c]; t[y * w + x] = (g(x - 1) + 2 * g(x) + g(x + 1)) / 4; }
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) v[y * w + x] = (t[cl(y - 1, h) * w + x] + 2 * t[y * w + x] + t[cl(y + 1, h) * w + x]) / 4;
  return v;
}
function range(v, w, h, r, op) {
  const t = new Float32Array(w * h), o = new Float32Array(w * h);
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { let m = v[y * w + x]; for (let i = Math.max(0, x - r); i <= Math.min(w - 1, x + r); i++) m = op(m, v[y * w + i]); t[y * w + x] = m; }
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { let m = t[y * w + x]; for (let j = Math.max(0, y - r); j <= Math.min(h - 1, y + r); j++) m = op(m, t[j * w + x]); o[y * w + x] = m; }
  return o;
}
/** Marks the pixels of either picture whose value lies outside what the other has within 1 px. */
function structure(W, N) {
  const w = Math.min(W.w, N.w), h = Math.min(W.h, N.h), bad = new Uint8Array(w * h), busy = new Uint8Array(w * h);
  for (let c = 0; c < 3; c++) {
    const a = channel(W, c, w, h), b = channel(N, c, w, h), al = range(a, w, h, 1, Math.min), ah = range(a, w, h, 1, Math.max), bl = range(b, w, h, 1, Math.min), bh = range(b, w, h, 1, Math.max);
    const al2 = range(al, w, h, 1, Math.min), ah2 = range(ah, w, h, 1, Math.max), bl2 = range(bl, w, h, 1, Math.min), bh2 = range(bh, w, h, 1, Math.max);
    for (let i = 0; i < w * h; i++) {
      const local = Math.max(ah2[i] - al2[i], bh2[i] - bl2[i]), out = Math.max(bl[i] - a[i], a[i] - bh[i], al[i] - b[i], b[i] - ah[i]);
      if (local > 12) busy[i] = 1; if (out > TH.structureTol.base + TH.structureTol.share * local) bad[i] = 1;
    }
  }
  let nb = 0, ne = 0; for (let i = 0; i < w * h; i++) { nb += bad[i]; ne += busy[i] | bad[i]; }
  // the largest group of marked pixels that touch each other
  const seen = new Uint8Array(w * h); let lump = { n: 0 };
  for (let s = 0; s < w * h; s++) if (bad[s] && !seen[s]) {
    const q = [s]; seen[s] = 1; let x0 = w, y0 = h, x1 = 0, y1 = 0;
    for (let k = 0; k < q.length; k++) { const x = q[k] % w, y = (q[k] - x) / w; x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
      for (let j = Math.max(0, y - 1); j <= Math.min(h - 1, y + 1); j++) for (let i = Math.max(0, x - 1); i <= Math.min(w - 1, x + 1); i++) { const t = j * w + i; if (bad[t] && !seen[t]) { seen[t] = 1; q.push(t); } } }
    if (q.length > lump.n) lump = { n: q.length, x: x0, y: y0, w: x1 - x0 + 1, h: y1 - y0 + 1 };
  }
  return { w, h, bad, share: ne ? nb / ne * 100 : 0, busy: ne, lump };
}
/** The largest difference around the element (its shadow), after a 5 × 5 mean; 3 px next to the element are its own edge. */
function around(W, N, el) {
  const w = Math.min(W.w, N.w), h = Math.min(W.h, N.h), near = (x, y) => x >= el.x - 5 && y >= el.y - 5 && x < el.x + el.w + 5 && y < el.y + el.h + 5; let m = 0, where = null, n = 0;
  for (let y = 2; y < h - 2; y++) for (let x = 2; x < w - 2; x++) { if (near(x, y)) continue; n++;
    for (let c = 0; c < 3; c++) { let s = 0; for (let j = -2; j <= 2; j++) for (let i = -2; i <= 2; i++) s += W.data[((y + j) * W.w + x + i) * 4 + c] - N.data[((y + j) * N.w + x + i) * 4 + c]; s = Math.abs(s) / 25; if (s > m) { m = s; where = [x, y]; } } }
  return { m: n ? m : NaN, where };
}

function compare(W, N, sheet) {
  const dpr = sheet ? sheet.picture.perDp : 2.625, checks = [];
  const add = l => checks.push(...[].concat(l)), dw = N.w - W.w, dh = N.h - W.h, dm = Math.max(Math.abs(dw), Math.abs(dh));
  add({ name: 'size', verdict: grade(dm, TH.sizePx), web: `${W.w} × ${W.h} px`, native: `${N.w} × ${N.h} px`, delta: `${dw} × ${dh} px (${f1(dw / dpr)} × ${f1(dh / dpr)} dp)` });
  let clear = 0; for (let i = 3; i < N.data.length; i += 4) if (N.data[i] !== 255) clear++;
  if (clear) add({ name: 'background', verdict: 'FAIL', web: 'opaque', native: clear + ' px see-through', delta: '', note: 'the preview must paint the colour that lies behind the piece' });
  const st = structure(W, N);
  if (dm <= TH.sizePx.review) {          // of different size: the places in the two pictures do not correspond, more numbers would only mislead
    const bleed = sheet ? Math.round(sheet.picture.bleedDp * dpr) : 0, el = { x: bleed, y: bleed, w: Math.min(W.w, N.w) - 2 * bleed, h: Math.min(W.h, N.h) - 2 * bleed };
    add(checkFills(W, N, el));
    if (sheet) {
      const o = sheet.origin, px = b => { const x = Math.round(o.x + b.x * dpr), y = Math.round(o.y + b.y * dpr); return { x, y, w: Math.round(o.x + (b.x + b.w) * dpr) - x, h: Math.round(o.y + (b.y + b.h) * dpr) - y }; };
      (function walk(n) {
        if (n.background || n.border) if (n.box) add(checkBox(W, N, n, px, dpr));
        for (const t of n.text || []) add(checkText(W, N, t, px));
        for (const k of n.children || []) walk(k);
      })(sheet.spec);
    }
    if (bleed) { const a = around(W, N, el); add({ name: 'shadow around', verdict: grade(a.m, TH.shadowSteps), web: '', native: '', delta: f1(a.m) + ' steps', note: a.where ? `largest at ${f1((a.where[0] - bleed) / dpr)}, ${f1((a.where[1] - bleed) / dpr)} dp` : '' }); }
    add({ name: 'structure', verdict: grade(st.share, TH.structurePct), web: '', native: '', delta: f1(st.share) + ' % unmatched' });
    add({ name: 'largest lump', verdict: grade(st.lump.n, TH.lumpPx), web: '', native: '', delta: st.lump.n + ' px', note: st.lump.n ? `at ${f1((st.lump.x - bleed) / dpr)}, ${f1((st.lump.y - bleed) / dpr)} dp, ${f1(st.lump.w / dpr)} × ${f1(st.lump.h / dpr)} dp` : '' });
  }
  const verdict = worst(checks.map(c => c.verdict));
  // one number for sorting and for progress ("how close"), never for the verdict
  const score = dm > TH.sizePx.review ? 0 : Math.max(0, Math.round(100 - st.share * 2 - 10 * checks.filter(c => c.verdict === 'FAIL').length - 3 * checks.filter(c => c.verdict === 'REVIEW').length));
  return { verdict, score, checks, structure: st };
}

module.exports = { compare, worst, grade, flats, structure, corner, RANK };
