'use strict';
/* Word reading view: on a phone-wide screen a Word document is reflowed to the screen width ("Öqiş"); "Sahifa" shows
   the pages as before. The choice and the text size (Aa) are remembered; the place in the text, find, full screen,
   turning the screen and the language all follow across a switch. Samples: oqish.docx (every construct that fights a
   phone: wide table, pictures, columns, big indents, tabs, headers, a landscape section…), uzun.docx (4000 paragraphs). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const PHONE = { width: 360, height: 740 };
const PAGE = "localStorage.setItem('bitik.read', 'page');";
const RECORDING_BRIDGE = `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => ${app.GONE} ? undefined : (...a) => { window.__calls.push([k, ...a]); return k === 'openUri' ? '' : undefined; } });`;

async function openDoc(file, o = {}) {
  const page = await app.open(browser, 'index.html', { viewport: o.viewport || PHONE, seed: o.seed, touch: o.touch, dark: o.dark });
  await show(page, file);
  return page;
}
/* opens a file and waits until it is drawn and its place restored (the restore corrects itself for ~0.7 s) */
async function show(page, file) {
  await page.setInputFiles('#fileIn', app.sample(file));
  await page.waitForFunction(() => document.querySelector('.rdbar') && !document.querySelector('#vbody .loading'), null, { timeout: 30000 });
  await page.waitForTimeout(900);
}
const mode = page => page.evaluate(() => { const h = document.querySelector('#docxHost'); return h ? (h.classList.contains('rd') ? 'read' : 'page') : null; });
const pressed = page => page.evaluate(() => [...document.querySelectorAll('.rdseg button')].filter(b => b.getAttribute('aria-pressed') === 'true').map(b => b.dataset.m));
async function switchTo(page, m) {
  await page.click(`.rdseg [data-m="${m}"]`);
  await page.waitForFunction(m => !document.querySelector('.rdpill.busy') && document.querySelector('#docxHost').classList.contains('rd') === (m === 'read'), m);
  await page.waitForTimeout(150);
}
const back = page => page.evaluate(() => window.bitikBack());
const stored = (page, k) => page.evaluate(k => localStorage.getItem(k), k);
const scrollFrac = (page, f) => page.evaluate(f => { const v = document.querySelector('#vbody'); v.scrollTop = f * (v.scrollHeight - v.clientHeight); }, f);
/* the paragraph at the top of the screen: its first characters (uzun.docx: "XB01234") */
const atTop = page => page.evaluate(() => {
  const v = document.querySelector('#vbody').getBoundingClientRect();
  for (let y = v.top + 2; y < v.top + 160; y += 3) for (const x of [v.left + 30, v.left + v.width / 2]) {
    const el = document.elementFromPoint(x, y), p = el && el.closest('#docxHost p, .paper p');
    if (p && !p.closest('header,footer') && p.textContent.trim()) return p.textContent.trim().slice(0, 7);
  }
  return null;
});
const xb = s => +String(s).slice(2);
/* how a document sits on the screen: anything sticking out sideways, and each tricky construct */
const layout = page => page.evaluate(() => {
  const v = document.querySelector('#vbody'), vr = v.getBoundingClientRect(), host = document.querySelector('#docxHost');
  const outside = [], w = document.createTreeWalker(host, NodeFilter.SHOW_TEXT); let n;
  while ((n = w.nextNode())) {
    if (!n.nodeValue.trim() || n.parentElement.closest('.rd-tbl,header,footer,style')) continue;
    const r = document.createRange(); r.selectNodeContents(n);
    for (const b of r.getClientRects()) if (b.width && (b.left < vr.left - 1 || b.right > vr.right + 1)) { outside.push(n.nodeValue.slice(0, 24)); break; }
  }
  const para = s => [...host.querySelectorAll('p')].find(p => p.textContent.includes(s));
  const tbl = [...host.querySelectorAll('.rd-tbl')].find(b => b.textContent.includes('WIDECELL'));
  const tr = tbl.getBoundingClientRect(), ind = para('INDENTMARK').getBoundingClientRect();
  return {
    scrollW: v.scrollWidth, clientW: v.clientWidth, outside,
    table: { left: tr.left >= vr.left - 1, right: tr.right <= vr.right + 1, scrolls: tbl.scrollWidth > tbl.clientWidth + 50, overflow: getComputedStyle(tbl).overflowX },
    pictures: [...host.querySelectorAll('img')].every(i => { const r = i.getBoundingClientRect(); return r.width > 50 && r.left >= vr.left - 1 && r.right <= vr.right + 1; }),
    textBox: [...host.querySelectorAll('svg')].every(s => s.getBoundingClientRect().right <= vr.right + 1),
    columns: new Set([...host.querySelectorAll('p')].filter(p => p.textContent.startsWith('COLUMNMARK')).map(p => Math.round(p.getBoundingClientRect().left))).size,
    indent: { left: ind.left - vr.left, width: ind.width, screen: vr.width }
  };
});
/* the body text size as it appears on screen, in CSS px */
const bodyPx = page => page.evaluate(() => {
  const p = [...document.querySelectorAll('#docxHost p')].find(p => p.textContent.startsWith('Asosiy matn 1-') || p.textContent.startsWith('Band 1.'));
  const s = p.querySelector('span') || p;
  let z = 1; for (let e = s; e; e = e.parentElement) z *= parseFloat(getComputedStyle(e).zoom) || 1;          // not currentCSSZoom: a WebView before 128 has none
  return +(parseFloat(getComputedStyle(s).fontSize) * z).toFixed(2);
});
const visible = (page, sel) => page.evaluate(s => { const e = document.querySelector(s); return !!e && e.checkVisibility(); }, sel);
const textVisible = (page, s) => page.evaluate(s => { const w = document.createTreeWalker(document.querySelector('#docxHost'), NodeFilter.SHOW_TEXT); let n; while ((n = w.nextNode())) if (n.nodeValue.includes(s)) return n.parentElement.checkVisibility(); return null; }, s);

