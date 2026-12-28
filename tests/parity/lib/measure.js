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
/** What a check says: its verdict, the number (or numbers) behind it, and the limits they were held against. */
const graded = (value, limit) => Array.isArray(value) ? { verdict: worst(value.map((v, i) => grade(v, limit[i]))), value, limit } : { verdict: grade(value, limit), value, limit };
const steps = (a, b) => Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1]), Math.abs(a[2] - b[2]));
const f1 = v => (Math.round(v * 10) / 10).toFixed(1), f2 = v => (Math.round(v * 100) / 100).toFixed(2);
const key = (d, o) => d[o] << 16 | d[o + 1] << 8 | d[o + 2], unkey = k => [k >> 16, k >> 8 & 255, k & 255];
const inside = (img, x, y) => x >= 0 && y >= 0 && x < img.w && y < img.h;

/* ---------- flat colours ---------- */
/** Colours of areas where a pixel and its eight neighbours are equal: fills, never smoothed edges. Map colour -> pixels. */
function flats(img, a, skip) {
  const m = new Map(), { data: d } = img, w = Math.max(0, a.w), h = Math.max(0, a.h), K = new Int32Array(w * h);
  for (let y = 0; y < h; y++) for (let x = 0, o = ((y + a.y) * img.w + a.x) * 4; x < w; x++, o += 4) K[y * w + x] = key(d, o);
  for (let y = 1; y < h - 1; y++) for (let x = 1; x < w - 1; x++) {
    const o = y * w + x, k = K[o];
    if (K[o + 1] === k && K[o - 1] === k && K[o - w] === k && K[o + w] === k && K[o - w - 1] === k && K[o - w + 1] === k && K[o + w - 1] === k && K[o + w + 1] === k && !(skip && skip(x, y))) m.set(k, (m.get(k) || 0) + 1);
  }
  return m;
}
/** declared: the opaque colours the spec sheet names. blended: the sheet has something half transparent, so a colour it does
 *  not name may be a mix, which each renderer rounds for itself. */
function checkFills(W, N, area, declared = new Set(), blended = false, skip = null, inks = [], screen = false) {
  const min = Math.max(TH.flatMinPx, TH.flatShare * area.w * area.h), a = flats(W, area, skip), b = flats(N, area, skip), out = [], done = new Set();
  const big = m => [...m].filter(([, n]) => n >= min).sort((p, q) => q[1] - p[1]).map(([k]) => k);
  const near = (k, m) => [...m].filter(([, n]) => n >= min / 4).map(([c]) => c).sort((p, q) => steps(unkey(p), unkey(k)) - steps(unkey(q), unkey(k)))[0];
  const nearest = (l, k) => l.reduce((m, c) => Math.min(m, steps(c, unkey(k))), 999), grounds = [...declared].map(c => unkey(parseInt(c.slice(1), 16)));
  const letters = k => nearest(inks, k) <= 40 && nearest(inks, k) < nearest(grounds, k) && Math.max(a.get(k) || 0, b.get(k) || 0) < 0.06 * area.w * area.h;          // the inside of letters and icons: they have their own colour check
  /* A whole screen has room for shadows, and one is a ramp whose steps are bands of one colour, each larger than a flat colour needs to be to
     count. Where a band ends is a matter of rounding, so such a colour is asked for pixel by pixel: where one picture has it, the other is no
     further from it than two shadows may be. Only narrow ones: a ground, or what a dialog's scrim makes of it, covers more and must be the very colour. */
  const band = (k, web, wide = false) => { const [P, Q] = web ? [W, N] : [N, W]; let n = 0, off = 0;
    for (let y = area.y; y < area.y + area.h; y++) for (let x = area.x; x < area.x + area.w; x++) if (key(P.data, (y * P.w + x) * 4) === k) { n++; if (steps(at(P, x, y), at(Q, x, y)) > (wide ? 1 : TH.shadowSteps.pass)) off++; }
    return n < (wide ? TH.wideBandShare : TH.bandShare) * area.w * area.h && off < n / 4; };
  if (!big(a).length || !big(b).length) return [{ name: 'fills', verdict: 'FAIL', web: big(a).length + ' flat colours', native: big(b).length + ' flat colours', delta: '', note: 'no flat colour to compare: is this the right picture?' }];
  for (const [from, to, web] of [[a, b, true], [b, a, false]]) for (const k of big(from)) {
    if (letters(k)) continue;
    if (screen && !declared.has(hex(unkey(k))) && (band(k, web) || band(k, web, true))) continue;
    const mine = hex(unkey(k)), here = from.get(k), there = to.get(k) || 0;
    if (there >= here / 4) { if (web) out.push({ name: 'fill', verdict: 'PASS', web: mine, native: mine, delta: 'equal' }); continue; }
    if (there) { out.push({ name: 'fill', verdict: 'FAIL', web: `${mine} on ${web ? here : there} px`, native: `${mine} on ${web ? there : here} px`, delta: 'area', note: 'the same colour covers far less in one of the pictures' }); continue; }
    const o = near(k, to), pair = o === undefined ? k + '/none' : web ? k + '/' + o : o + '/' + k; if (done.has(pair)) continue; done.add(pair);
    const dl = o === undefined ? 255 : steps(unkey(k), unkey(o)), other = o === undefined ? 'nothing like it' : hex(unkey(o)), mix = blended && !declared.has(mine);
    out.push({ name: 'fill', ...graded(dl, mix ? TH.blendSteps : TH.colorSteps), web: web ? mine : other, native: web ? other : mine, delta: dl + (dl === 1 ? ' step' : ' steps'), ...(mix ? { note: 'a mix with something half transparent' } : {}) });
  }
  return out;
}

/** Whole screens: the colours of the boxes that are left to the picture. They need not cover enough of a screen to be one of its flat colours, but are there or not. */
function checkLeft(W, N, colours) {
  if (!colours.length) return [];
  const all = img => { const m = new Map(); for (let i = 0; i < img.w * img.h; i++) { const k = key(img.data, i * 4); m.set(k, (m.get(k) || 0) + 1); } return m; }, w = all(W), n = all(N), out = [];
  for (const c of colours) { const k = parseInt(c.slice(1), 16), here = w.get(k) || 0, there = n.get(k) || 0; if (here >= TH.leftMinPx) out.push({ name: 'colour ' + c, verdict: there >= here / 2 ? 'PASS' : 'FAIL', web: here + ' px', native: there + ' px', delta: '' }); }
  return out;
}
/** Whole screens: what is off by so little that the picture as a whole forgives it, but over an area: half a shadow, a ground without a box. Counted
 *  in squares of 8 px that are calm in both pictures (no letter, no edge), by the mean of each: noise and the ends of a shadow's bands cancel out. */
function checkCalm(W, N, where) {
  const K = 8, w = Math.min(W.w, N.w), h = Math.min(W.h, N.h); let count = 0, most = 0, at0 = null;
  for (let y = 0; y + K <= h; y += K) for (let x = 0; x + K <= w; x += K) {
    let mean = 0;
    for (let c = 0; c < 3 && mean >= 0; c++) {
      let a = 255, b = 0, p = 255, q = 0, sum = 0;
      for (let j = y; j < y + K; j++) for (let i = x; i < x + K; i++) { const u = W.data[(j * W.w + i) * 4 + c], v = N.data[(j * N.w + i) * 4 + c]; if (u < a) a = u; if (u > b) b = u; if (v < p) p = v; if (v > q) q = v; sum += u - v; }
      mean = b - a > TH.calmRange || q - p > TH.calmRange ? -1 : Math.max(mean, Math.abs(sum) / K / K);
    }
    if (mean >= TH.calmSteps) { count++; if (mean > most) { most = mean; at0 = [x, y]; } }
  }
  return [{ name: 'calm areas', ...graded(count, TH.calmSquares), web: '', native: '', delta: count + ' squares', note: at0 ? `the most, ${f1(most)} steps, at ${where(at0)}` : '' }];
}

