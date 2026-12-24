'use strict';
/* The report: one HTML file with the pictures inside it. */
const png = require('./png');
const esc = s => String(s === undefined ? '' : s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
const uri = img => 'data:image/png;base64,' + png.encode(img).toString('base64');

/** Both pictures in one: the web in red, the native in cyan. What agrees is grey, what does not has a coloured fringe. */
function overlay(W, N) {
  const w = Math.max(W.w, N.w), h = Math.max(W.h, N.h), data = Buffer.alloc(w * h * 4, 255), lum = (i, x, y) => { if (x >= i.w || y >= i.h) return 255; const p = png.at(i, x, y); return Math.round(p[0] * .3 + p[1] * .59 + p[2] * .11); };
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const o = (y * w + x) * 4, n = lum(N, x, y); data[o] = lum(W, x, y); data[o + 1] = data[o + 2] = n; }
  return { w, h, data };
}
/** The web picture, pale, with every pixel that has no counterpart in magenta. */
function marked(W, st) {
  const data = Buffer.alloc(st.w * st.h * 4, 255);
  for (let y = 0; y < st.h; y++) for (let x = 0; x < st.w; x++) { const i = y * st.w + x, p = st.bad[i] ? [230, 0, 126] : png.at(W, x, y).map(v => 200 + v * 55 / 255); for (let c = 0; c < 3; c++) data[i * 4 + c] = p[c]; }
  return { w: st.w, h: st.h, data };
}
const cls = v => v.replace(' ', '-');
function pairHtml(r) {
  const fig = (img, cap) => img ? `<figure><img src="${uri(img)}" style="width:${Math.round(img.w < 400 ? img.w * 1.25 : img.w / 1.75)}px" alt=""><figcaption>${cap}</figcaption></figure>` : '';
  const rank = 'FRALP', rows = r.checks.slice().sort((a, b) => rank.indexOf(a.verdict[0]) - rank.indexOf(b.verdict[0]))
    .map(c => `<tr class="${c.verdict}"><td><b>${c.blind ? 'LOOK' : c.verdict}</b></td><td>${esc(c.name)}</td><td>${esc(c.web)}</td><td>${esc(c.native)}</td><td>${esc(c.delta)}</td><td>${esc(c.note)}</td></tr>`).join('');
  // a clean pair needs no pictures: hundreds of them would make a file nobody can open
  const pics = r.verdict === 'PASS' ? '' : `<div class="pics">${fig(r.web, 'web')}${fig(r.native, 'native')}${r.web && r.native && r.structure ? fig(overlay(r.web, r.native), 'overlay: web red, native cyan') + fig(marked(r.web, r.structure), 'pixels without a counterpart') : ''}</div>`;
  return `<details id="${esc(r.id)}"${r.verdict === 'PASS' ? '' : ' open'}><summary><b class="${cls(r.verdict)}">${r.verdict}</b> ${esc(r.target)} <span>${esc(r.variant)}</span> <i>${r.score} / 100</i></summary>${r.reason ? `<p>Accepted: ${esc(r.reason)}</p>` : ''}${pics}`
    + `<p>${esc(r.nativePath || '')}</p><table><tr><th></th><th>check</th><th>web</th><th>native</th><th>difference</th><th></th></tr>${rows}</table></details>`;
}
/** One line per target, one mark per variant, each a link to its place below. */
function summary(results) {
  const by = new Map(); for (const r of results) by.set(r.target, (by.get(r.target) || []).concat(r));
  return `<table class="sum"><tr><th>target</th><th>variants</th></tr>${[...by].map(([t, l]) => `<tr><td>${esc(t)}</td><td>${l.slice().sort((a, b) => a.variant < b.variant ? -1 : 1).map(r => `<a class="${cls(r.verdict)}" href="#${esc(r.id)}">${esc(r.variant.replace('-t100', '') || 'preview')} ${r.verdict}</a>`).join(' ')}</td></tr>`).join('')}</table>`;
}
function html(results, title, left = [], notes = [], browser = '') {
  const n = v => results.filter(r => r.verdict === v).length, list = (h, l) => l.length ? `<h2>${h}</h2><ul>${l.map(x => `<li>${esc(x)}</li>`).join('')}</ul>` : '';
  return `<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>${esc(title)}</title><style>
body{font:14px/1.45 system-ui,sans-serif;margin:24px;color:#1a2422;background:#fff}h1{font-size:20px}h2{font-size:15px;margin:20px 0 6px}ul{margin:0 0 20px;padding-left:20px}details{border:1px solid #cfd6d3;border-radius:8px;margin:0 0 12px;padding:10px 14px}summary{cursor:pointer;font-size:15px}summary span{color:#5c6966}summary i{float:right;font-style:normal;color:#5c6966}
.pics{display:flex;flex-wrap:wrap;gap:16px;margin:12px 0}figure{margin:0}img{display:block;max-width:100%;image-rendering:pixelated;outline:1px dashed #b9c2be;outline-offset:1px}figcaption{color:#5c6966;font-size:12px;margin-top:5px}p{color:#5c6966;font-size:12px;overflow-wrap:anywhere}
table{border-collapse:collapse;width:100%;font-size:13px}td,th{text-align:left;padding:3px 10px 3px 0;border-top:1px solid #e6ebe9;vertical-align:top}.sum{margin:0 0 24px}.sum a{display:inline-block;margin:0 10px 0 0;text-decoration:none}
b.PASS,.PASS td b,a.PASS{color:#2a6f47}b.REVIEW,.REVIEW td b,a.REVIEW,.LOOK td b,b.NOT-COMPARABLE,a.NOT-COMPARABLE,b.ACCEPTED,a.ACCEPTED{color:#8a5a00}b.FAIL,.FAIL td b,a.FAIL{color:#b3261e;font-weight:600}
</style><h1>${esc(title)}</h1><p style="font-size:14px">${results.length} pairs: ${['PASS', 'REVIEW', 'FAIL', 'ACCEPTED', 'NOT COMPARABLE'].map(v => `${n(v)} ${v}`).join(', ')}. A pair is as good as its worst check. 1 dp = 2.625 px.${browser ? ` Web pictures by ${esc(browser)}.` : ''}</p>
${summary(results)}${list('Notes', notes)}${list('Not compared', left)}${results.map(pairHtml).join('\n')}</html>\n`;
}
module.exports = { html };
