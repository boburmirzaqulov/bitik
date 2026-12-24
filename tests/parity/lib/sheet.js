'use strict';
/* The two functions that run INSIDE the page (sent there by capture.js, so they may use nothing from outside themselves). */

/** Text as large as Compose makes it when the phone's font size is `percent` % (100 or 130): only font sizes change, boxes
 *  given in px stay. Large text grows less than small text there: the table is the one of Compose (and Android 14) for 1.3,
 *  sp -> dp, with straight lines between the points. A plain × 1.3 would make every size above 14 sp differ from the native one.
 *  Note: the shipped app pins its WebView to 100 %, so this shows what the layout does with larger text, not what users see
 *  today. The tests' own `body.style.zoom` enlarges everything, boxes too, which is a different thing. */
function setTextSize(percent) {
  const SP = [0, 8, 10, 12, 14, 18, 20, 24, 30, 100], DP = [0, 10.4, 13, 15.6, 18.8, 21.6, 23.6, 26.4, 30, 100];
  if (percent !== 100 && percent !== 130) throw new Error('no text size table for ' + percent + ' %');
  const grown = v => { const i = Math.max(1, SP.findIndex(s => s >= v)); return DP[i - 1] + (v - SP[i - 1]) / (SP[i] - SP[i - 1]) * (DP[i] - DP[i - 1]); };
  const all = [...document.body.querySelectorAll('*')].filter(e => !e.closest('svg') || e.tagName === 'svg');
  for (const e of all) if (e.__fs !== undefined) { e.style.fontSize = e.__fs; delete e.__fs; }
  if (percent === 100) return;
  const sizes = all.map(e => parseFloat(getComputedStyle(e).fontSize));          // read everything before the first change: sizes inherit
  all.forEach((e, i) => { e.__fs = e.style.fontSize; e.style.setProperty('font-size', grown(sizes[i]) + 'px', 'important'); });
}

/** The spec sheet of one element: geometry in CSS px (= dp) relative to the element, and the styles that differ from "nothing". */
function specSheet(sel) {
  const root = document.querySelector(sel), R = root.getBoundingClientRect();
  const r2 = v => Math.round(v * 100) / 100;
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
  const box = r => ({ x: r2(r.left - R.left), y: r2(r.top - R.top), w: r2(r.width), h: r2(r.height) });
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
  const textEls = [];
  function texts(el, c) {
    const out = [], clip = clipOf(el);
    for (const t of el.childNodes) {
      if (t.nodeType !== 3 || !t.data.trim()) continue;
      const lines = [], rg = document.createRange();
      for (let i = 0; i < t.data.length; i++) {
        rg.setStart(t, i); rg.setEnd(t, i + 1);
        const r = [...rg.getClientRects()].find(q => q.width) || null; if (!r) continue;          // collapsed white space has no box
        const L = lines[lines.length - 1];
        if (L && Math.abs(L.top - r.top) < r.height / 2) { L.text += t.data[i]; L.left = Math.min(L.left, r.left); L.right = Math.max(L.right, r.right); }
        else lines.push({ text: t.data[i], left: r.left, right: r.right, top: r.top, bottom: r.bottom });
      }
      for (const L of lines) {
        const m = ink(L.text.trimEnd(), c), base = L.top + ((L.bottom - L.top) - (m.fontBoundingBoxAscent + m.fontBoundingBoxDescent)) / 2 + m.fontBoundingBoxAscent;
        out.push({ text: L.text, box: box({ left: L.left, top: L.top, width: L.right - L.left, height: L.bottom - L.top }), baseline: r2(base - R.top),
          ink: { x: r2(L.left - m.actualBoundingBoxLeft - R.left), y: r2(base - m.actualBoundingBoxAscent - R.top), w: r2(m.actualBoundingBoxLeft + m.actualBoundingBoxRight), h: r2(m.actualBoundingBoxAscent + m.actualBoundingBoxDescent) },
          visible: box(cut(L, clip)) });
      }
    }
    return out;
  }
  function pseudo(el, which) {
    const c = getComputedStyle(el, which); if (c.content === 'none' || c.content === 'normal') return null;
    return { el: which, size: { w: px(c.width), h: px(c.height) }, ...(c.position === 'absolute' ? { at: { left: px(c.left), top: px(c.top) } } : {}), ...style(c) };
  }
  function node(el, isRoot) {
    const c = getComputedStyle(el), b = el.getBoundingClientRect();
    if (c.display === 'none' || c.visibility === 'hidden' || (!isRoot && (b.width <= 1 || b.height <= 1))) return null;          // 1 px: text for screen readers only
    const o = { el: el.tagName.toLowerCase() + (el.id ? '#' + el.id : '') + [...el.classList].map(x => '.' + x).join(''), box: box(b), ...style(c) };
    if (el.tagName.toLowerCase() === 'svg') { o.color = color(c.color); o.svg = el.outerHTML.replace(/\s(class|aria-hidden|id)="[^"]*"/g, ''); return o; }          // the drawing itself: the icon is rebuilt from it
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
      if (s) { o.text = [{ text: s, box: box({ left: l, top, width: m.width, height: h }), baseline: r2(top + m.fontBoundingBoxAscent - R.top), visible: box({ left: l, top, width: w, height: h }), color: empty ? color(ph.color) : color(c.color) }]; textEls.push(el); }
    }
    const kids = [pseudo(el, '::before'), ...[...el.children].map(k => node(k, false)), pseudo(el, '::after')].filter(Boolean);
    if (kids.length) o.children = kids;
    return o;
  }
  const tree = node(root, true);
  window.__parityText = textEls;          // capture.js asks the browser which font files really drew these
  let bg = null; for (let e = root.parentElement; e && !bg; e = e.parentElement) { const c = color(getComputedStyle(e).backgroundColor); if (c !== 'transparent') bg = c; }
  return { behind: bg, rect: { x: R.left, y: R.top, w: R.width, h: R.height }, root: tree };
}

module.exports = { setTextSize, specSheet };