/* ---------- ink: letters and icons ---------- */
const parse = s => { const m = /^#([0-9A-F]{6})( @([\d.]+))?$/.exec(s || ''); return m ? { rgb: unkey(parseInt(m[1], 16)), alpha: m[3] ? +m[3] : 1 } : null; };
/** The colours of a small region with one kind of ink: its background, and the ink colour (exact when enough pixels are
 *  fully covered). want: the ink the spec sheet names; with it a second colour in the region is not taken for the ink. */
function inkOf(img, a, want) {
  const m = new Map(); let bg = 0, n = 0;
  for (let y = a.y; y < a.y + a.h; y++) for (let x = a.x; x < a.x + a.w; x++) { const k = key(img.data, (y * img.w + x) * 4), c = (m.get(k) || 0) + 1; m.set(k, c); if (c > n) { n = c; bg = k; } }
  const B = unkey(bg); let far = 0; for (const k of m.keys()) far = Math.max(far, steps(unkey(k), B));
  if (far < 8) return null;          // nothing is drawn here
  let dark = [...m].filter(([k]) => steps(unkey(k), B) >= far * 0.9);
  if (want) { const like = [...m].filter(([k, c]) => c >= 8 && steps(unkey(k), want) <= 40 && steps(unkey(k), B) >= 8); if (like.length) dark = like; }
  dark.sort((p, q) => q[1] - p[1]);
  const pure = want ? m.get(want[0] << 16 | want[1] << 8 | want[2]) || 0 : 0;          // a few pixels of exactly the wanted colour settle it, however many shades of smoothing lie around
  return pure >= 3 && steps(want, B) >= 8 ? { bg: B, ink: want.slice(), count: Math.max(pure, dark[0][1]), exact: true } : { bg: B, ink: unkey(dark[0][0]), count: dark[0][1], exact: dark[0][1] >= 8 };
}
const cover = (p, c) => { let s = 0, n = 0; for (let i = 0; i < 3; i++) { const v = c.ink[i] - c.bg[i]; s += (p[i] - c.bg[i]) * v; n += v * v; } return Math.max(0, Math.min(1, s / n)); };
/** How much of each pixel of region a is covered with ink, 0–1. Outside the picture: nothing. */
function coverage(img, a, c) {
  const v = new Float32Array(a.w * a.h), n = [0, 1, 2].reduce((s, i) => s + (c.ink[i] - c.bg[i]) ** 2, 0), k = [0, 1, 2].map(i => (c.ink[i] - c.bg[i]) / n);
  for (let y = 0; y < a.h; y++) { const Y = a.y + y; if (Y < 0 || Y >= img.h) continue; for (let x = 0; x < a.w; x++) { const X = a.x + x; if (X < 0 || X >= img.w) continue; const o = (Y * img.w + X) * 4, d = img.data; const s = (d[o] - c.bg[0]) * k[0] + (d[o + 1] - c.bg[1]) * k[1] + (d[o + 2] - c.bg[2]) * k[2]; v[y * a.w + x] = s < 0 ? 0 : s > 1 ? 1 : s; } }
  return { v, w: a.w, h: a.h, x: a.x, y: a.y };
}
/** Where the ink begins and ends, to a fraction of a pixel, and how much of it there is. */
function extent(m) {
  const cols = new Float64Array(m.w), rows = new Float64Array(m.h); let mass = 0;
  for (let y = 0; y < m.h; y++) for (let x = 0; x < m.w; x++) { const v = m.v[y * m.w + x]; mass += v; if (v > cols[x]) cols[x] = v; if (v > rows[y]) rows[y] = v; }
  const first = v => { const i = v.findIndex(q => q >= 0.5); return i < 0 ? NaN : i + 1 - v[i] - (i ? v[i - 1] : 0); };
  return { l: m.x + first(cols), t: m.y + first(rows), r: m.x + m.w - first(cols.slice().reverse()), b: m.y + m.h - first(rows.slice().reverse()), mass };
}
/** Region a, wider on each side so that ink that moved is still found, but never into what belongs to a neighbour: half of
 *  the free space in the web picture, 6 px at most. (Taking all of it would let a neighbour that moved by 1 px in.) */
function roomAround(W, a, c) {
  const free = (x, y, w, h) => { for (let j = y; j < y + h; j++) for (let i = x; i < x + w; i++) if (!inside(W, i, j) || steps(at(W, i, j), c.bg) > 0.3 * steps(c.ink, c.bg)) return false; return true; };
  const grow = strip => { let m = 0; while (m < 12 && free(...strip(m + 1))) m++; return Math.min(6, m >> 1); };
  const L = grow(m => [a.x - m, a.y, 1, a.h]), R = grow(m => [a.x + a.w - 1 + m, a.y, 1, a.h]), T = grow(m => [a.x, a.y - m, a.w, 1]), B = grow(m => [a.x, a.y + a.h - 1 + m, a.w, 1]);
  return { x: a.x - L, y: a.y - T, w: a.w + L + R, h: a.h + T + B };
}
/** Two coverage maps of the same region with b moved by (dx, dy): the sum of the squared differences, and the largest mean
 *  difference of any 3 × 3 pixels. Two renderers smooth an edge differently, but one pixel's too much stands next to
 *  another's too little and the mean stays small; a missing dot, tail or bar is one-sided over 3 × 3 pixels and more.
 *  Each map is moved by half the way, so that both are softened alike. win: only this part ({ x, y, w, h } in the maps).
 *  enough: a sum beyond this is of no interest. (Half of the time of a comparison is spent here.) */
const shift = (dx, dy) => { const x = Math.floor(dx), y = Math.floor(dy), fx = dx - x, fy = dy - y; return { x, y, p: (1 - fx) * (1 - fy), q: fx * (1 - fy), r: (1 - fx) * fy, s: fx * fy }; };
function sampleAt(m, x, y, by) {
  const { v, w, h } = m, l = x + by.x, t = y + by.y, o = t * w + l;
  if (l >= 0 && t >= 0 && l + 1 < w && t + 1 < h) return v[o] * by.p + v[o + 1] * by.q + v[o + w] * by.r + v[o + w + 1] * by.s;
  const left = l >= 0 && l < w, right = l + 1 >= 0 && l + 1 < w, up = t >= 0 && t < h, down = t + 1 >= 0 && t + 1 < h;          // outside: nothing
  return (left && up ? v[o] * by.p : 0) + (right && up ? v[o + 1] * by.q : 0) + (left && down ? v[o + w] * by.r : 0) + (right && down ? v[o + w + 1] * by.s : 0);
}
function differ(a, b, dx, dy, win, full, enough = Infinity) {
  const { x: X, y: Y, w, h } = win, D = full ? new Float32Array(w * h) : null, A = shift(-dx / 2, -dy / 2), B = shift(dx / 2, dy / 2); let sum = 0;
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) { const d = sampleAt(b, X + x, Y + y, B) - sampleAt(a, X + x, Y + y, A); if (D) D[y * w + x] = d; sum += d * d; }
    if (sum > enough) return { sum };          // it only grows: this place is not the best one any more
  }
  if (!full) return { sum };
  let max = 0, where = [0, 0];
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { let s = 0; for (let j = Math.max(0, y - 1); j <= Math.min(h - 1, y + 1); j++) for (let i = Math.max(0, x - 1); i <= Math.min(w - 1, x + 1); i++) s += D[j * w + i]; s = Math.abs(s) / 9; if (s > max) { max = s; where = [x, y]; } }
  return { sum, max, where };
}
/** The place where b fits a best, near (dx, dy), in quarters of a pixel, and what is left of the difference there. */
function fit(a, b, dx, dy, win, reach = 0.75) {
  let best = null; const near = (cx, cy, r, step) => { for (let j = -r; j <= r + 1e-9; j += step) for (let i = -r; i <= r + 1e-9; i += step) { const { sum } = differ(a, b, cx + i, cy + j, win, false, best ? best.sum : Infinity); if (!best || sum < best.sum - 1e-9) best = { sum, dx: cx + i, dy: cy + j }; } };
  near(dx, dy, reach, 0.75); const c = best; near(c.dx, c.dy, 0.5, 0.25);
  return { ...best, ...differ(a, b, best.dx, best.dy, win, true) };
}
/* the ink of a line by the spec sheet, on the visible part. The letters' own places count too: a canvas, which measured the
   ink, cannot be told about digits of equal width */
const inkRegion = (t, px) => {
  const g = t.glyphs || [], i = t.ink || t.visible, l = Math.max(t.visible.x, Math.min(i.x, ...g.map(k => k[1]))), r = Math.min(t.visible.x + t.visible.w, Math.max(i.x + i.w, ...g.map(k => k[1] + k[2]))), a = px({ x: l, y: i.y, w: r - l, h: i.h });
  return { x: a.x - 1, y: a.y - 1, w: a.w + 2, h: a.h + 2 };
};
const clamp = (a, img) => { const x = Math.max(0, a.x), y = Math.max(0, a.y); return { x, y, w: Math.min(a.x + a.w, img.w) - x, h: Math.min(a.y + a.h, img.h) - y }; };
/** What the two pictures say about one line of text; the numbers, not yet judged. */
function measureText(W, N, t, px, dpr, color) {
  const a = clamp(inkRegion(t, px), W); if (a.w < 3 || a.h < 3) return null;
  const want = parse(t.color || color), w = inkOf(W, a, want && want.rgb); if (!w) return { missing: 'web' };
  const room = roomAround(W, a, w), n = inkOf(N, clamp(room, N), w.ink); if (!n) return { missing: 'native', w };
  const A = coverage(W, room, w), B = coverage(N, room, n), p = extent(A), q = extent(B), d = { l: q.l - p.l, t: q.t - p.t, r: q.r - p.r, b: q.b - p.b };
  const mid = (u, v) => { const m = (u + v) / 2; return Number.isFinite(m) ? Math.max(-3, Math.min(3, m)) : 0; }, glyphs = [];
  for (const [ch, x, gw] of t.glyphs || []) {
    if (!ch.trim() && ch !== '…') continue;
    const c = px({ x, y: t.visible.y, w: gw, h: 1 }), x0 = Math.max(0, c.x - 1 - room.x), x1 = Math.min(room.w, c.x + c.w + 1 - room.x); if (x1 - x0 < 2) continue;
    const win = { x: x0, y: 0, w: x1 - x0, h: room.h }, along = p.r > p.l ? (c.x + c.w / 2 - p.l) / (p.r - p.l) : 0;
    let own = 0; for (let y = 0; y < win.h; y++) for (let i = x0 + 1; i < x1 - 1; i++) own += A.v[y * A.w + i];
    // where to look for it: along a line that is a little longer everything has moved in proportion; where a letter is missing or
    // another one is wider, what stands before it has moved with the beginning of the line and what follows with its end
    const lim = v => Number.isFinite(v) ? Math.max(-3, Math.min(3, v)) : 0, tries = [lim(d.l + (d.r - d.l) * along)]; if (!(Math.abs(d.r - d.l) <= 1.5)) tries.push(lim(d.l), lim(d.r));
    const f = tries.map(x => fit(A, B, x, mid(d.t, d.b), win)).sort((p, q) => p.sum - q.sum)[0];
    glyphs.push({ ch, ink: own, dx: f.dx, dy: f.dy, rest: f.max, at: [room.x + x0 + f.where[0], f.where[1] + room.y] });
  }
  return { w, n, d, mass: q.mass / p.mass, length: (d.r - d.l), glyphs, size: q.b - q.t - (p.b - p.t) };
}

