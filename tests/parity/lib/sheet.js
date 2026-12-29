'use strict';
/* The functions that run INSIDE the page (sent there by capture.js, so they may use nothing from outside themselves). */

/** Moves something away from the edge of the screen, so that all of a shadow is on the picture; the piece itself must not change. */
function moveAside(root, move) {
  const e = document.querySelector(move.sel); if (!e) throw new Error('nothing to move at ' + move.sel);
  const r = root.getBoundingClientRect(), was = e.getAttribute('style'); Object.assign(e.style, move.style);
  const q = root.getBoundingClientRect(); if (Math.abs(q.width - r.width) > .02 || Math.abs(q.height - r.height) > .02) throw new Error('moving ' + move.sel + ' changed the size of the piece');
  (window.__moved = window.__moved || []).push([e, was]);
}

/** Makes the corners of a focus ring come out the same wherever the piece lies. Chromium paints a page in tiles, and a ring's
 *  corner pixels differ with the place where a tile happens to end: seven pictures of one button at nine places. So what has
 *  a ring outside its box gets a layer of its own. And a piece that has a ring itself is put on whole device pixels (by less than one),
 *  where the browser paints box and ring as large as Compose does. So is a piece whose target says `whole`: a browser paints a box
 *  from its rounded left edge to its rounded right edge, so a cover of 260.48 px is 260 or 261 px wide by the part of a pixel it
 *  begins at; on a whole pixel it has its width rounded, which is what Compose makes of it. `top` (`wholeTop`): only its upper edge.
 *  `cut`: no layer for a ring in a row that cuts it off. The layer would be cut at a pixel of its own, one beside the row's. `noLayer`: nor
 *  for one in a piece that lies on a part of a pixel, with things after it: the layer, and those things with it, would be put on whole pixels.
 *  capture.js undoes all of this. */
function settleRings(root, { whole, top, cut, noLayer }) {
  const D = devicePixelRatio, moved = window.__moved = window.__moved || [], ring = e => { const c = getComputedStyle(e); return c.outlineStyle !== 'none' && parseFloat(c.outlineWidth) ? parseFloat(c.outlineOffset) : null; };
  for (const el of [root, ...root.querySelectorAll('*')]) {
    const offset = ring(el); if ((offset === null || (offset < 0 && el !== root)) && !((whole || top) && el === root)) continue;
    moved.push([el, el.getAttribute('style')]); const r = el.getBoundingClientRect();
    if (offset !== null && offset >= 0 && !((cut || noLayer) && el !== root)) el.style.willChange = 'transform';
    if (el !== root) continue;
    // what is moved: the piece, or the whole it is cut out of (`whole` names it), so that what lies beside the piece moves along and does not come to lie over its edge
    const e = typeof whole === 'string' ? document.querySelector(whole) : el; if (!e || !e.contains(el)) throw new Error('the piece is not inside ' + whole);
    if (e !== el) moved.push([e, e.getAttribute('style')]);
    if (getComputedStyle(e).position === 'static') e.style.position = 'relative';
    /* Half of the browser's own unit (a 64th of a device pixel) behind the pixel, never before it: the length is cut down to that unit,
       and from a hair before the pixel 115.5 px would be painted as 115, where Compose makes 116. No more than that: 260.48 px must
       stay 260 (with three hundredths behind the pixel they were 261). */
    const c = getComputedStyle(e), free = c.position === 'absolute' || c.position === 'fixed', was = ['left', 'right', 'top', 'bottom'].map(k => parseFloat(c[k]) || 0), to = v => (Math.round(v * D) + .008) / D - v, dx = top ? 0 : to(r.left), dy = to(r.top);
    // both ends of what is placed by its ends: neither may stretch it
    Object.assign(e.style, { left: was[0] + dx + 'px', right: free ? was[1] - dx + 'px' : 'auto', top: was[2] + dy + 'px', bottom: free ? was[3] - dy + 'px' : 'auto' });
    const q = el.getBoundingClientRect(), off = v => Math.abs(v * D - Math.round(v * D));
    if (Math.abs(q.width - r.width) > .02 || Math.abs(q.height - r.height) > .02) throw new Error('putting the piece on whole pixels changed its size');
    if ((!top && off(q.left) > .02) || off(q.top) > .02 || Math.abs(q.left - r.left) * D > .6 || Math.abs(q.top - r.top) * D > .6) throw new Error(`the piece does not go to a whole pixel: ${q.left * D}, ${q.top * D}`);
  }
}