test('reading mode is the default on a phone-wide screen, page mode on a wide one; the pill says which', { timeout: 120000 }, async () => {
  let page = await openDoc('oqish.docx');
  assert.equal(await mode(page), 'read');
  assert.deepEqual(await pressed(page), ['read']);
  assert.equal(await page.locator('#vbody .rdbar, #vbody .rdpill').count(), 0, 'the pill must not be part of the document (find, copy)');
  assert.equal(await visible(page, '.rdpill'), true);
  assert.deepEqual(page.errors, []);
  await page.context().close();

  page = await openDoc('oqish.docx', { viewport: { width: 800, height: 1100 } });
  assert.equal(await mode(page), 'page');
  assert.deepEqual(await pressed(page), ['page']);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('the last choice is remembered, also after a restart and on a wide screen', { timeout: 120000 }, async () => {
  const page = await openDoc('qidiruv.docx');
  await switchTo(page, 'page');
  assert.equal(await stored(page, 'bitik.read'), 'page');
  await back(page);
  await show(page, 'qidiruv.docx');
  assert.equal(await mode(page), 'page');
  await page.reload(); await page.waitForTimeout(600);
  await show(page, 'oqish.docx');
  assert.equal(await mode(page), 'page', 'the choice did not survive a restart');
  await switchTo(page, 'read');
  assert.equal(await stored(page, 'bitik.read'), 'read');
  await page.setViewportSize({ width: 900, height: 1000 });
  await back(page); await show(page, 'oqish.docx');
  assert.equal(await mode(page), 'read', 'a stored choice wins over the width default');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('reading mode: nothing sticks out sideways at phone widths and text sizes; tables scroll in their own box', { timeout: 180000 }, async () => {
  for (const [vp, size] of [[PHONE, 100], [PHONE, 150], [{ width: 412, height: 915 }, 85], [{ width: 412, height: 915 }, 130]]) {
    const page = await openDoc('oqish.docx', { viewport: vp, seed: `localStorage.setItem('bitik.readsize', '${size}');` });
    const what = `${vp.width}px at ${size}%`;
    const l = await layout(page);
    assert.ok(l.scrollW <= l.clientW, `${what}: the page scrolls sideways (${l.scrollW} > ${l.clientW})`);
    assert.deepEqual(l.outside, [], `${what}: text outside the screen`);
    assert.deepEqual(l.table, { left: true, right: true, scrolls: true, overflow: 'auto' }, `${what}: the wide table should scroll inside its own box`);
    assert.equal(l.pictures, true, `${what}: a picture is wider than the screen`);
    assert.equal(l.textBox, true, `${what}: the text box is wider than the screen`);
    assert.equal(l.columns, 1, `${what}: the two-column section was not made one column`);
    assert.ok(l.indent.left < l.indent.screen * 0.35 && l.indent.width > l.indent.screen * 0.55, `${what}: the 12 cm indent pushes the text off: ${JSON.stringify(l.indent)}`);
    assert.deepEqual(page.errors, []);
    await page.context().close();
  }
});

/* manfiy.docx: text and a table pulled into the page margin with a negative indent, the usual way to fit a wide table
   on a sheet. In the column there is no margin to move into: the first letters went off the screen. */
test('negative indents: every line stays on the screen in reading mode; on the page the table moves into the margin and fits', { timeout: 120000 }, async () => {
  const lines = page => page.evaluate(() => {
    const out = [];
    for (const p of document.querySelectorAll('#docxHost section.docx > article > p')) {
      if (!p.textContent.trim()) continue;
      const r = document.createRange(); r.selectNodeContents(p);
      const rs = [...r.getClientRects()].filter(x => x.width > 0);
      out.push({ mark: (p.textContent.match(/[A-ZÖ]{5,}/) || ['?'])[0], left: Math.round(Math.min(...rs.map(x => x.left))), right: Math.round(Math.max(...rs.map(x => x.right))) });
    }
    return { out, w: innerWidth, sx: document.querySelector('#vbody').scrollWidth - document.querySelector('#vbody').clientWidth };
  });
  let page = await openDoc('manfiy.docx');
  assert.equal(await mode(page), 'read');
  for (const size of [100, 150]) {
    if (size !== 100) { await page.keyboard.press('+'); await page.keyboard.press('+'); await page.keyboard.press('+'); await page.waitForTimeout(500); }
    const g = await lines(page);
    assert.ok(g.out.length >= 5, JSON.stringify(g));
    for (const l of g.out) assert.ok(l.left >= 8 && l.right <= g.w - 8, `${size}%: a line of ${l.mark} is off the screen: ${JSON.stringify(l)} of ${g.w}`);
    assert.ok(g.sx <= 1, 'the column must not scroll sideways');
  }
  // the right-aligned paragraph still ends at the right edge of the column, the others start at its left edge
  const g = await lines(page), neg = g.out.find(l => l.mark === 'NEGMARK'), right = g.out.find(l => l.mark === 'ÖNGMARK'), hang = g.out.find(l => l.mark === 'HANGMARK');
  assert.equal(neg.left, hang.left, 'a hanging first line starts with the rest');
  assert.ok(right.left > neg.left + 40 && Math.abs(right.right - (g.w - neg.left)) <= 3, JSON.stringify([neg, right, g.w]));
  await page.context().close();

  page = await openDoc('manfiy.docx', { seed: PAGE });
  const pg = await page.evaluate(() => {
    const box = e => { const r = e.getBoundingClientRect(); return { l: r.left, r: r.right }; };
    const sec = document.querySelector('#docxHost section.docx'), t = sec.querySelector('table'), ps = [...sec.querySelectorAll('article > p')];
    const last = [...t.querySelectorAll('td')].find(td => td.textContent.includes('LASTCOL 1'));
    return { sec: box(sec), table: box(t), last: box(last), plain: box(ps.find(p => p.textContent.includes('Jadvaldan keyin'))), neg: box(ps.find(p => p.textContent.includes('NEGMARK'))) };
  });
  assert.ok(pg.table.l < pg.plain.l - 5, 'the table is pulled left of the text area: ' + JSON.stringify(pg));
  assert.ok(Math.abs(pg.table.l - pg.neg.l) <= 2, 'as far as the paragraph with the same indent: ' + JSON.stringify(pg));
  assert.ok(pg.table.r <= pg.sec.r && pg.last.r <= pg.sec.r, 'the last column is on the page, not cut off at its edge: ' + JSON.stringify(pg));
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('reading mode: body text is a readable size on screen; page mode on a phone is not', { timeout: 120000 }, async () => {
  let page = await openDoc('oqish.docx');
  const read = await bodyPx(page);
  assert.ok(read >= 16 && read <= 19, 'body text in reading mode: ' + read + ' px');
  await switchTo(page, 'page');
  const paged = await bodyPx(page);
  assert.ok(paged < 9, 'the problem this solves: a whole A4 page on a phone has ' + paged + ' px text');
  await page.context().close();
  // a document set in 11 pt Calibri lands on the same comfortable size
  page = await openDoc('qidiruv.docx');
  const q = await bodyPx(page);
  assert.ok(Math.abs(q - read) < 1, `body text should be normalised: ${q} vs ${read}`);
  await page.context().close();
});

test('headers, footers and page numbers: shown on the pages, hidden in reading mode; footnotes in both', { timeout: 120000 }, async () => {
  const page = await openDoc('oqish.docx');
  assert.equal(await textVisible(page, 'HEADERMARK'), false);
  assert.equal(await textVisible(page, 'FOOTERMARK'), false);
  assert.equal(await textVisible(page, 'FOOTNOTEMARK'), true);
  await switchTo(page, 'page');
  assert.equal(await textVisible(page, 'HEADERMARK'), true);
  assert.equal(await textVisible(page, 'FOOTERMARK'), true);
  assert.equal(await textVisible(page, 'FOOTNOTEMARK'), true);
  await page.context().close();
});

test('text size: Aa opens the steps, they apply and are remembered; Escape closes; in page mode Aa goes to reading', { timeout: 120000 }, async () => {
  const page = await openDoc('qidiruv.docx');
  const zoom = () => page.evaluate(() => parseFloat(document.querySelector('#docxHost').style.zoom));
  const z100 = await zoom(), px100 = await bodyPx(page);
  await page.click('.rdaa');
  assert.equal(await page.getAttribute('.rdaa', 'aria-expanded'), 'true');
  assert.equal(await visible(page, '.rdsize'), true);
  assert.equal(await visible(page, '.rdseg'), false);
  assert.equal((await page.textContent('.rdval')).trim(), '100%');
  await page.click('.rdsize [data-d="1"]'); await page.click('.rdsize [data-d="1"]');
  assert.equal((await page.textContent('.rdval')).trim(), '130%');
  assert.ok(Math.abs((await zoom()) / z100 - 1.3) < 0.01, 'the text did not grow by 30%');
  assert.ok(Math.abs((await bodyPx(page)) / px100 - 1.3) < 0.03);
  assert.equal(await stored(page, 'bitik.readsize'), '130');
  await page.click('.rdsize [data-d="1"]');
  assert.equal(await page.isDisabled('.rdsize [data-d="1"]'), true, 'A+ should stop at the largest step');
  assert.ok((await page.evaluate(() => document.querySelector('#vbody').scrollWidth - document.querySelector('#vbody').clientWidth)) <= 0, 'the largest size scrolls sideways');
  await page.focus('.rdsize [data-d="-1"]'); await page.keyboard.press('Escape');
  assert.equal(await visible(page, '.rdsize'), false, 'Escape did not close the sizes');
  assert.equal(await visible(page, '.rdseg'), true);
  await back(page); await show(page, 'qidiruv.docx');
  assert.ok(Math.abs((await zoom()) / z100 - 1.5) < 0.01, 'the size was not remembered');
  // page mode: the text size does not apply there, so Aa takes the reader to reading mode and opens the sizes
  await switchTo(page, 'page');
  assert.equal(await page.evaluate(() => document.querySelector('#docxHost').style.zoom === '' || !document.querySelector('#docxHost').classList.contains('rd')), true);
  await page.click('.rdaa'); await page.waitForTimeout(200);
  assert.equal(await mode(page), 'read');
  assert.equal(await visible(page, '.rdsize'), true);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('switching modes keeps the place in the text, both ways, in the middle of a long document', { timeout: 120000 }, async () => {
  const page = await openDoc('uzun.docx');
  await scrollFrac(page, 0.45); await page.waitForTimeout(400);
  const t1 = await atTop(page);
  assert.match(t1, /^XB\d{5}$/);
  assert.ok(xb(t1) > 1500 && xb(t1) < 2300, 'not in the middle: ' + t1);
  await switchTo(page, 'page');
  assert.equal(await atTop(page), t1, 'reading → page lost the place');
  await scrollFrac(page, 0.7); await page.waitForTimeout(400);
  const t2 = await atTop(page);
  await switchTo(page, 'read');
  assert.equal(await atTop(page), t2, 'page → reading lost the place');
  // the text size keeps it too
  await page.click('.rdaa'); await page.click('.rdsize [data-d="1"]'); await page.waitForFunction(() => !document.querySelector('.rdpill.busy')); await page.waitForTimeout(150);
  assert.equal(await atTop(page), t2, 'a bigger text size lost the place');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('reopening lands on the same text in either mode, across modes, and from a place saved before reading mode existed', { timeout: 180000 }, async () => {
  const page = await openDoc('uzun.docx');
  await scrollFrac(page, 0.6); await page.waitForTimeout(600);
  const t1 = await atTop(page);
  await back(page); await show(page, 'uzun.docx');
  assert.equal(await atTop(page), t1, 'reading → reading');
  await switchTo(page, 'page');
  await scrollFrac(page, 0.3); await page.waitForTimeout(600);
  const t2 = await atTop(page);
  await back(page); await show(page, 'uzun.docx');
  assert.equal(await mode(page), 'page');
  assert.equal(await atTop(page), t2, 'page → page');
  await page.evaluate(() => localStorage.setItem('bitik.read', 'read'));
  await page.reload(); await page.waitForTimeout(600);
  await show(page, 'uzun.docx');
  assert.equal(await mode(page), 'read');
  assert.equal(await atTop(page), t2, 'left in page mode, reopened in reading mode (after a restart)');
  // a place stored by 3.6.0 (page mode only, a scroll fraction and a zoom): found again in reading mode
  await page.evaluate(() => localStorage.setItem('bitik.read', 'page'));
  await back(page); await show(page, 'uzun.docx');
  await scrollFrac(page, 0.8); await page.waitForTimeout(600);
  const t3 = await atTop(page);
  await back(page);
  await page.evaluate(() => { const all = JSON.parse(localStorage.getItem('bitik.pos.v1')); for (const k in all) delete all[k].a; localStorage.setItem('bitik.pos.v1', JSON.stringify(all)); localStorage.setItem('bitik.read', 'read'); });
  await show(page, 'uzun.docx');
  assert.equal(await mode(page), 'read');
  const t4 = await atTop(page);
  assert.ok(Math.abs(xb(t4) - xb(t3)) <= 1, `an old saved place (${t3}) reopened at ${t4}`);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('find: the same hits in both modes (page headers are not searched); next and previous bring each hit into view', { timeout: 120000 }, async () => {
  const page = await openDoc('oqish.docx');
  await page.keyboard.press('Control+f');
  const count = async q => { await page.fill('#findIn', ''); await page.fill('#findIn', q); await page.waitForTimeout(700); return (await page.textContent('#findCnt')).trim(); };
  const curInView = () => page.evaluate(() => { const h = CSS.highlights.get('bk-find-cur'); const r = [...h][0].getBoundingClientRect(), v = document.querySelector('#vbody').getBoundingClientRect(); return r.width > 0 && r.top >= v.top - 1 && r.bottom <= v.bottom + 1 && r.left >= v.left - 1 && r.right <= v.right + 1; });
  const counts = {};
  for (const m of ['read', 'page']) {
    if (m === 'page') { await page.evaluate(() => document.activeElement.blur()); await switchTo(page, 'page'); }
    counts[m] = [await count('headermark'), await count('widecell'), await count('mark')];
    // every hit is brought into view; in reading mode that includes cells of the wide table, scrolled inside its box
    // (on the pages a table wider than the sheet is cut at the sheet's edge, as before)
    for (const q of m === 'read' ? ['widecell', 'mark'] : ['mark']) {
      const n = +(await count(q)).split('/ ')[1];
      for (let i = 0; i < n; i++) { assert.equal(await curInView(), true, `${m}: "${q}" hit ${i + 1} of ${n} is not on screen`); await page.click('#findNext'); }
      await page.click('#findPrev'); await page.click('#findPrev');
      assert.equal(await curInView(), true, m + ': previous');
    }
  }
  const totals = c => c.map(x => x.replace(/^\d+ \/ /, ''));      // which hit is current depends on where the screen is
  assert.deepEqual(totals(counts.read), totals(counts.page), 'different hits in the two modes');
  assert.equal(counts.read[0], '0', 'page headers are page furniture: not searched');
  assert.match(counts.read[1], /^\d+ \/ 36$/);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

/* The box a wide table scrolls in is inside the zoom: how far to scroll it is said in its own pixels, not in the screen's. */
test('find: at the largest text every hit in a wide table is brought onto the screen', { timeout: 120000 }, async () => {
  const page = await openDoc('oqish.docx');
  await page.click('.rdaa'); while (await page.isEnabled('.rdsize [data-d="1"]')) { await page.click('.rdsize [data-d="1"]'); await page.waitForFunction(() => !document.querySelector('.rdpill.busy')); }
  await page.keyboard.press('Escape'); await page.keyboard.press('Control+f'); await page.fill('#findIn', 'widecell'); await page.waitForTimeout(700);
  const n = +(await page.textContent('#findCnt')).split('/ ')[1], missed = [];
  for (let i = 0; i < n; i++) {
    const at = await page.evaluate(() => { const r = [...CSS.highlights.get('bk-find-cur')][0].getBoundingClientRect(), v = document.querySelector('#vbody').getBoundingClientRect(); return r.width > 0 && r.left >= v.left - 1 && r.right <= v.right + 1 && r.top >= v.top - 1 && r.bottom <= v.bottom + 1; });
    if (!at) missed.push(i + 1);
    await page.click('#findNext');
  }
  assert.equal(n, 36); assert.deepEqual(missed, [], 'hits that are not on the screen');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('the pill: hidden in full screen and while typing a search, clear of the find bar, just above the bottom edge', { timeout: 120000 }, async () => {
  let page = await openDoc('qidiruv.docx', { seed: RECORDING_BRIDGE });
  const box = sel => page.evaluate(s => { const e = document.querySelector(s); if (!e || !e.checkVisibility()) return null; const r = e.getBoundingClientRect(); return { top: r.top, bottom: r.bottom, left: r.left, right: r.right, h: r.height }; }, sel);
  const pill = await box('.rdpill'), foot = await box('#vfoot'), vb = await page.locator('#vbody').boundingBox();
  // Word has no footer any more (its controls moved into the ⋮ menu): the pill floats just above the bottom edge
  assert.equal(foot, null);
  assert.ok(pill.bottom <= vb.y + vb.height - 8 && pill.bottom >= vb.y + vb.height - 30, 'the pill should float just above the bottom: ' + JSON.stringify(pill));
  assert.ok(pill.h >= 44, 'targets of 44 px at least');
  const b = await page.locator('#vbody').boundingBox();
  await page.mouse.click(b.x + b.width / 2, b.y + b.height / 3); await page.waitForTimeout(600);
  assert.equal(await page.evaluate(() => document.querySelector('#viewer').classList.contains('full')), true);
  assert.equal(await box('.rdpill'), null, 'the pill stayed in full screen');
  await page.mouse.click(b.x + b.width / 2, b.y + b.height / 3); await page.waitForTimeout(600);
  assert.notEqual(await box('.rdpill'), null);
  await page.keyboard.press('Control+f');
  assert.equal(await box('.rdpill'), null, 'the pill should step aside while the keyboard is up for a search');
  await page.evaluate(() => document.activeElement.blur());
  const p2 = await box('.rdpill'), fb = await box('#findBar');
  assert.ok(p2 && fb && (p2.top >= fb.bottom || p2.bottom <= fb.top), 'the pill overlaps the find bar');
  await page.context().close();
  // no footer: just above the bottom edge
  page = await openDoc('qidiruv.docx');
  const v = await page.locator('#vbody').boundingBox(), p3 = await box('.rdpill');
  assert.ok(p3.bottom <= v.y + v.height - 8 && p3.bottom >= v.y + v.height - 30, 'without a footer the pill should float just above the bottom: ' + JSON.stringify(p3));
  await page.context().close();
});

test('a language switch relabels the pill in place', { timeout: 120000 }, async () => {
  const page = await openDoc('qidiruv.docx');
  const labels = () => page.evaluate(() => ({ seg: [...document.querySelectorAll('.rdseg button')].map(b => b.textContent.trim()), aa: document.querySelector('.rdaa').getAttribute('aria-label'), title: document.querySelector('.rdaa').title, bar: document.querySelector('.rdpill').getAttribute('aria-label') }));
  assert.deepEqual(await labels(), { seg: ['Öqiş', 'Sahifa'], aa: 'Matn ölçami', title: 'Matn ölçami: 100%', bar: 'Hujjat körinişi' });
  await page.evaluate(() => I18N.setLang('en'));
  assert.deepEqual(await labels(), { seg: ['Reading', 'Page'], aa: 'Text size', title: 'Text size: 100%', bar: 'Document view' });
  await page.evaluate(() => I18N.setLang('ru'));
  assert.deepEqual((await labels()).seg, ['Чтение', 'Страница']);
  assert.equal((await labels()).title, 'Размер текста: 100%');
  await page.evaluate(() => I18N.setLang('uz'));
  assert.deepEqual(await labels(), { seg: ['Öqiş', 'Sahifa'], aa: 'Matn ölçami', title: 'Matn ölçami: 100%', bar: 'Hujjat körinişi' });
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('reading mode: a pinch changes the text size step by step (with a tick), never the column width', { timeout: 120000 }, async () => {
  const page = await openDoc('qidiruv.docx', { touch: true, seed: RECORDING_BRIDGE });
  const b = await page.locator('#vbody').boundingBox(), x = b.x + b.width / 2, y = b.y + b.height / 2;
  await app.pinch(page, x, y, 100, 185);                     // about three steps apart
  await page.waitForTimeout(400);
  assert.equal(await stored(page, 'bitik.readsize'), '150');
  assert.ok(await page.evaluate(() => document.querySelector('#vbody').scrollWidth <= document.querySelector('#vbody').clientWidth), 'a pinch made the column wider than the screen');
  assert.ok((await page.evaluate(() => window.__calls.filter(c => c[0] === 'haptic').length)) >= 1, 'no tick');
  await app.pinch(page, x, y, 250, 70);
  await page.waitForTimeout(400);
  assert.equal(await stored(page, 'bitik.readsize'), '85');
  assert.equal(await page.evaluate(() => window.__bitikViewer.zoom()), null, 'reading mode has no page zoom');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('turning the screen reflows the column and keeps the place', { timeout: 120000 }, async () => {
  const page = await openDoc('uzun.docx');
  await scrollFrac(page, 0.5); await page.waitForTimeout(400);
  const t = await atTop(page);
  for (const vp of [{ width: 740, height: 360 }, PHONE]) {
    await page.setViewportSize(vp); await page.waitForTimeout(500);
    const fit = await page.evaluate(() => { const v = document.querySelector('#vbody'), h = document.querySelector('#docxHost'); return { side: v.scrollWidth - v.clientWidth, w: Math.round(h.getBoundingClientRect().width), cw: v.clientWidth }; });
    assert.ok(fit.side <= 0 && Math.abs(fit.w - fit.cw) <= 1, `${vp.width}px: the column does not follow the screen: ${JSON.stringify(fit)}`);
    assert.equal(await atTop(page), t, `${vp.width}px: the place was lost`);
  }
  await page.context().close();
});

test('Word-HTML .doc (the lex.uz kind) already flows: it gets the text size only, and keeps the place', { timeout: 120000 }, async () => {
  const page = await openDoc('lex.doc');
  assert.equal(await page.locator('.rdseg').count(), 0, 'no page mode to switch to');
  assert.equal(await page.locator('.rdaa').count(), 1);
  await scrollFrac(page, 0.5); await page.waitForTimeout(400);
  const t = await atTop(page);
  await page.click('.rdaa'); await page.click('.rdsize [data-d="1"]'); await page.waitForTimeout(200);
  assert.equal(await page.evaluate(() => document.querySelector('.paper').style.zoom), '1.15');
  assert.equal(await atTop(page), t, 'the place was lost');
  assert.ok(await page.evaluate(() => document.querySelector('#vbody').scrollWidth <= document.querySelector('#vbody').clientWidth));
  await back(page); await show(page, 'lex.doc');
  assert.equal(await page.evaluate(() => document.querySelector('.paper').style.zoom), '1.15', 'the size was not remembered');
  assert.equal(await atTop(page), t, 'reopened somewhere else');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a long document switches without freezing silently, and repeated switching does not pile up memory', { timeout: 180000 }, async () => {
  const page = await openDoc('uzun.docx');
  await scrollFrac(page, 0.5);
  const sw = () => page.evaluate(async () => {
    const pill = document.querySelector('.rdpill'), want = document.querySelector('#docxHost').classList.contains('rd') ? 'page' : 'read';
    let busy = false; const mo = new MutationObserver(() => { busy = busy || pill.classList.contains('busy'); }); mo.observe(pill, { attributes: true });
    const t = performance.now();
    pill.querySelector(`[data-m="${want}"]`).click();
    await new Promise(r => { const f = () => (document.querySelector('#docxHost').classList.contains('rd') === (want === 'read') && !pill.classList.contains('busy') ? r() : requestAnimationFrame(f)); requestAnimationFrame(f); });
    mo.disconnect();
    return { busy, ms: performance.now() - t };
  });
  const first = await sw();
  assert.equal(first.busy, true, 'a long relayout should show that it is working');
  assert.ok(first.ms < 3000, 'switching took ' + first.ms + ' ms');
  const cdp = await page.context().newCDPSession(page);
  const heap = async () => { await cdp.send('HeapProfiler.collectGarbage'); return (await cdp.send('Runtime.getHeapUsage')).usedSize; };
  await sw(); const h0 = await heap();
  for (let i = 0; i < 20; i++) await sw();
  const h1 = await heap();
  assert.ok(h1 - h0 < 3e6, `memory grew by ${((h1 - h0) / 1e6).toFixed(1)} MB over 20 switches`);
  assert.equal(await page.locator('.rdbar').count(), 1);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('closing the document removes the pill; a broken .docx still gets the error card', { timeout: 120000 }, async () => {
  const page = await openDoc('oqish.docx');
  await back(page);
  assert.equal(await page.locator('.rdbar').count(), 0, 'the pill outlived the document');
  await page.setInputFiles('#fileIn', app.sample('buzuq.docx')); await page.waitForTimeout(2500);
  assert.equal(await page.locator('#vbody .info-card').count(), 1, 'the error card is missing');
  assert.equal(await page.locator('.rdbar').count(), 0);
  assert.equal(await page.evaluate(() => /native code/.test(String(window.setTimeout))), true, 'setTimeout was left wrapped');
  await back(page);
  await show(page, 'evil.docx');
  assert.equal(await mode(page), 'read', 'a good file after a broken one');
  await page.context().close();
});