/** What the two pictures say about an icon: like a line of text whose only letter is the whole drawing. */
function measureIcon(W, N, node, px) {
  const b = px(node.box), a = clamp({ x: b.x - 1, y: b.y - 1, w: b.w + 2, h: b.h + 2 }, W), want = parse(node.color), w = inkOf(W, a, want && want.rgb); if (!w) return { missing: 'web' };
  const room = roomAround(W, a, w), n = inkOf(N, clamp(room, N), w.ink); if (!n) return { missing: 'native', w };
  const A = coverage(W, room, w), B = coverage(N, room, n), p = extent(A), q = extent(B), d = { l: q.l - p.l, t: q.t - p.t, r: q.r - p.r, b: q.b - p.b }, mid = (u, v) => Number.isFinite(u + v) ? Math.max(-3, Math.min(3, (u + v) / 2)) : 0;
  const f = fit(A, B, mid(d.l, d.r), mid(d.t, d.b), { x: 0, y: 0, w: room.w, h: room.h });
  return { w, n, d, mass: q.mass / p.mass, rest: f.max, dx: f.dx, dy: f.dy, wide: d.r - d.l, high: d.b - d.t, at: [room.x + f.where[0], room.y + f.where[1]] };
}
/** Region a of the web picture laid over region b (of the same size) of the native one, colour channel by colour channel,
 *  1 = the greatest contrast in it: for a drawing of several colours, or a corner. */
function lay(W, N, a, b, reach) {
  if (![[W, a], [N, b]].every(([i, r]) => r.x >= 0 && r.y >= 0 && r.x + r.w <= i.w && r.y + r.h <= i.h)) { const c = [a, b].map(r => ({ ...r })); const L = Math.max(0, -a.x, -b.x), T = Math.max(0, -a.y, -b.y), R = Math.max(0, a.x + a.w - W.w, b.x + b.w - N.w), D = Math.max(0, a.y + a.h - W.h, b.y + b.h - N.h); for (const r of c) { r.x += L; r.y += T; r.w -= L + R; r.h -= T + D; } if (c[0].w < 6 || c[0].h < 6) return { missing: 'native' }; [a, b] = c; }
  const map = (img, r, c) => { const v = new Float32Array(r.w * r.h); for (let y = 0; y < r.h; y++) for (let x = 0; x < r.w; x++) v[y * r.w + x] = img.data[((r.y + y) * img.w + r.x + x) * 4 + c]; return { v, w: r.w, h: r.h }; };
  let span = 0; const maps = [0, 1, 2].map(c => { const m = map(W, a, c), lo = m.v.reduce((s, v) => Math.min(s, v), 255), hi = m.v.reduce((s, v) => Math.max(s, v), 0); span = Math.max(span, hi - lo); return [m, map(N, b, c), lo]; });
  if (span < 6) return { missing: 'web' };
  for (const [m, n, lo] of maps) for (const k of [m, n]) for (let i = 0; i < k.v.length; i++) k.v[i] = (k.v[i] - lo) / span;
  // Equal where it lies, to its very edge: it has not moved. Asked first, for stripes (a flag) look the same wherever they are moved along themselves.
  const still = Math.max(...maps.map(([m, n]) => differ(m, n, 0, 0, { x: 0, y: 0, w: a.w, h: a.h }, true).max)); if (still <= TH.stillRest) return { dx: 0, dy: 0, rest: still };
  let best = null; const e = Math.ceil(reach), win = { x: e, y: e, w: a.w - 2 * e, h: a.h - 2 * e };
  const near = (cx, cy, r, step) => { for (let dy = cy - r; dy <= cy + r + 1e-9; dy += step) for (let dx = cx - r; dx <= cx + r + 1e-9; dx += step) { if (Math.max(Math.abs(dx), Math.abs(dy)) > reach) continue; let sum = 0; for (const [m, n] of maps) sum += differ(m, n, dx, dy, win).sum; if (!best || sum < best.sum) best = { sum, dx, dy }; } };
  near(0, 0, reach, reach > 1 ? 1 : 0.5); near(best.dx, best.dy, 0.5, 0.25);
  return { dx: best.dx, dy: best.dy, rest: Math.max(...maps.map(([m, n]) => differ(m, n, best.dx, best.dy, win, true).max)) };
}
/** For a region that is flat in the web picture (lay: missing 'web'): how many pixels of the native one are of another colour. */
function beyond(W, N, a, b) {
  const lo = [255, 255, 255], hi = [0, 0, 0]; let n = 0;
  for (let y = 0; y < a.h; y++) for (let x = 0; x < a.w; x++) if (inside(W, a.x + x, a.y + y)) at(W, a.x + x, a.y + y).forEach((v, c) => { lo[c] = Math.min(lo[c], v); hi[c] = Math.max(hi[c], v); });
  for (let y = 0; y < b.h; y++) for (let x = 0; x < b.w; x++) if (inside(N, b.x + x, b.y + y) && at(N, b.x + x, b.y + y).some((v, c) => v < lo[c] - 1 || v > hi[c] + 1)) n++;
  return n;
}
const measurePicture = (W, N, node, px) => lay(W, N, px(node.box), px(node.box), 2);

const pxs = d => `left ${f1(d.l)} top ${f1(d.t)} right ${f1(d.r)} bottom ${f1(d.b)} px`, most = d => Math.max(...Object.values(d).map(Math.abs));
const st = n => n + (n === 1 ? ' step' : ' steps'), st0 = st;
function colorCheck(name, w, n, want, blend) {
  // a pure colour covers as many pixels in both pictures; a shade that only happens to be frequent does not
  const d = steps(w.ink, n.ink), exact = w.exact && n.exact && (d === 0 || n.count >= 0.4 * w.count), mix = blend || (want && want.alpha < 1);
  return { name: name + ' colour', ...graded(d, !exact ? TH.thinSteps : mix ? TH.blendSteps : TH.colorSteps), web: hex(w.ink), native: hex(n.ink), delta: st(d), ...(exact ? {} : { note: 'too thin to show its pure colour: compared roughly' }) };
}
const gone = (name, m) => ({ name, verdict: 'FAIL', web: m.missing === 'web' ? 'nothing there' : 'there', native: m.missing === 'web' ? '' : 'nothing there', delta: '', note: m.missing === 'web' ? 'the spec sheet has it, the web picture does not: capture again' : '' });
function checkText(W, N, line, px, dpr, color, blend, where) {
  const name = `text "${line.text.trim().slice(0, 24)}"`, m = measureText(W, N, line, px, dpr, color); if (!m) return []; if (m.missing) return [gone(name, m)];
  const out = [colorCheck(name, m.w, m.n, parse(line.color || color), blend)], move = most(m.d), far = m.glyphs.reduce((a, g) => Math.max(a, Math.abs(g.dx), Math.abs(g.dy)), 0), stretch = Math.max(Math.abs(m.length), Math.abs(m.size));
  out.push({ name: name + ' position', ...graded(Math.max(move, far), TH.textPx), web: '', native: pxs(m.d), delta: f1(Math.max(move, far)) + ' px', worst: move });
  out.push({ name: name + ' length', ...graded(stretch, TH.textStretchPx), web: '', native: `${f1(m.length)} px longer, ${f1(m.size)} px higher`, delta: f1(stretch) + ' px', note: stretch > TH.textStretchPx.pass ? 'another font size, letter spacing or rounded letter widths (TextMotion.Animated)' : '' });
  out.push({ name: name + ' weight', ...graded(Math.abs(m.mass - 1), TH.inkMass), web: '100 %', native: Math.round(m.mass * 100) + ' % of the ink', delta: Math.round(Math.abs(m.mass - 1) * 100) + ' %' });
  if (!m.glyphs.length) out.push({ name: name + ' letters', verdict: 'FAIL', web: '', native: '', delta: '', note: 'the spec sheet does not say where the letters are: capture again' });
  else {
    const bad = m.glyphs.filter(g => g.rest > TH.glyphRest.pass).sort((a, b) => b.rest - a.rest), max = m.glyphs.reduce((a, g) => Math.max(a, g.rest), 0);
    out.push({ name: name + ' letters', ...graded(max, TH.glyphRest), web: m.glyphs.length + ' letters', native: bad.length ? 'differs at ' + bad.slice(0, 6).map(g => `"${g.ch}"`).join(' ') : 'the same', delta: f2(max), note: bad.length ? `the largest at ${where(bad[0].at)}` : '', glyphs: m.glyphs });
  }
  return out;
}
function checkIcon(W, N, node, px, blend, name, where) {
  if (node.manyColours || node.backgroundImage || node.image) { const m = measurePicture(W, N, node, px); if (m.missing) return [gone(name, m)]; const mv = Math.max(Math.abs(m.dx), Math.abs(m.dy));
    return [{ name: name + ' position', ...graded(mv, TH.iconPx), web: '', native: `${f1(m.dx)} ${f1(m.dy)} px`, delta: f1(mv) + ' px' }, { name: name + ' drawing', ...graded(m.rest, TH.iconRest), web: '', native: '', delta: f2(m.rest), note: 'several colours: compared as a picture' }]; }
  const m = measureIcon(W, N, node, px); if (m.missing) return [gone(name, m)];
  const move = most(m.d), stretch = Math.max(Math.abs(m.wide), Math.abs(m.high));
  return [colorCheck(name, m.w, m.n, parse(node.color), blend),
    { name: name + ' position', ...graded(move, TH.iconPx), web: '', native: pxs(m.d), delta: f1(move) + ' px' },
    { name: name + ' size', ...graded(stretch, TH.iconStretchPx), web: '', native: `${f1(m.wide)} px wider, ${f1(m.high)} px higher`, delta: f1(stretch) + ' px' },
    { name: name + ' ink', ...graded(Math.abs(m.mass - 1), TH.iconMass), web: '100 %', native: Math.round(m.mass * 100) + ' %', delta: Math.round(Math.abs(m.mass - 1) * 100) + ' %' },
    { name: name + ' drawing', ...graded(m.rest, TH.iconRest), web: '', native: '', delta: f2(m.rest), note: m.rest > TH.iconRest.pass ? 'the largest at ' + where(m.at) : '' }];
}