/** The spec sheet of one element (a DOM node): geometry in CSS px (= dp) relative to the element, and the styles that differ from "nothing". */
function specSheet(root, screen = null) {          // screen: the target is one; the selectors of what lies over it, and of the boxes that are left to the picture
  const R = root.getBoundingClientRect();
  const r2 = v => Math.round(v * 100) / 100;
  const r4 = v => Math.round(v * 1e4) / 1e4;          // places and lengths: with two decimals an edge at 962.5 px is one at 962.49, and is looked for a pixel off
  const px = s => r2(parseFloat(s) || 0);
  const hex = n => Math.round(n).toString(16).padStart(2, '0').toUpperCase();
  const color = s => {
    let m = /^rgba?\(([^)]+)\)$/.exec(s), a;
    if (m) { a = m[1].split(/[ ,/]+/).map(Number); }
    else if ((m = /^color\(srgb ([^)]+)\)$/.exec(s))) { a = m[1].split(/[ /]+/).map(Number); a = [a[0] * 255, a[1] * 255, a[2] * 255, a[3]]; }
    else return s;
    const al = a[3] === undefined ? 1 : a[3];
    return al === 0 ? 'transparent' : '#' + hex(a[0]) + hex(a[1]) + hex(a[2]) + (al < 1 ? ' @' + r2(al) : '');          // "#0F6E7A @0.32": colour and alpha
  };
  const box = r => ({ x: r4(r.left - R.left), y: r4(r.top - R.top), w: r4(r.width), h: r4(r.height) });
  const sides = f => { const v = ['Top', 'Right', 'Bottom', 'Left'].map(f); return v.every(x => x === v[0]) ? v[0] : { top: v[0], right: v[1], bottom: v[2], left: v[3] }; };
  const shadows = s => s === 'none' ? null : s.split(/,(?![^(]*\))/).map(one => {
    const c = /(rgba?\([^)]*\)|color\([^)]*\))/.exec(one), n = one.replace(c ? c[0] : '', '').replace('inset', '').trim().split(/\s+/).map(px);
    return { x: n[0], y: n[1], blur: n[2], spread: n[3], color: color(c ? c[0] : ''), ...(/inset/.test(one) ? { inset: true } : {}) };
  });
  const font = (c, withColor) => ({ family: c.fontFamily.split(',')[0].replace(/"/g, ''), size: px(c.fontSize), weight: +c.fontWeight, lineHeight: c.lineHeight === 'normal' ? 'normal' : px(c.lineHeight),
    ...(c.letterSpacing !== 'normal' && px(c.letterSpacing) ? { letterSpacing: r2(parseFloat(c.letterSpacing) * 10) / 10, letterSpacingEm: Math.round(parseFloat(c.letterSpacing) / parseFloat(c.fontSize) * 1000) / 1000 } : {}),
    ...(c.fontStyle !== 'normal' ? { style: c.fontStyle } : {}), ...(c.fontVariantNumeric !== 'normal' ? { numeric: c.fontVariantNumeric } : {}), ...(withColor ? { color: color(c.color) } : {}) });
  function style(c) {
    const o = {};
    if (/flex/.test(c.display)) o.layout = { flex: /^column/.test(c.flexDirection) ? 'column' : 'row', align: c.alignItems, justify: c.justifyContent, gap: px(c.columnGap) || px(c.rowGap) || 0 };
    else if (/grid/.test(c.display)) o.layout = { grid: c.gridTemplateColumns, place: c.alignItems + ' ' + c.justifyItems, gap: px(c.rowGap) || 0 };
    if (c.position !== 'static') o.position = c.position;
    const pad = sides(k => px(c['padding' + k])), mar = sides(k => px(c['margin' + k]));
    if (pad) o.padding = pad; if (mar) o.margin = mar;
    const bw = k => c['border' + k + 'Style'] === 'none' ? 0 : r2(parseFloat(c['border' + k + 'Width']));
    if (['Top', 'Right', 'Bottom', 'Left'].some(bw)) {
      // used width: the browser cuts a border to whole device pixels, so "1px" of the CSS is 2 px here (0.76), not 2.625
      o.border = { width: sides(bw), devicePx: sides(k => Math.round(bw(k) * devicePixelRatio)), color: sides(k => bw(k) ? color(c['border' + k + 'Color']) : 'none') };
    }
    const cr = ['borderTopLeftRadius', 'borderTopRightRadius', 'borderBottomRightRadius', 'borderBottomLeftRadius'].map(k => /%/.test(c[k]) ? c[k] : px(c[k]));
    if (cr.some(Boolean)) o.radius = cr.every(x => x === cr[0]) ? cr[0] : cr;
    if (color(c.backgroundColor) !== 'transparent') o.background = color(c.backgroundColor);
    if (c.backgroundImage !== 'none') o.backgroundImage = { image: c.backgroundImage, position: c.backgroundPosition, size: c.backgroundSize };
    if (+c.opacity !== 1) o.opacity = r2(+c.opacity);
    const sh = shadows(c.boxShadow); if (sh) o.shadow = sh;
    if (c.transform !== 'none') o.transform = c.transform;
    if (c.filter !== 'none') o.filter = c.filter;
    if (c.outlineStyle !== 'none' && px(c.outlineWidth)) o.outline = { width: px(c.outlineWidth), color: color(c.outlineColor), offset: px(c.outlineOffset) };
    for (const k of ['minWidth', 'minHeight', 'maxWidth']) if (px(c[k]) && c[k] !== 'auto') o[k] = /%/.test(c[k]) ? c[k] : px(c[k]);
    return o;
  }
  const cv = document.createElement('canvas').getContext('2d');
  const clipOf = el => { let c = { left: -1e9, top: -1e9, right: 1e9, bottom: 1e9 };          // what the scrolling and clipping ancestors leave visible
    for (let e = el; e && e !== document.documentElement; e = e.parentElement) if (getComputedStyle(e).overflowX !== 'visible') { const b = e.getBoundingClientRect(); c = { left: Math.max(c.left, b.left), top: Math.max(c.top, b.top), right: Math.min(c.right, b.right), bottom: Math.min(c.bottom, b.bottom) }; }
    return c; };
  const cut = (r, c) => { const l = Math.max(r.left, c.left), t = Math.max(r.top, c.top); return { left: l, top: t, width: Math.max(0, Math.min(r.right, c.right) - l), height: Math.max(0, Math.min(r.bottom, c.bottom) - t) }; };
  /* the ink of a string with this font: how far the letters really reach, from the pen position and the baseline */
  function ink(s, c) {
    const D = devicePixelRatio;          // measured in device pixels, as the page is laid out: ascent and descent are rounded there
    cv.font = `${c.fontStyle} ${c.fontWeight} ${parseFloat(c.fontSize) * D}px ${c.fontFamily}`; cv.letterSpacing = c.letterSpacing === 'normal' ? '0px' : parseFloat(c.letterSpacing) * D + 'px';
    const m = cv.measureText(s), o = {}; for (const k of ['width', 'fontBoundingBoxAscent', 'fontBoundingBoxDescent', 'actualBoundingBoxLeft', 'actualBoundingBoxRight', 'actualBoundingBoxAscent', 'actualBoundingBoxDescent']) o[k] = m[k] / D;
    return o;
  }
  /* The letters of a line one by one, [letter, left, width], for judging each by itself. Where the line ends in "…", the
     letters behind it are not on the screen; what is (the dots and a letter cut off, if any) becomes one last cell. */
  function cells(chars, clip, more, c) {
    const dots = more || chars[chars.length - 1].right > clip.right + .05 ? ink('…', c).width : 0, shown = dots ? chars.filter(k => k.right <= clip.right - dots + .05) : chars;
    const g = shown.map(k => [k.ch, r4(k.left - R.left), r4(k.right - k.left)]);
    if (dots) { const from = shown.length ? shown[shown.length - 1].right : chars[0].left; g.push(['…', r4(from - R.left), r4(Math.min(clip.right, from + dots + 3) - from)]); }
    return g;
  }
  const textEls = [];
  function texts(el, c) {
    if (c.color === 'rgba(0, 0, 0, 0)') return [];          // nobody sees it: something is drawn in its place
    const out = [], clip = clipOf(el), clamp = c.webkitLineClamp !== 'none', dotted = c.textOverflow === 'ellipsis' || clamp;
    for (const t of el.childNodes) {
      if (t.nodeType !== 3 || !t.data.trim()) continue;
      const lines = [], rg = document.createRange();
      for (let i = 0; i < t.data.length; i++) {
        rg.setStart(t, i); rg.setEnd(t, i + 1);
        const r = [...rg.getClientRects()].find(q => q.width) || null; if (!r) continue;          // collapsed white space has no box
        const L = lines[lines.length - 1];
        const ch = { ch: t.data[i], left: r.left, right: r.right };
        if (L && Math.abs(L.top - r.top) < r.height / 2) { L.chars.push(ch); L.text += t.data[i]; L.left = Math.min(L.left, r.left); L.right = Math.max(L.right, r.right); }
        else lines.push({ chars: [ch], text: t.data[i], left: r.left, right: r.right, top: r.top, bottom: r.bottom });
      }
      const seen = lines.filter(L => L.top < clip.bottom - 1 && L.bottom > clip.top + 1 && L.left < clip.right);          // lines behind "…" have boxes too, below the visible part
      for (const L of seen) {
        const m = ink(L.text.trimEnd(), c), base = L.top + ((L.bottom - L.top) - (m.fontBoundingBoxAscent + m.fontBoundingBoxDescent)) / 2 + m.fontBoundingBoxAscent;
        // half a line at the edge of a scrolling part has no height and, by which half it is, no width that could be measured
        if (over && (base - m.actualBoundingBoxAscent < clip.top - .5 || base + m.actualBoundingBoxDescent > clip.bottom + .5)) { leftOut.push('a line cut by the edge'); continue; }
        out.push({ text: L.text, box: box({ left: L.left, top: L.top, width: L.right - L.left, height: L.bottom - L.top }), baseline: r4(base - R.top),
          ink: { x: r4(L.left - m.actualBoundingBoxLeft - R.left), y: r4(base - m.actualBoundingBoxAscent - R.top), w: r4(m.actualBoundingBoxLeft + m.actualBoundingBoxRight), h: r4(m.actualBoundingBoxAscent + m.actualBoundingBoxDescent) },
          visible: box(cut(L, clip)), glyphs: cells(L.chars, dotted ? clip : { right: 1e9 }, clamp && L === seen[seen.length - 1] && seen.length < lines.length, c) });
      }
    }
    return out;
  }
  function pseudo(el, which) {
    const c = getComputedStyle(el, which); if (c.content === 'none' || c.content === 'normal') return null;
    const o = { el: which, size: { w: px(c.width), h: px(c.height) }, ...style(c) };
    if (c.position === 'absolute') {          // its place: from the parent's padding box, then the transform (only a move is expected)
      const b = el.getBoundingClientRect(), pc = getComputedStyle(el), m = new DOMMatrix(c.transform === 'none' ? '' : c.transform); o.at = { left: px(c.left), top: px(c.top) };
      if (m.a === 1 && m.b === 0 && m.c === 0 && m.d === 1) o.box = box({ left: b.left + parseFloat(pc.borderLeftWidth) + parseFloat(c.left) + m.e, top: b.top + parseFloat(pc.borderTopWidth) + parseFloat(c.top) + m.f, width: parseFloat(c.width), height: parseFloat(c.height) });
    }
    return o;
  }
  /* A whole screen: what is cut by its edge or by a scrolling part, lies under something else (or in its shadow), stands askew or touches what does has no box
     of its own in the picture. It is left to the comparison of the pictures as a whole; its parts are asked one by one. */
  const over = screen && screen.over, lids = (over || []).flatMap(s => [...document.querySelectorAll(s)]).map(e => [e, e.getBoundingClientRect(), /dlg-back/.test(e.className) ? 1e4 : 26]).filter(([, r]) => r.width);
  const leftOut = [], leftColours = new Set(), turned = e => !!new DOMMatrix(getComputedStyle(e).transform === 'none' ? '' : getComputedStyle(e).transform).b;
  const askew = over ? [...root.querySelectorAll('*')].filter(turned).map(e => [e, e.getBoundingClientRect()]) : [];          // they lie over their neighbours, or under them
  const inSight = (el, b) => { if (screen.asPicture.some(s => el.matches(s))) return false;
     const v = el.parentElement ? clipOf(el.parentElement) : R, l = Math.max(R.left, v.left), t = Math.max(R.top, v.top), r = Math.min(R.right, v.right), d = Math.min(R.bottom, v.bottom);
    if (b.left < l - .5 || b.top < t - .5 || b.right > r + .5 || b.bottom > d + .5) return false;
    // two things over the page that stand beside each other, as the two floating buttons do, hide nothing of each other: only the shadow under them mixes
    const floats = over.some(s => el.closest(s));
    if (lids.some(([e, q, near]) => { const room = floats && near < 1e4 ? 0 : near; return !e.contains(el) && !el.contains(e) && b.left < q.right + room && b.right > q.left - room && b.top < q.bottom + room && b.bottom > q.top - room; })) return false;
    if (askew.some(([e, q]) => (e === el || !el.contains(e)) && b.left < q.right && b.right > q.left && b.top < q.bottom && b.bottom > q.top)) return false;
    return true; };
  function node(el, isRoot) {
    const c = getComputedStyle(el), b = el.getBoundingClientRect();
    if (c.display === 'none' || c.visibility === 'hidden' || (!isRoot && (b.width <= 1 || b.height <= 1))) return null;          // 1 px: text for screen readers only
    if (over && !isRoot && !inSight(el, b)) {
      const kids = [...el.children].map(k => node(k, false)).filter(Boolean); leftOut.push(el.tagName.toLowerCase() + [...el.classList].map(x => '.' + x).join(''));
      // it has no box to be measured, but its colours are known: they must be in both pictures all the same
      const own = style(c); for (const k of [own.background, ...(own.border ? [].concat(typeof own.border.color === 'string' ? own.border.color : Object.values(own.border.color)) : [])]) if (k && k !== 'none' && own.opacity === undefined) leftColours.add(k);
      return kids.length ? { el: el.tagName.toLowerCase(), box: box(b), children: kids } : null;
    }
    const o = { el: el.tagName.toLowerCase() + (el.id ? '#' + el.id : '') + [...el.classList].map(x => '.' + x).join(''), box: box(b), ...style(c) };
    // the page shows through the shadow of what lies over it: lines of it in the profile are no steps of a shadow, which the piece's own target measures on a flat ground
    if (over && o.shadow && over.some(s => el.closest(s))) { delete o.shadow; o.onThePage = true; leftOut.push(o.el + ' (its shadow)'); }
    if (el.tagName.toLowerCase() === 'svg') {
      o.color = color(c.color); o.svg = el.outerHTML.replace(/\s(class|aria-hidden|id|style)="[^"]*"/g, '');
      if ([...el.querySelectorAll('*'), el].some(e => ['fill', 'stroke'].some(k => { const v = e.getAttribute(k); return v && !/^(none|currentColor)$/.test(v); }))) o.manyColours = true;          // a flag, a logo: no single ink
      return o; }          // the drawing itself: the icon is rebuilt from it
    if (el.tagName === 'IMG') { o.image = { fit: c.objectFit, position: c.objectPosition }; return o; }
    const tx = texts(el, c);
    if (tx.length) { o.font = font(c, true); o.text = tx; if (c.textAlign !== 'start') o.textAlign = c.textAlign; if (c.whiteSpace !== 'normal') o.whiteSpace = c.whiteSpace; if (c.textOverflow === 'ellipsis') o.ellipsis = true;
      if (c.webkitLineClamp !== 'none') o.maxLines = +c.webkitLineClamp; textEls.push(el); }
    if (el.tagName === 'INPUT') {
      const ph = getComputedStyle(el, '::placeholder'), empty = !el.value;
      o.font = font(c, true); o.input = { value: el.value, placeholder: el.placeholder, placeholderColor: color(ph.color) };
      // the letters are in the browser's own shadow tree, out of reach of a Range: the line is centred in the field
      const s = el.value || el.placeholder, m = ink(s, c), h = m.fontBoundingBoxAscent + m.fontBoundingBoxDescent, l = b.left + parseFloat(c.borderLeftWidth) + parseFloat(c.paddingLeft), room = b.right - parseFloat(c.borderRightWidth) - parseFloat(c.paddingRight) - l;
      const top = b.top + (b.height - h) / 2, w = Math.min(m.width, room);
      if (s) {
        const base = top + m.fontBoundingBoxAscent, chars = [...s].map((ch, i) => ({ ch, left: l + ink(s.slice(0, i), c).width, right: l + ink(s.slice(0, i + 1), c).width }));
        o.text = [{ text: s, box: box({ left: l, top, width: m.width, height: h }), baseline: r4(base - R.top), ink: { x: r4(l - m.actualBoundingBoxLeft - R.left), y: r4(base - m.actualBoundingBoxAscent - R.top), w: r4(m.actualBoundingBoxLeft + m.actualBoundingBoxRight), h: r4(m.actualBoundingBoxAscent + m.actualBoundingBoxDescent) },
          visible: box({ left: l, top, width: w, height: h }), color: empty ? color(ph.color) : color(c.color), glyphs: cells(chars, { right: c.textOverflow === 'ellipsis' ? l + room : 1e9 }, false, c) }]; textEls.push(el);
      }
    }
    const kids = [pseudo(el, '::before'), ...[...el.children].map(k => node(k, false)), pseudo(el, '::after')].filter(Boolean);
    if (kids.length) o.children = kids;
    return o;
  }
  const tree = node(root, true);
  window.__parityText = textEls;          // capture.js asks the browser which font files really drew these
  // the colour behind the piece: the backgrounds of its ancestors laid over each other, down to the first opaque one (a dialog's scrim is not)
  const stack = []; for (let e = root.parentElement; e; e = e.parentElement) { const m = getComputedStyle(e).backgroundColor.match(/[\d.]+/g).map(Number), al = m.length > 3 ? m[3] : 1; if (al) stack.push([m, al]); if (al === 1) break; }
  let under = [255, 255, 255]; for (const [m, al] of stack.reverse()) under = under.map((v, i) => v + (m[i] - v) * al);
  // how far the shadows reach: a CSS blur of B is a Gaussian with sigma B / 2, gone after three sigmas
  const reach = { left: 0, top: 0, right: 0, bottom: 0 };
  for (const s of tree.shadow || []) if (!s.inset) { const e = 1.5 * s.blur + s.spread; for (const [k, v] of [['left', e - s.x], ['right', e + s.x], ['top', e - s.y], ['bottom', e + s.y]]) reach[k] = Math.max(reach[k], Math.ceil(v)); }
  // and a ring around a part: its distance and its width beyond the piece, and one more for the ground outside it (the places are rounded: 4.00005 is 4)
  (function walk(n) { if (n.outline && n.box) { const e = n.outline.offset + n.outline.width, b = n.box; for (const [k, v] of [['left', e - b.x], ['top', e - b.y], ['right', b.x + b.w + e - R.width], ['bottom', b.y + b.h + e - R.height]]) if (v > 0.1) reach[k] = Math.max(reach[k], Math.ceil(v - .01) + 1); } for (const k of n.children || []) walk(k); })(tree);
  return { behind: '#' + under.map(hex).join(''), reach, rect: { x: R.left, y: R.top, w: R.width, h: R.height }, root: tree, leftOut, leftColours: [...leftColours] };
}

module.exports = { moveAside, settleRings, specSheet };