/* ---------- boxes: edges, borders, corners ---------- */
/** One side of a box: where it starts (distance inwards from the expected place, px) and the colour it starts with.
 *  want: the border's colour, when the side has one. The border may be far fainter than the fill behind it, so it is looked
 *  for by its colour (the nearest there is within the first pixels), and `color` says what was really found.
 *  out: how many pixels outwards still belong to the ground the box lies on (a switch's knob has five). */
function side(img, b, which, outsideAt, want, r, out = 5) {
  const horiz = which === 'left' || which === 'right', sx = which === 'left' ? 1 : which === 'right' ? -1 : 0, sy = which === 'top' ? 1 : which === 'bottom' ? -1 : 0;
  const len = horiz ? b.h : b.w, found = [];
  // several places along the side, the middle value counts: spread out, so that letters near the edge meet only a few of
  // them; close to the middle where the corners are so round that the rest of the side is curved
  for (const f of r > 0.25 * len ? (r > 0.4 * len ? [0.47, 0.485, 0.5, 0.515, 0.53] : [0.42, 0.46, 0.5, 0.54, 0.58]) : [0.28, 0.32, 0.36, 0.5, 0.64, 0.68, 0.72]) {
    const along = Math.floor(len * f), ox = horiz ? (sx > 0 ? b.x : b.x + b.w - 1) : b.x + along, oy = horiz ? b.y + along : (sy > 0 ? b.y : b.y + b.h - 1);
    let from = -out; while (from < 0 && !inside(img, ox + sx * from, oy + sy * from)) from++;
    const o = from <= -2 ? at(img, ox + sx * from, oy + sy * from) : outsideAt; if (!o && !want) continue;
    const line = []; for (let i = from; i <= 8 && inside(img, ox + sx * i, oy + sy * i); i++) line.push(at(img, ox + sx * i, oy + sy * i));
    const runAt = k => { let n = 1; while (k + n < line.length && steps(line[k + n], line[k]) <= 1) n++; return n; };
    // thickness to a fraction: how much of the pixels around k has the border's colour rather than that of either side of it
    const thickAt = k => { if (!want) return NaN; const far = Math.max(6, Math.min(steps(line[Math.max(0, k - 4)], want) || 99, steps(line[Math.min(line.length - 1, k + 5)], want) || 99)); let t = 0; for (let i = Math.max(0, k - 2); i < Math.min(line.length, k + 5); i++) t += Math.max(0, 1 - steps(line[i], want) / far); return t; };
    if (!o) { const k = [0, 1, 2].sort((p, q) => steps(line[p], want) - steps(line[q], want) || p - q)[0]; found.push({ pos: k, color: line[k], run: runAt(k), thick: thickAt(k) }); continue; }          // a hairline on the very edge of the picture
    const ds = line.map(p => steps(p, o)), max = Math.max(...ds); if (max < 8) continue;          // the same colour in and out: there is no edge to see
    // the box's own colour: where the climb out of the ground's colour ends, that is, where the next step is small against the
    // height climbed. Not where two pixels are equal: right behind its edge a box may lie in a shadow, as the track of a
    // switch does beside its knob, and none of its pixels is like the next. (Letters farther in may differ more, a shadow outside less.)
    let k = want ? line.map((p, i) => [steps(p, want), i]).filter(([, i]) => i + from >= -2 && i + from <= 3 && ds[i] >= 4).sort((p, q) => p[0] - q[0] || p[1] - q[1]).map(([, i]) => i)[0] ?? -1 : ds.findIndex((v, i) => v >= Math.max(8, 0.15 * max) && i + 1 < line.length && steps(line[i], line[i + 1]) <= Math.max(2, 0.08 * v)); if (k < 0) k = ds.indexOf(max);
    const C = ds[k], i = ds.findIndex(v => v >= C / 2);
    found.push({ pos: from + i + (i ? 1 - Math.min(1, ds[i] / C) - Math.min(1, ds[i - 1] / C) : 0), color: line[k], run: runAt(k), thick: thickAt(k) });
  }
  if (found.length < 3) return null;
  const mid = found.sort((p, q) => p.pos - q.pos)[found.length >> 1]; if (!want) return mid;
  return { ...mid, color: found.map(f => f.color).sort((p, q) => steps(p, want) - steps(q, want))[0], thick: found.map(f => f.thick).sort((p, q) => p - q)[found.length >> 1] };
}
/** The radius of a corner, dp, from the area it leaves empty: (1 − π/4) r². cx, cy: the box's corner; dx, dy: the way inwards. */
function corner(img, cx, cy, dx, dy, size, dpr) {
  if (!inside(img, cx, cy) || !inside(img, cx + dx * size, cy + dy * size)) return NaN;
  const o = at(img, cx, cy), edge = at(img, cx + dx * size, cy), C = steps(edge, o); if (C < TH.cornerSteps) return NaN;
  let empty = 0;
  for (let j = 0; j < size; j++) for (let i = 0; i < size; i++) { const c = Math.min(1, steps(at(img, cx + dx * i, cy + dy * j), o) / C); empty += 1 - c; if (c >= 0.5) break; }
  // an edge on a fraction of a pixel leaves that fraction empty in every line: not the corner's doing
  const part = (x, y) => { const c = Math.min(1, steps(at(img, x, y), o) / C); return c >= 0.5 ? 1 - c : 0; }, last = size - 1;
  empty -= part(cx, cy + dy * last) * size + part(cx + dx * last, cy) * (size - 7);
  return Math.sqrt(Math.max(0, empty) / (1 - Math.PI / 4)) / dpr;
}
/** The pixels on which a browser paints a box of the spec sheet: every edge rounded from its exact place. It counts in 64ths of a pixel, so
 *  that is rounded to first (as in capture.js): an edge at exactly half a pixel comes out of the dp of the sheet as 962.4999. */
const edge = v => Math.round(Math.round(v * 64) / 64);
const pixelsOf = (b, o, dpr) => { const x = edge(o.x + b.x * dpr), y = edge(o.y + b.y * dpr); return { x, y, w: edge(o.x + (b.x + b.w) * dpr) - x, h: edge(o.y + (b.y + b.h) * dpr) - y }; };

/** How far outwards from box b its own ground reaches on each side, for a box inside another that has a colour of its own. */
const ground = (b, g) => g ? { left: b.x - g.x - 1, top: b.y - g.y - 1, right: g.x + g.w - b.x - b.w - 1, bottom: g.y + g.h - b.y - b.h - 1 } : null;
const outward = (free, k) => free && free[k] >= 1 ? Math.min(5, free[k]) : 5;
/** The ring that an outline draws, in pixels: from `gap` to `out` outside the box (negative: inside it). */
const ringOf = (o, dpr) => { const wide = Math.round(o.width * dpr), gap = Math.trunc(o.offset * dpr + Math.sign(o.offset) * 0.05); return { wide, gap, out: gap + wide }; };
/** A border that lies under an outline inside the box: the web picture shows the ring's colour all over it. Then it cannot
 *  be measured and need not be, as long as the native picture shows the ring there too. null: it does not lie under one. */
function underRing(W, N, b, bn, node, dpr, which, thick, line, mix, what) {
  const o = node.outline, want = o && parse(o.color), { gap, out } = o ? ringOf(o, dpr) : {}; if (!want || out > 0 || -out > 0 || -gap < thick) return null;
  const h = which === 'left' || which === 'right', far = which === 'right' || which === 'bottom';
  const spot = (img, q, f, i) => { const a = Math.floor((h ? q.h : q.w) * f), x = h ? (far ? q.x + q.w - 1 - i : q.x + i) : q.x + a, y = h ? q.y + a : far ? q.y + q.h - 1 - i : q.y + i; return inside(img, x, y) ? at(img, x, y) : null; };
  let bare = 0, n = 0, seen = null;
  for (let i = 0; i < thick; i++) for (const f of [0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9]) {
    const p = spot(W, b, f, i), q = spot(N, bn, f, i); if (!p || steps(p, want.rgb) > (mix || want.alpha < 1 ? 24 : 1)) return null;
    n++; if (!q || steps(q, p) > steps(line, p) / 2) { bare++; seen = seen || q; }
  }
  return { name: what, verdict: bare ? 'FAIL' : 'PASS', web: 'under the ring', native: bare ? `${seen ? hex(seen) : 'nothing'} at ${bare} of ${n} places` : 'under the ring', delta: '', note: bare ? 'the ring does not cover it here' : '' };
}
function checkBox(W, N, node, px, dpr, blend, name, room, on, centres) {
  const b = px(node.box), out = [], radii = node.radius ? [].concat(node.radius) : [0];
  if (b.x < 0 || b.y < 0 || b.x + b.w > W.w || b.y + b.h > W.h || b.w < 8 || b.h < 8) return [{ name, verdict: 'REVIEW', web: '', native: 'not measured', delta: '', note: 'too small, or partly outside the picture', blind: true }];
  const r = Math.min(Math.max(...radii.map(v => typeof v === 'number' ? v : 1e3)), node.box.w / 2, node.box.h / 2);
  const outsideAt = img => r >= 3 && inside(img, b.x, b.y) ? at(img, b.x, b.y) : null, free = ground(b, on && px(on.box)) || (node.outline && node.outline.offset > 0 ? Object.fromEntries(['left', 'top', 'right', 'bottom'].map(k => [k, Math.max(1, Math.trunc(node.outline.offset * dpr) - 2)])) : null), lines = [];
  // a sharp inset shadow (the ring of a focused field) is a border by another name
  const ring = (node.shadow || []).find(s => s.inset && !s.blur && s.spread > 0 && !s.x && !s.y), S = {}, moved = [], bd = node.border || (ring && { width: ring.spread, color: ring.color }), bn = { ...b }, root = b.x === room.left && b.y === room.top && W.w - b.x - b.w === room.right && W.h - b.y - b.h === room.bottom;
  if (root) { bn.w += N.w - W.w; bn.h += N.h - W.h; }          // the piece itself: the native picture may be a pixel longer, and its box with it
  const seeThrough = blend || / @/.test(node.background || '');
  for (const k of ['left', 'top', 'right', 'bottom']) {
    const wide = bd && (typeof bd.width === 'number' ? bd.width : bd.width[k]), col = bd && (typeof bd.color === 'string' ? bd.color : bd.color[k]), want = wide && col !== node.background && parse(col), line = want ? want.rgb : null;
    const p = side(W, b, k, outsideAt(W), line, r * dpr, outward(free, k)), q = side(N, bn, k, outsideAt(N), line, r * dpr, outward(free, k)); S[k] = [p, q];
    if (line) lines.push([k, p, q, want, col]);
    if (p && !q) { moved.push([k, NaN]); continue; } if (!p) continue;
    moved.push([k, q.pos - p.pos]);
  }
  // the border: its colour and thickness. On a round box no line of sight meets it squarely, so its four sides are one thing there
  const round = r * dpr > 0.4 * Math.min(b.w, b.h), sidesOf = round && lines.length ? [['', ...lines.filter(l => l[1] && l[2]).reduce((a, l) => { const best = (u, v) => !u || steps(v.color, l[3].rgb) < steps(u.color, l[3].rgb) ? v : u; return [best(a[0], l[1]), best(a[1], l[2]), l[3], l[4], a[4].concat([[l[1].thick, l[2].thick]])]; }, [null, null, lines[0][3], lines[0][4], []])]] : lines.map(l => [...l, l[1] && l[2] ? [[l[1].thick, l[2].thick]] : []]);
  for (const [k, p, q, want, col, thick] of sidesOf) {
    const what = `${name} border${k && ' ' + k}`, mix = seeThrough || want.alpha < 1, bw = typeof bd.width === 'number' ? bd.width : bd.width[k];
    const covered = k && underRing(W, N, b, bn, node, dpr, k, Math.max(1, Math.round(bw * dpr)), want.rgb, blend, what); if (covered) { out.push(covered); continue; }
    if (!p || steps(p.color, want.rgb) > (mix ? 24 : 1)) { out.push({ name: what, verdict: 'REVIEW', web: col + ' by the spec', native: 'not measured', delta: '', note: 'the web picture does not show this border clearly: look at it yourself', blind: true }); continue; }
    if (!q || !thick.length) { out.push({ name: what, verdict: 'FAIL', web: hex(p.color), native: 'no border', delta: '' }); continue; }
    const ds = steps(p.color, q.color), mean = i => thick.reduce((s, t) => s + t[i], 0) / thick.length, a = mean(0), c = mean(1);
    out.push({ name: what, ...graded([ds, Math.abs(a - c)], [mix ? TH.blendSteps : TH.colorSteps, TH.borderPx]), web: `${hex(p.color)} ${f1(a)} px`, native: `${hex(q.color)} ${f1(c)} px`, delta: `${st(ds)}, ${f1(Math.abs(a - c))} px` });
  }
  if (moved.length) { const m = Math.max(...moved.map(([, v]) => Math.abs(v))); // where its centre went, against the box it lies on: rounding moves the two together, a mistake moves one on the other
    const by = Object.fromEntries(moved), mid = (u, v) => by[u] !== undefined && by[v] !== undefined ? (by[u] - by[v]) / 2 : 0, own = [mid('left', 'right'), mid('top', 'bottom')], base = on ? centres.get(on) || [0, 0] : own, off = Math.max(Math.abs(own[0] - base[0]), Math.abs(own[1] - base[1]));
    centres.set(node, own); centres.set(node.box, by);
    out.unshift({ name: name + ' edges', ...graded([m, off], [node.onThePage ? TH.pageBoxPx : TH.boxPx, TH.boxCentrePx]), web: '', native: moved.map(([k, v]) => Number.isNaN(v) ? k + ' no edge' : `${k} ${f1(v)}`).join(' ') + ' px', delta: Number.isNaN(m) ? 'missing' : f1(m) + ' px', off, note: off > TH.boxCentrePx.pass ? `moved by ${f1(off)} px on the box it lies on` : '' }); }
  if (node.background) {          // its own fill, however small the box is in the picture: the most frequent colour well inside
    const fillOf = (img, q) => { const m = new Map(); for (let y = q.y + 4; y < q.y + q.h - 4; y++) for (let x = q.x + 4; x < q.x + q.w - 4; x++) if (inside(img, x, y)) { const k = key(img.data, (y * img.w + x) * 4); m.set(k, (m.get(k) || 0) + 1); } const l = [...m].sort((u, v) => v[1] - u[1]); return { most: l.length ? unkey(l[0][0]) : null, all: m }; };
    // the most frequent colour in there, or one that covers as much of it as in the web picture: half of a box may be of another colour (a knob, a dialog on its scrim)
    const w = fillOf(W, b), n = fillOf(N, bn), p = w.most, k0 = p && [...w.all].sort((u, v) => v[1] - u[1])[0], q = k0 && (n.all.get(k0[0]) || 0) >= .9 * k0[1] ? p : n.most, want = parse(node.background);
    if (p && q && (seeThrough || node.filter || steps(p, want.rgb) <= 1)) { const d = steps(p, q); out.push({ name: name + ' fill', ...graded(d, seeThrough || node.filter ? TH.blendSteps : TH.colorSteps), web: hex(p), native: hex(q), delta: st(d) }); }
  }
  if (r >= 3) {
    const size = Math.min(Math.ceil(r * dpr) + 7, Math.floor(b.w / 2) - 1, Math.floor(b.h / 2) - 1), off = (k, i) => S[k][i] ? Math.round(S[k][i].pos) : 0;
    const places = i => { const B = i ? bn : b, L = B.x + off('left', i), T = B.y + off('top', i), R = B.x + B.w - 1 - off('right', i), D = B.y + B.h - 1 - off('bottom', i); return [[L, T, 1, 1], [R, T, -1, 1], [R, D, -1, -1], [L, D, 1, -1]]; };
    const P = places(0), Q = places(1), ways = ['top left', 'top right', 'bottom right', 'bottom left'], p = P.map(k => corner(W, ...k, size, dpr)), q = Q.map(k => corner(N, ...k, size, dpr));
    // the method is trusted only where it finds, in the web picture, the radius the CSS says
    const each = i => Math.min(typeof radii[i % radii.length] === 'number' ? radii[i % radii.length] : 1e3, r), seen = [0, 1, 2, 3].filter(i => Math.abs(p[i] - each(i)) <= 0.3 + each(i) * 0.07);
    if (seen.length) { const m = Math.max(...seen.map(i => Math.abs(p[i] - q[i]))); out.push({ name: name + ' radius', ...graded(m, node.onThePage ? TH.pageRadiusDp : TH.radiusDp), web: seen.map(i => f1(p[i])).join(' ') + ' dp', native: seen.map(i => f1(q[i])).join(' ') + ' dp', delta: f2(m) + ' dp', radii: seen.map(i => [p[i], q[i]]) }); }
    // the others (faint, inside a shadow, or letters close by): the corner of one picture laid over that of the other
    for (const i of [0, 1, 2, 3].filter(i => !seen.includes(i))) {
      const n = Math.ceil(r * dpr * 0.6) + 5, at0 = ([x, y, dx, dy]) => ({ x: dx > 0 ? x - 2 : x - n + 3, y: dy > 0 ? y - 2 : y - n + 3, w: n, h: n }), m = lay(W, N, at0(P[i]), at0(Q[i]), 0.5);
      out.push(m.missing ? { name: `${name} corner ${ways[i]}`, verdict: 'REVIEW', web: '', native: 'not measured', delta: '', note: 'too little contrast: look at it yourself', blind: true } : { name: `${name} corner ${ways[i]}`, ...graded(m.rest, node.onThePage ? TH.pageCornerRest : TH.cornerRest), web: '', native: '', delta: f2(m.rest), note: 'its radius cannot be measured here: compared as a picture' });
    }
  }
  return out;
}
/** An outline: the ring that CSS draws around a box at a distance (or inside it, at a negative one), here round what has the
 *  focus. The browser cuts its width and its distance down to whole pixels, so its edges are sharp. moved: how far the native box itself
 *  lies off on each side, where that is known: the ring is judged against its own box. */
function checkOutline(W, N, node, px, dpr, blend, name, room, moved = {}) {
  const b = px(node.box), o = node.outline, want = parse(o.color), { wide, gap, out } = ringOf(o, dpr), mix = blend || (want && want.alpha < 1);
  const none = (verdict, native, note) => [{ name, verdict, web: `${o.color} ${wide} px`, native, delta: '', note, ...(verdict === 'REVIEW' ? { blind: true } : {}) }];
  if (!want || wide < 1) return none('REVIEW', 'not measured', 'the spec sheet does not give it a colour and a width: look at it yourself');
  const bn = { ...b }; if (b.x === room.left && b.x + b.w === W.w - room.right) bn.w += N.w - W.w; if (b.y === room.top && b.y + b.h === W.h - room.bottom) bn.h += N.h - W.h;
  const rad = Math.max(...[].concat(node.radius || 0).map(v => typeof v === 'number' ? v : 1e3)), r = Math.min(rad * dpr, b.w / 2, b.h / 2), mid = wide >> 1, last = wide + (gap > 0 ? Math.min(4, gap - 1) : 4), KS = ['left', 'top', 'right', 'bottom'];
  // the pixels across the ring, from four outside its outer edge (t = 0) to four inside its inner one, at several places of each side
  const across = (img, q) => KS.map(k => { const h = k === 'left' || k === 'right', far = k === 'right' || k === 'bottom', len = h ? q.h : q.w;
    return (r > 0.4 * len ? [0.47, 0.485, 0.5, 0.515, 0.53] : r > 0.25 * len ? [0.42, 0.46, 0.5, 0.54, 0.58] : [0.28, 0.32, 0.36, 0.5, 0.64, 0.68, 0.72]).map(f => { const l = [], along = Math.floor(len * f);
      for (let t = -4; t < last; t++) { const x = h ? (far ? q.x + q.w - 1 + out - t : q.x - out + t) : q.x + along, y = h ? q.y + along : far ? q.y + q.h - 1 + out - t : q.y - out + t; l.push(inside(img, x, y) ? at(img, x, y) : null); }
      return l; }); });
  const lw = across(W, b), ln = across(N, bn), best = l => l.flat().map(q => q[4 + mid]).filter(Boolean).sort((p, q) => steps(p, want.rgb) - steps(q, want.rgb))[0], cw = best(lw), cn = best(ln);
  if (!cw || steps(cw, want.rgb) > (mix ? 24 : 1)) return none('REVIEW', 'not measured', 'the web picture does not show it where the spec sheet has it: look at it yourself');
  if (!cn || steps(cn, want.rgb) > 60) return none('FAIL', 'nothing like it there');
  // one line: how much of each pixel the ring covers, against the ground on that side of it; from its middle to both ends
  const line = (l, c) => { const other = i => l[i] && steps(l[i], c) >= 8 ? l[i] : null, find = is => is.map(other).find(Boolean), go = find([1, 0, 2, 3]), gi = find([wide + 6, wide + 7, wide + 5, wide + 4]); if (!go && !gi) return null;
    const cov = i => { if (!l[i]) return 0; const g = i < 4 + mid ? go || gi : gi || go, v = Math.max(0, 1 - steps(l[i], c) / steps(g, c)); return v < 0.12 ? 0 : v; }; if (cov(4 + mid) < 0.5) return null;
    let a = mid, z = mid, soft = 0; for (let i = 3 + mid; i >= 0 && cov(i); i--) { a -= cov(i); soft += Math.min(cov(i), 1 - cov(i)); } for (let i = 4 + mid; i < l.length && cov(i); i++) { z += cov(i); soft += Math.min(cov(i), 1 - cov(i)); }
    return { a, z, soft }; };
  const med = v => v.sort((p, q) => p - q)[v.length >> 1], sum = (l, c) => l.map(s => { const m = s.map(q => line(q, c)).filter(Boolean); return m.length < 3 ? null : { a: med(m.map(v => v.a)), z: med(m.map(v => v.z)), soft: med(m.map(v => v.soft)) }; }), p = sum(lw, cw), q = sum(ln, cn);
  const seen = [0, 1, 2, 3].filter(i => p[i]); if (seen.length < 4) return none('REVIEW', 'not measured', 'the web picture does not show all four sides of it: look at it yourself');
  const lost = seen.filter(i => !q[i]); if (lost.length) return none('FAIL', 'nothing at the ' + lost.map(i => KS[i]).join(', '));
  const off = i => moved[KS[i]] || 0, most = f => seen.reduce((m, i) => Math.max(m, Math.abs(f(i))), 0), thick = v => v.z - v.a, list = f => seen.map(i => f1(f(i))).join(' ');
  const dt = most(i => thick(q[i]) - thick(p[i])), dp = most(i => ((q[i].a + q[i].z) - (p[i].a + p[i].z)) / 2 - off(i)), ds = most(i => q[i].soft - p[i].soft), dc = steps(cw, cn);
  const n = Math.ceil(Math.max(0, r + out) * 0.6) + wide + 4, corners = [[0, 0], [1, 0], [1, 1], [0, 1]].map(([x, y]) => { const spot = v => ({ x: x ? v.x + v.w + out - n + 2 : v.x - out - 2, y: y ? v.y + v.h + out - n + 2 : v.y - out - 2, w: n, h: n }), m = lay(W, N, spot(b), spot(bn), 0.5); return m.missing === 'web' && steps(at(W, Math.max(0, spot(b).x), Math.max(0, spot(b).y)), cw) >= 8 ? { cut: true, drawn: beyond(W, N, spot(b), spot(bn)) } : m; });
  // where the web shows nothing at all, the round corners of a card have cut the ring's off: then the native side must show nothing either
  const cut = corners.filter(m => m.cut).length, drawn = Math.max(...corners.map(m => m.drawn || 0)), rest = corners.filter(m => !m.cut).map(m => m.missing ? NaN : m.rest), blind = rest.some(Number.isNaN), all = cut ? `${cut} of 4 cut off` : '';
  return [{ name: name + ' colour', ...graded(dc, mix ? TH.blendSteps : TH.colorSteps), web: hex(cw), native: hex(cn), delta: st(dc) },
    { name: name + ' thickness', ...graded(dt, TH.outlinePx), web: list(i => thick(p[i])) + ' px', native: list(i => thick(q[i])) + ' px', delta: f1(dt) + ' px' },
    { name: name + ' place', ...graded(dp, TH.outlinePx), web: '', native: 'inwards by ' + list(i => ((q[i].a + q[i].z) - (p[i].a + p[i].z)) / 2 - off(i)) + ' px', delta: f1(dp) + ' px' },
    { name: name + ' sharpness', ...graded(ds, TH.outlineSoftPx), web: list(i => p[i].soft), native: list(i => q[i].soft) + ' px half covered', delta: f2(ds) + ' px', note: ds > TH.outlineSoftPx.pass ? 'its distance or width is not in whole pixels' : '' },
    drawn ? { name: name + ' corners', verdict: 'FAIL', web: all, native: `${drawn} px drawn there`, delta: '', note: 'the web shows no ring at this corner' } :
    !rest.length ? { name: name + ' corners', verdict: 'PASS', web: all, native: all, delta: '' } :
    blind ? { name: name + ' corners', verdict: 'REVIEW', web: '', native: 'not measured', delta: '', note: 'look at them yourself', blind: true } : { name: name + ' corners', ...graded(Math.max(...rest), TH.cornerRest), web: all, native: rest.map(f2).join(' '), delta: f2(Math.max(...rest)) }];
}
/** The shadow of a box. around: the box of the parent, whose ground the shadow falls on (null: the picture). */
function checkShadow(W, N, node, px, dpr, name, room, around) {
  const outer = (node.shadow || []).filter(s => !s.inset); if (!outer.length) return [];
  const b = px(node.box), g = around ? px(around) : { x: 0, y: 0, w: W.w, h: W.h }, bn = { ...b }, root = !around; if (root) { bn.w += N.w - W.w; bn.h += N.h - W.h; }
  const reach = { left: 0, top: 0, right: 0, bottom: 0 }; for (const s of outer) { const e = 1.5 * s.blur + s.spread; for (const [k, v] of [['left', e - s.x], ['right', e + s.x], ['top', e - s.y], ['bottom', e + s.y]]) reach[k] = Math.max(reach[k], Math.floor(v * dpr)); }
  const limit = ground(b, g), r = Math.min(node.box.h, node.box.w) / 2 * dpr, moved = root ? {} : null;
  const ring = node.outline && ringOf(node.outline, dpr), out = ring && ring.gap > 0 ? Math.max(1, ring.gap - 2) : 5;          // only the ground between the box and its ring
  if (root) for (const k of ['left', 'top', 'right', 'bottom']) { const p = side(W, b, k, null, null, r, out), q = side(N, bn, k, null, null, r, out); moved[k] = p && q ? Math.max(-2, Math.min(2, q.pos - p.pos)) : 0; }
  const m = measureShadow(W, N, b, bn, reach, limit, moved, ring), l = Object.entries(m); if (!l.length) return [{ name: name + ' shadow', verdict: 'REVIEW', web: '', native: 'not measured', delta: '', note: 'no room around it: look at it yourself', blind: true }];
  const dark = Math.max(...l.map(([, v]) => v.dark)), d = Math.max(...l.map(([, v]) => Math.abs(v.max)));
  return [{ name: name + ' shadow', ...graded(d, { pass: TH.shadowSteps.pass, review: TH.shadowSteps.pass + TH.shadowSteps.reviewShare * dark }), web: `${f1(dark)} steps at its darkest`, native: l.map(([k, v]) => `${k} ${f1(v.max)}`).join(' ') + ' steps', delta: f1(d) + ' steps' }];
}

/* ---------- structure ---------- */
/** A channel after a small (1-2-1) blur, and the least and greatest value among each pixel and its eight neighbours. */
function channel(img, c, w, h) {
  const v = new Float32Array(w * h), t = new Float32Array(w * h), d = img.data;
  for (let y = 0; y < h; y++) { const o = y * img.w * 4 + c, r = y * w; for (let x = 0; x < w; x++) t[r + x] = (d[o + (x ? x - 1 : 0) * 4] + 2 * d[o + x * 4] + d[o + (x < w - 1 ? x + 1 : x) * 4]) / 4; }
  for (let y = 0; y < h; y++) { const r = y * w, u = y ? r - w : r, l = y < h - 1 ? r + w : r; for (let x = 0; x < w; x++) v[r + x] = (t[u + x] + 2 * t[r + x] + t[l + x]) / 4; }
  return v;
}
function range(v, w, h, top) {
  const t = new Float32Array(w * h), o = new Float32Array(w * h), s = top ? 1 : -1;          // the least is the greatest of the negated
  for (let y = 0; y < h; y++) { const r = y * w, end = r + w - 1; let before = v[r] * s, here = before; for (let i = r; i <= end; i++) { const next = i < end ? v[i + 1] * s : here; let m = before > here ? before : here; if (next > m) m = next; t[i] = m; before = here; here = next; } }
  for (let y = 0; y < h; y++) { const r = y * w, u = y ? r - w : r, l = y < h - 1 ? r + w : r; for (let x = 0; x < w; x++) { const p = t[u + x], q = t[l + x]; let m = t[r + x]; if (p > m) m = p; if (q > m) m = q; o[r + x] = m * s; } }
  return o;
}
/** The first w × h values of a picture that is `from` wide. */
const cutTo = (v, from, w, h) => { if (from === w) return v; const o = new Float32Array(w * h); for (let y = 0; y < h; y++) o.set(v.subarray(y * from, y * from + w), y * w); return o; };
/** Marks the pixels of either picture whose value lies outside what the other has within 1 px. */
function structure(W, N) {
  const w = Math.min(W.w, N.w), h = Math.min(W.h, N.h), bad = new Uint8Array(w * h), busy = new Uint8Array(w * h);
  for (let c = 0; c < 3; c++) {
    // each from its whole picture: where one is a pixel longer, that pixel is the neighbour of the other's last one
    const wide = img => { const v = channel(img, c, img.w, img.h), l = range(v, img.w, img.h, false), t = range(v, img.w, img.h, true); return [v, l, t, range(l, img.w, img.h, false), range(t, img.w, img.h, true)].map(q => cutTo(q, img.w, w, h)); };
    const [a, al, ah, al2, ah2] = wide(W), [b, bl, bh, bl2, bh2] = wide(N);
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
/** The shadow of a box along the four normals: on each side the mean colour at every distance from the edge, over the middle
 *  of the side, in both pictures; the largest difference of a channel in steps. limit: how far the ground around it reaches.
 *  ring: a focus ring in the shadow, left out with 2 px on either side of it: it has checks of its own. */
function measureShadow(W, N, b, bn, reach, limit, moved, ring) {
  const out = {}, free = i => !ring || ring.out <= 0 || i + 2 <= ring.gap - 2 || i + 2 > ring.out + 2;          // entry i of a profile lies i + 2 px outside the box
  for (const [k, sx, sy] of [['left', -1, 0], ['top', 0, -1], ['right', 1, 0], ['bottom', 0, 1]]) {
    const n = Math.min(reach[k], limit[k]); if (n < 3) continue;
    const prof = (img, q) => { const len = sx ? q.h : q.w, from = Math.floor(len * .4), to = Math.ceil(len * .6), v = [];
      for (let i = 1; i < n; i++) { const s = [0, 0, 0]; for (let j = from; j < to; j++) { const p = at(img, sx ? (sx < 0 ? q.x - 1 - i : q.x + q.w + i) : q.x + j, sx ? q.y + j : (sy < 0 ? q.y - 1 - i : q.y + q.h + i)); for (let c = 0; c < 3; c++) s[c] += p[c] / (to - from); } v.push(s); }
      return v; };
    // the native profile is read from where its own edge is: measured on a piece that lies free (moved); inside a small ground,
    // like a switch's, there is no room to measure it, and the best fit within a pixel is taken
    const p = prof(W, b), raw = prof(N, bn), from = t => p.map((_, i) => { const x = Math.max(0, Math.min(raw.length - 1, i + t)), i0 = Math.floor(x), f = x - i0, i1 = Math.min(raw.length - 1, i0 + 1); return raw[i0].map((v, c) => v * (1 - f) + raw[i1][c] * f); });
    const off = q => p.reduce((s, v, i) => i && free(i) ? s + steps(v, q[i]) ** 2 : s, 0), q = moved ? from(-(moved[k] || 0)) : [-1, -.75, -.5, -.25, 0, .25, .5, .75, 1].map(from).sort((u, v) => off(u) - off(v))[0];
    const dark = Math.max(...p.map((v, i) => free(i) ? steps(v, p[p.length - 1]) : 0));
    // a mean over a few pixels: single steps are the rounding of a slow gradient
    const wide = Math.max(1, Math.min(5, p.length >> 1)), D = p.map((v, i) => [0, 1, 2].map(c => q[i][c] - v[c])), mean = i => [0, 1, 2].map(c => { let s = 0; for (let j = 0; j < wide; j++) s += D[i + j][c]; return s / wide; });
    let m = 0, sum = 0, seen = 0; for (let i = 1; i + wide <= p.length; i++) { if (![...Array(wide).keys()].every(j => free(i + j))) continue; seen++; const d = mean(i).sort((x, y) => Math.abs(y) - Math.abs(x))[0]; if (Math.abs(d) > Math.abs(m)) m = d; sum += d; }
    if (seen) out[k] = { max: m, mean: sum / p.length, dark, n };
  }
  return out;
}
/** The largest difference around the element (its shadow), after a 5 × 5 mean; 3 px next to the element are its own edge.
 *  rings: [box, radius, ring] of the outlines in the picture. They have checks of their own, so their pixels, and 2 px on
 *  either side for one that is a little off, count for nothing here; the mean is taken over what is left. */
function around(W, N, el, rings = []) {
  if (rings.length) return aroundRings(W, N, el, rings);
  const w = Math.min(W.w, N.w), h = Math.min(W.h, N.h), near = (x, y) => x >= el.x - 5 && y >= el.y - 5 && x < el.x + el.w + 5 && y < el.y + el.h + 5; let m = 0, where = null, n = 0;
  for (let y = 2; y < h - 2; y++) for (let x = 2; x < w - 2; x++) { if (near(x, y)) continue; n++;
    for (let c = 0; c < 3; c++) { let s = 0; for (let j = -2; j <= 2; j++) for (let i = -2; i <= 2; i++) s += W.data[((y + j) * W.w + x + i) * 4 + c] - N.data[((y + j) * N.w + x + i) * 4 + c]; s = Math.abs(s) / 25; if (s > m) { m = s; where = [x, y]; } } }
  return { m: n ? m : NaN, where };
}
/** The same with rings. The room kept around a ring ends 2 or 3 px behind it, so here a mean reaches to the very edge of the picture. */
function aroundRings(W, N, el, rings) {
  const w = Math.min(W.w, N.w), h = Math.min(W.h, N.h), use = new Uint8Array(w * h).fill(1); let m = 0, where = null, n = 0;
  for (const [b, r, g] of rings) for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    // how far outside the box, 1 = the pixel next to it; the corners of the ring go round those of the box
    const p = Math.max(b.x + r - x, x - (b.x + b.w - 1 - r)), q = Math.max(b.y + r - y, y - (b.y + b.h - 1 - r)), d = r >= 1 && p > 0 && q > 0 ? Math.hypot(p, q) - r : Math.max(p, q) - r;
    if (d > g.gap - 2 && d < g.out + 3) use[y * w + x] = 0;
  }
  const near = (x, y) => x >= el.x - 3 && y >= el.y - 3 && x < el.x + el.w + 3 && y < el.y + el.h + 3;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) if (near(x, y)) use[y * w + x] = 0;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { if (!use[y * w + x]) continue; const s = [0, 0, 0]; let k = 0;
    for (let j = Math.max(0, y - 2); j <= Math.min(h - 1, y + 2); j++) for (let i = Math.max(0, x - 2); i <= Math.min(w - 1, x + 2); i++) if (use[j * w + i]) { k++; for (let c = 0; c < 3; c++) s[c] += W.data[(j * W.w + i) * 4 + c] - N.data[(j * N.w + i) * 4 + c]; }
    if (k < 5) continue; n++; const v = Math.max(...s.map(Math.abs)) / k; if (v > m) { m = v; where = [x, y]; } }
  return { m: n ? m : NaN, where };
}

function compare(W, N, sheet) {
  const dpr = sheet ? sheet.picture.perDp : 2.625, checks = [];
  const add = l => checks.push(...[].concat(l)), dw = N.w - W.w, dh = N.h - W.h, dm = Math.max(Math.abs(dw), Math.abs(dh));
  add({ name: 'size', ...graded(dm, TH.sizePx), web: `${W.w} × ${W.h} px`, native: `${N.w} × ${N.h} px`, delta: `${dw} × ${dh} px (${f1(dw / dpr)} × ${f1(dh / dpr)} dp)` });
  let clear = 0; for (let i = 3; i < N.data.length; i += 4) if (N.data[i] !== 255) clear++;
  if (clear) add({ name: 'background', verdict: 'FAIL', web: 'opaque', native: clear + ' px see-through', delta: '', note: 'the preview must paint the colour that lies behind the piece' });
  const st = structure(W, N), rings = [];
  if (dm <= TH.sizePx.review) {          // of different size: the places in the two pictures do not correspond, more numbers would only mislead
    const room = (sheet && sheet.picture.bleedPx) || { left: 0, top: 0, right: 0, bottom: 0 }, el = { x: room.left, y: room.top, w: Math.min(W.w, N.w) - room.left - room.right, h: Math.min(W.h, N.h) - room.top - room.bottom };
    const where = ([x, y]) => `${f1((x - room.left) / dpr)}, ${f1((y - room.top) / dpr)} dp`, around0 = Object.values(room).some(Boolean);
    if (!sheet) add(checkFills(W, N, el));
    else {
      const px = b => pixelsOf(b, sheet.origin, dpr);
      const declared = new Set([sheet.behind, ...(sheet.coloursLeft || []).filter(c => !/ @/.test(c))]), inks = [], names = new Map(); const centres = new Map(); let blended = false, found = 0;
      const named = s => { const n = (names.get(s) || 0) + 1; names.set(s, n); return n > 1 ? `${s} (${n})` : s; };          // three tiles in a card are three names in the report
      const nodes = []; (function walk(n, parent, blend) {
        const b = blend || (n.opacity !== undefined && n.opacity < 1); nodes.push([n, parent, b]); if (b || n.filter) blended = true;
        for (const c of [n.svg && !n.manyColours && n.color, n.font && n.text && n.font.color, ...(n.text || []).map(t => t.color)]) { const v = parse(c); if (v) inks.push(v.rgb); }
        for (const c of [n.background, ...(n.border ? [].concat(typeof n.border.color === 'string' ? n.border.color : Object.values(n.border.color)) : [])]) if (c && c !== 'none') { if (/ @/.test(c)) blended = true; else if (!b && !n.filter && parse(c)) declared.add(c); }
        for (const c of [n.color, n.font && n.font.color]) if (/ @/.test(c || '')) blended = true;
        for (const k of n.children || []) walk(k, n, b);
      })(sheet.spec, null, false);
      // outside the rounded corners of a piece with a shadow there is shadow, not fill
      const R = around0 && typeof sheet.spec.radius === 'number' ? Math.min(sheet.spec.radius * dpr, el.w / 2, el.h / 2) : 0, corner = R ? (x, y) => { const cx = Math.max(R - x, x - (el.w - R), 0), cy = Math.max(R - y, y - (el.h - R), 0); return cx * cx + cy * cy > (R - 2) ** 2; } : null;
      add(checkFills(W, N, el, declared, blended, corner, inks, !!sheet.leftToThePicture));
      if (sheet.leftToThePicture || sheet.cutOff) add([...checkLeft(W, N, (sheet.coloursLeft || []).filter(c => !/ @/.test(c))), ...checkCalm(W, N, where)]);
      for (const [n, parent, blend] of nodes) {
        if (n.svg) { add(checkIcon(W, N, n, px, blend, named('icon'), where)); found++; continue; }
        if ((n.backgroundImage || n.image) && n.box) { add(checkIcon(W, N, n, px, blend, named('picture ' + n.el), where)); found++; }          // lines drawn by a CSS gradient, a thumbnail
        const drawn = n.background || n.border || n.shadow;
        if (drawn && !n.box) { add({ name: named('box ' + n.el), verdict: 'REVIEW', web: '', native: 'not measured', delta: '', note: 'the spec sheet cannot say where it is: look at it yourself', blind: true }); continue; }
        if (drawn) { const name = named('box ' + n.el); if (n.background || n.border) add(checkBox(W, N, n, px, dpr, blend, name, room, parent && (parent.background || parent.border) ? parent : null, centres)); if (n === sheet.spec ? around0 : true) add(checkShadow(W, N, n, px, dpr, name, room, parent && parent.box)); found++; }
        // a ring inside its box covers the box's own edge: there is nothing to hold it against then
        if (n.outline) { const g = ringOf(n.outline, dpr), b = px(n.box); if (g.out > 0) rings.push([b, Math.min(Math.max(...[].concat(n.radius || 0).map(v => typeof v === 'number' ? v : 1e3)) * dpr, b.w / 2, b.h / 2), g]);
          add(checkOutline(W, N, n, px, dpr, blend, named('outline ' + n.el), room, n.outline.offset > 0 ? centres.get(n.box) : undefined)); found++; }
        for (const t of n.text || []) { const l = checkText(W, N, t, px, dpr, n.font.color, blend, where), base = l.length ? l[0].name.replace(/ colour$/, '') : '', u = named(base); add(u === base ? l : l.map(c => ({ ...c, name: c.name.replace(base, u) }))); found++; }
      }
      if (!found) add({ name: 'spec sheet', verdict: 'FAIL', web: 'nothing to compare in it', native: '', delta: '', note: 'capture again' });
    }
    if (sheet && !around0 && sheet.spec.radius && sheet.spec.background) {          // the four corners show what lies behind it
      const p = at(W, 0, 0), q = [at(N, 0, 0), at(N, N.w - 1, 0), at(N, N.w - 1, N.h - 1), at(N, 0, N.h - 1)].sort((u, v) => steps(v, p) - steps(u, p))[0], d = steps(p, q);
      if (hex(p) === sheet.behind) add({ name: 'behind', ...graded(d, TH.colorSteps), web: hex(p), native: hex(q), delta: st0(d), note: d && hex(q) === '#FAFAFA' ? 'the render tool paints this where the preview paints nothing' : '' });
    }
    if (around0) {
      const ring = img => { const m = new Map(); for (let x = 0; x < img.w; x++) for (const y of [0, img.h - 1]) { const k = key(img.data, (y * img.w + x) * 4); m.set(k, (m.get(k) || 0) + 1); } return unkey([...m].sort((p, q) => q[1] - p[1])[0][0]); }, p = ring(W), q = ring(N), d = steps(p, q);
      add({ name: 'behind', ...graded(d, TH.colorSteps), web: hex(p), native: hex(q), delta: st0(d), note: d && hex(q) === '#FAFAFA' ? 'the render tool paints this where the preview paints nothing' : '' });
      const a = around(W, N, el, rings); add({ name: 'surroundings', ...graded(a.m, TH.aroundSteps), web: '', native: '', delta: f1(a.m) + ' steps', note: a.where ? 'the largest at ' + where(a.where) : '' });
    }
    add({ name: 'structure', ...graded(st.share, TH.structurePct), web: '', native: '', delta: f1(st.share) + ' % unmatched' });
    add({ name: 'largest lump', ...graded(st.lump.n, TH.lumpPx), web: '', native: '', delta: st.lump.n + ' px', note: st.lump.n ? `at ${where([st.lump.x, st.lump.y])}, ${f1(st.lump.w / dpr)} × ${f1(st.lump.h / dpr)} dp` : '' });
  }
  const verdict = worst(checks.map(c => c.verdict));
  // one number for sorting and for progress ("how close"), never for the verdict
  const score = dm > TH.sizePx.review ? 0 : Math.max(0, Math.round(100 - st.share * 2 - 10 * checks.filter(c => c.verdict === 'FAIL').length - 3 * checks.filter(c => c.verdict === 'REVIEW').length));
  return { verdict, score, checks, structure: st };
}

module.exports = { compare, worst, grade, flats, structure, corner, RANK, measureText, measureIcon, measureShadow, inkOf, steps, pixelsOf };
