'use strict';
/* The native icons (core/design, BitikIcons and BitikFlags) against the web app's SVG in the real browser, pixel by pixel:
   every icon at every size and in every colour that the app uses it in, in both themes. The Compose side is the committed
   picture of the gallery's IconSheet.kt (:gallery:updateDebugScreenshotTestDefaultTestSuite draws it again). The web side is
   read here from the sources in web/ apart from the Kotlin converter, and by running them: a mistake of the converter
   cannot hide. The icons of the home page and of Settings, which are native only, come from the page as it was when it had them
   (tests/parity/reference), all others from the page of today. No build and no samples needed. BITIK_TABLE=1 prints the numbers, BITIK_OUT=<folder> keeps the pictures. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');
const { phoneArgs } = require('../lib/app');
const { kept } = require('../lib/page-source');
const reference = require('../lib/reference');

const ROOT = path.join(__dirname, '..', '..');
const GALLERY = path.join(ROOT, 'gallery', 'src');
const DPR = 2.625, CELL = 168, ROW = 6, INSET = 16;                     // the sheet: 64 dp cells, an icon 6 dp inside, in device pixels
const read = (...p) => fs.readFileSync(path.join(ROOT, ...p), 'utf8');
const one = (re, s) => { const m = [...s.matchAll(re)]; assert.equal(m.length, 1, `${re} was found ${m.length} times`); return m[0]; };

const INDEX = read('web', 'index.html'), I18N = read('web', 'i18n-core.js'), WAS = reference.read('index.html'), old = kept(INDEX, WAS);
/* the app's own constants and functions, run as they are */
const web = new Function(
  [/^const svgI = .*$/gm, /^const IC = \{[\s\S]*?^\};$/gm, /^const MI = \{[\s\S]*?^\};$/gm].map(re => one(re, INDEX)[0]).join('\n')
  + '\n' + ['STAR_S', 'STAR', 'WARN', 'TRASH'].map(n => old.line(`const ${n} = `)).join('\n')
  + '\n' + one(/^let fid = 0;\nfunction flag\([\s\S]*?^\}$/gm, I18N)[0] + '\nreturn { svgI, IC, MI, STAR, STAR_S, WARN, TRASH, flag };')();
const { svgI, IC, MI } = web;
const PLAY = one(/id="playDisc"[^>]*>\$\{svgI\('([^']*)'\)\}/g, INDEX)[1];

/* Where the app draws each icon: a selector of its own HTML, or the HTML that its script builds around it, without the rest.
   Size, colour, fill and background come from the app's CSS. The order is the one of USES in IconSheet.kt. */
const menu = (ic, fill) => `<div class="vsheet"><div class="vs-rows"><button class="vs-row"><span class="vs-ic${fill ? ' fill' : ''}">${svgI(MI[ic])}</span></button></div></div>`;
const sheet = (a, svg) => `<div class="dlg act-sheet"><div class="acts"><button data-a="${a}"${a === 'del' ? ' class="danger"' : ''}>${svg}<span>x</span></button></div></div>`;
const button = (cls, ic) => `<button class="btn ${cls}">${svgI(IC[ic])}x</button>`;
const disc = svg => `<div class="audio-card"><div class="disc">${svg}</div></div>`;
const PLACES = [
  ['Logo', '.h-logo'], ['HomeSettings', '#setBtn svg'], ['HomeSearch', '.h-qi'], ['HomeClear', '#hqClear svg'], ['HomeNew', '#newBtn svg'], ['HomeOpen', '#openBtn svg'],
  ['Back', '#setBack svg'], ['SettingsLanguage', '#langRow .s-ic svg'], ['SettingsPrivacy', '#privRow .s-ic svg'], ['SettingsLicenses', '#licRow .s-ic svg'], ['SettingsDiagnostics', '#diagBtn .s-ic svg'], ['SettingsChev', '#langRow .s-chev svg'],
  ['BarEdit', '#editBtn .ic-edit'], ['BarSave', '#editBtn.on .ic-save'], ['BarMore', '#moreBtn svg'], ['FindPrev', '#findPrev svg'], ['FindNext', '#findNext svg'], ['FindClose', '#findClose svg'],
  ['Search', menu('search')], ['Page', menu('page')], ['Rotl', menu('rotl')], ['Land', menu('land')], ['Moon', menu('moon')], ['Star', menu('star')],
  ['StarFilled', menu('star', true)], ['Tag', menu('tag')], ['MenuShare', menu('share')], ['MenuExt', menu('ext')], ['Down', menu('down')], ['Edit', menu('edit')],
  ['Info', menu('info')], ['Star', sheet('fav', web.STAR)], ['StarFilled', sheet('unfav', web.STAR)], ['Tag', sheet('ren', svgI(MI.tag))], ['Trash', sheet('del', svgI(web.TRASH))], ['X', sheet('x', svgI(IC.x))],
  ['X', `<div class="dlg vdlg"><label class="vd-field"><span class="vd-in"><button class="vd-clr">${svgI(IC.x)}</button></span></label></div>`],
  ['RowStar', `<ul class="rlist"><li class="rrow"><button class="rmain"><span class="rr"><span class="rs">${web.STAR_S}</span></span></button></li></ul>`],
  ['Warn', `<ul class="shelf"><li><button class="cov fav-it missing"><span class="fwarn">${web.WARN}x</span></button></li></ul>`],
  ['Copy', button('small', 'copy')], ['Copy', button('small primary', 'copy')], ['Down', button('primary', 'down')],
  ['Ext', button('primary', 'ext')], ['Share', button('', 'share')],
  ['Folder', `<ul class="arc-list"><li><span class="tag dir">${svgI(IC.folder)}</span></li></ul>`], ['Chev', `<ul class="arc-list"><li><span class="chev">${svgI(IC.chev)}</span></li></ul>`],
  ['Play', disc(svgI(PLAY)).replaceAll('div class="disc"', 'button class="disc"').replace('</div></div>', '</button></div>')], ['Music', disc(svgI(IC.music))],
  ['BarEdit', '#editBtn .ic-edit', 800], ['BarSave', '#editBtn.on .ic-save', 800],
  ['Logo', '.h-logo', 411, 37],                                        // not a size of the app: 97.1 device pixels, to see where the box cuts the drawing off
];
/** Is this place on the page of today? By its ids and classes: all of them are in the HTML or the CSS of that page, or none of this can be drawn there. */
const DRAWN = (INDEX + I18N).replace(/\/\*[\s\S]*?\*\//g, '');          // a comment draws nothing
const today = html => { const names = html[0] === '<' ? [...html.matchAll(/class="([^"]+)"/g)].flatMap(m => m[1].split(' ')).filter(c => c !== 'i') : [...html.matchAll(/[#.]([\w-]+)/g)].map(m => m[1]);
  return names.every(n => new RegExp(`[.#]${n}(?![\\w-])|(id|class)="([^"]* )?${n}[ "]`).test(DRAWN)); };
/* the names that BitikIcons.kt really has */
function kotlinNames(object) {
  const src = read('core', 'design', 'src', 'main', 'kotlin', 'uz', 'bitik', 'design', 'icons', 'BitikIcons.kt');
  const names = [...one(new RegExp(`^object ${object} \\{\\n([\\s\\S]*?)^\\}$`, 'gm'), src)[1].matchAll(/^ {4}val (\w+) = BitikSvg\(/gm)].map(m => m[1]);
  assert.ok(names.length >= 4, `${object} was not read from BitikIcons.kt`);
  return names;
}
const FLAGS = [22, 26].flatMap(w => kotlinNames('BitikFlags').map(n => { const code = n.toLowerCase(); return ['Flag' + n, w === 22
  ? `<div class="s-card"><button class="s-row"><span class="s-v">${web.flag(code)}</span></button></div>` : `<div class="bk-langmenu"><button>${web.flag(code, 26, 18)}</button></div>`]; }));
const ALL = [...PLACES.map((p, i) => ({ name: p[0], html: p[1], width: p[2] || 411, set: p[3], cell: i })), ...FLAGS.map((p, i) => ({ name: p[0], html: p[1], width: 411, cell: Math.ceil(PLACES.length / ROW) * ROW + i }))];

for (const p of ALL) p.now = today(p.html);

let browser, page;
before(async () => {
  /* a real scale factor, as on a phone: see design.test.js */
  browser = await chromium.launch({ args: [...phoneArgs(DPR), '--window-size=1000,1000'] });
  page = await (await browser.newContext({ viewport: null })).newPage();
  assert.equal(await page.evaluate(() => devicePixelRatio), DPR);
});
after(async () => { if (browser) await browser.close(); });

/* The app's page without its scripts in a frame as wide as the phone; every icon is found there and copied, with what the CSS
   made of it, to its place on a sheet like the gallery's. `change` is CSS for all shapes of the sheet, `rule`
   one more rule of the app (to see that differences are seen). */
async function webSheet(dark, change = '', rule = '') {
  const css = one(/css\.textContent = `([^`]*)`/g, I18N)[1];
  const [html, was] = [INDEX, WAS].map(page => page.replace(/<script\b[^>]*>[\s\S]*?<\/script>/g, '').replace('</style>', css + rule + '</style>').replace(/ hidden(?=[ >])/g, ''));
  for (const h of [html, was]) assert.ok(h.includes('id="findClose"') && !h.includes('<script'), 'the HTML of index.html was not cut out');
  await page.setContent('<body></body>');
  const cells = await page.evaluate(async ({ pages, dark, all, dpr, cell, row, inset, change }) => {
    const out = [], sheet = document.createElement('div');
    for (const [now, html] of [[true, pages[0]], [false, pages[1]]]) for (const width of new Set(all.filter(p => p.now === now).map(p => p.width))) {
      const frame = document.createElement('iframe'); frame.style.cssText = `width:${width}px;height:891px;border:0`;
      frame.srcdoc = html; document.body.append(frame); await new Promise(r => { frame.onload = r; });
      const doc = frame.contentDocument, css = e => frame.contentWindow.getComputedStyle(e);
      doc.documentElement.setAttribute('data-theme', dark ? 'dark' : 'light');
      for (const p of all.filter(p => p.now === now && p.width === width)) {
        let svg;
        if (p.html[0] === '<') { const d = doc.createElement('div'); d.innerHTML = p.html; doc.body.append(d); svg = d.querySelectorAll('svg'); }
        else { doc.querySelector('#editBtn').classList.toggle('on', p.html.includes('.on')); svg = doc.querySelectorAll(p.html); }
        if (svg.length !== 1) throw new Error(`${p.name}: ${svg.length} icons in ${p.html}`);
        svg = svg[0];
        let behind = svg.parentElement; while (behind && css(behind).backgroundColor === 'rgba(0, 0, 0, 0)') behind = behind.parentElement;
        if (p.set) svg.style.width = svg.style.height = p.set + 'px';
        const shapes = 'path,circle,rect', from = [...svg.querySelectorAll(shapes)];
        /* the copy below carries only what the app's CSS does to icons today; anything else must not get lost unseen */
        const plain = { opacity: '1', transform: 'none', translate: 'none', rotate: 'none', scale: 'none', filter: 'none', 'clip-path': 'none', 'mask-image': 'none', 'mix-blend-mode': 'normal',
          'fill-opacity': '1', 'stroke-opacity': '1', 'fill-rule': 'nonzero', 'stroke-dasharray': 'none', 'stroke-miterlimit': '4', 'paint-order': 'normal', 'vector-effect': 'none', visibility: 'visible', 'animation-name': 'none' };
        for (const e of [svg, ...from]) for (const [k, v] of Object.entries({ ...plain, ...(e === svg ? { padding: '0px', 'border-top-width': '0px', 'background-color': 'rgba(0, 0, 0, 0)', 'background-image': 'none', 'box-shadow': 'none' } : {}) })) {
          if (css(e).getPropertyValue(k) !== v) throw new Error(`${p.name}: <${e.tagName}> has ${k}: ${css(e).getPropertyValue(k)}, which this comparison does not copy`);
        }
        const copy = svg.cloneNode(true), s = css(svg);
        copy.style.cssText = `position:absolute;left:${inset / dpr + .02}px;top:${inset / dpr + .02}px;` + ['width', 'height', 'color', 'border-radius', 'overflow'].map(k => `${k}:${s.getPropertyValue(k)}`).join(';');
        copy.querySelectorAll(shapes).forEach((e, i) => { const s = css(from[i]); for (const k of ['fill', 'stroke', 'stroke-width', 'stroke-linecap', 'stroke-linejoin']) e.style.setProperty(k, s.getPropertyValue(k)); });
        const box = document.createElement('div'), at = n => n * cell / dpr;
        box.style.cssText = `position:absolute;left:${at(p.cell % row)}px;top:${at(Math.floor(p.cell / row))}px;width:${at(1)}px;height:${at(1)}px;background:${css(behind).backgroundColor}`;
        box.append(copy); sheet.append(box);
        out.push({ ...p, size: parseFloat(s.width), height: parseFloat(s.height), color: s.color, on: css(behind).backgroundColor });
      }
      frame.remove();
    }
    sheet.style.cssText = 'position:fixed;inset:0'; document.body.append(sheet);
    if (change) { const st = document.createElement('style'); st.textContent = change; document.head.append(st); }
    return out;
  }, { pages: [html, was], dark, all: ALL, dpr: DPR, cell: CELL, row: ROW, inset: INSET, change });
  assert.equal(cells.length, ALL.length); cells.sort((a, b) => a.cell - b.cell);
  return { cells, png: await page.screenshot({ clip: { x: 0, y: 0, width: 411, height: 704 } }) };
}

function composeSheet(dark) {
  const dir = path.join(GALLERY, 'screenshotTestDefaultDebug', 'reference', 'uz', 'bitik', 'gallery', 'icons', 'IconSheetKt');
  const found = fs.readdirSync(dir).filter(f => f.startsWith(dark ? 'IconsDark_' : 'IconsLight_') && f.endsWith('.png'));
  assert.equal(found.length, 1, `one picture in ${dir}, found: ${found}`);
  return fs.readFileSync(path.join(dir, found[0]));
}

/* For every cell: `ink`, how much the web's icon differs from its background, in whole pixels; `mass`, how much more or less ink
   the other picture has, in %; `moved`, the sum of all differences in % of the ink; `worst`, the largest one of a channel (of 255); `outside`,
   the same beyond the whole pixels of the icon's box, where nothing may be painted. */
const compare = (a, b, cells) => page.evaluate(async ([pngs, cells, C, ROW, INSET, DPR]) => {
  const [a, b] = await Promise.all(pngs.map(async png => {
    const i = new Image(); i.src = 'data:image/png;base64,' + png; await i.decode();
    const c = document.createElement('canvas'); c.width = i.width; c.height = i.height;
    const x = c.getContext('2d', { willReadFrequently: true }); x.drawImage(i, 0, 0);
    return (n) => x.getImageData(n % ROW * C, Math.floor(n / ROW) * C, C, C).data;
  }));
  return cells.map(({ cell: n, size, height }) => {
    const p = a(n), q = b(n), right = INSET + Math.round(size * DPR), bottom = INSET + Math.round(height * DPR), last = p.length - 4, r = { ink: 0, other: 0, sum: 0, worst: 0, outside: 0, background: 0 };          // the last pixel of a cell is background
    for (let i = 0; i < p.length; i++) {
      if (i % 4 === 3) continue;
      const d = Math.abs(p[i] - q[i]), k = i % 4;
      r.ink += Math.abs(p[i] - p[last + k]) / 765; r.other += Math.abs(q[i] - q[last + k]) / 765; r.sum += d / 765; r.worst = Math.max(r.worst, d);
      const x = (i >> 2) % C, y = Math.floor((i >> 2) / C);
      if (x < INSET || y < INSET || x >= right || y >= bottom) r.outside = Math.max(r.outside, d);
      if (i >= last) r.background = Math.max(r.background, d);
    }
    return { ink: r.ink, mass: (r.other / r.ink - 1) * 100, moved: r.sum / r.ink * 100, worst: r.worst, outside: r.outside, background: r.background };
  });
}, [[a.toString('base64'), b.toString('base64')], cells, CELL, ROW, INSET, DPR]);

/* Both sides are Skia on the processor, and 45 of the 51 icons are the same to the last bit. What is left is how it rounds the
   edges: Compose scales the outline first and the browser while it paints, so a pixel on an edge can be another shade. The most
   of it (Chromium 158, both themes): icons mass .07, moved .1, worst 43 (one pixel of the pencil); flags, where the browser
   paints stripes as rectangles and Compose as outlines, mass .6, moved 1.1, worst 31. The last test here shows that a quarter
   of a pixel, a line 5 % wider or a wrong cap is more than these limits in every icon that has them. */
const MASS = 1, MOVED = 1.5, WORST = 50;
const off = r => Math.abs(r.mass) > MASS || r.moved > MOVED || r.worst > WORST || r.outside > 0 || r.background > 0;

test('an icon comes from the page of today wherever that still draws it', () => {
  assert.deepEqual([...new Set(ALL.filter(p => !p.now).map(p => p.name))].sort(), ['Back', 'FlagGb', 'FlagKk', 'FlagRu', 'FlagUz', 'HomeClear', 'HomeNew', 'HomeOpen', 'HomeSearch', 'HomeSettings', 'Logo',
    'RowStar', 'SettingsChev', 'SettingsDiagnostics', 'SettingsLanguage', 'SettingsLicenses', 'SettingsPrivacy', 'Star', 'StarFilled', 'Tag', 'Trash', 'Warn', 'X']);
});

test('the sheet has the icons in the order of this file, and all of them', () => {
  const src = read('gallery', 'src', 'screenshotTest', 'kotlin', 'uz', 'bitik', 'gallery', 'icons', 'IconSheet.kt');
  assert.deepEqual([...src.matchAll(/^ {4}use\("(\w+)"/gm)].map(m => m[1]), PLACES.map(p => p[0]));
  assert.deepEqual([...new Set(PLACES.map(p => p[0]))].sort(), kotlinNames('BitikIcons').sort());
});

for (const dark of [false, true]) test(`every icon looks in Compose as in the browser (${dark ? 'dark' : 'light'})`, { timeout: 60000 }, async () => {
  const { cells, png } = await webSheet(dark), compose = composeSheet(dark);
  if (process.env.BITIK_OUT) fs.writeFileSync(path.join(process.env.BITIK_OUT, `icons-web-${dark ? 'dark' : 'light'}.png`), png);
  const seen = (await compare(png, compose, cells)).map((r, i) => ({ name: cells[i].name, size: cells[i].size, color: cells[i].color, on: cells[i].on, ...r }));
  if (process.env.BITIK_TABLE) console.table(seen.map(r => ({ ...r, ink: +r.ink.toFixed(1), mass: +r.mass.toFixed(2), moved: +r.moved.toFixed(2) })));
  for (const r of seen) assert.ok(r.ink > 15, `the browser drew nothing: ${JSON.stringify(r)}`);
  const bad = seen.filter(off);
  assert.equal(bad.length, 0, `differ from the web:\n${bad.map(r => JSON.stringify(r)).join('\n')}`);
});

test('a small change of an icon would be seen', { timeout: 60000 }, async () => {
  const same = await webSheet(false);
  const others = async css => (await compare(same.png, (await webSheet(false, css)).png, same.cells)).map((r, i) => ({ name: same.cells[i].name, ...r }));
  assert.deepEqual((await others('')).filter(r => r.worst > 0), [], 'the browser does not draw the same twice');
  const seen = async (css, icons) => { const rows = (await others(css)).filter(r => icons.includes(r.name)); assert.ok(rows.length >= icons.length); assert.deepEqual(rows.filter(r => !off(r)).map(r => r.name), [], css); };
  const flags = [...new Set(FLAGS.map(f => f[0]))], outlines = kotlinNames('BitikIcons').filter(n => !['Logo', 'RowStar', 'BarMore', 'Play'].includes(n));
  await seen('svg *{transform:translate(.1px,.1px)}', [...outlines, ...flags, 'Logo', 'RowStar', 'BarMore', 'Play']);          // moved by a quarter of a device pixel
  await seen('svg *{transform:scale(1.01)}', [...outlines, 'RowStar', 'Play']);
  await seen('svg path,svg circle,svg rect{stroke-width:2.1px!important}', outlines.filter(n => !['Back', 'FindPrev', 'FindNext', 'FindClose', 'Warn'].includes(n)));
  await seen('svg path{stroke-linecap:butt!important}', ['X', 'Chev', 'Back', 'Down', 'Search', 'Info', 'HomeSettings', 'FindNext', 'Trash', 'Warn']);
  await seen('svg path{stroke-linejoin:miter!important}', ['Star', 'Chev', 'Play', 'FindPrev', 'SettingsDiagnostics']);
  await seen('svg path{fill:currentColor!important}', ['Star', 'Trash', 'Moon', 'Folder']);
});

test('CSS that the comparison would lose is an error', { timeout: 60000 }, async () => {
  for (const rule of ['.h-logo{opacity:.9}', '.s-ic svg path{transform:rotate(3deg)}', '.vs-ic svg{rotate:90deg}', '.rr svg{filter:blur(1px)}', '.bk-flag{padding:1px}', '.vd-clr path{stroke-dasharray:2}']) {
    await assert.rejects(webSheet(false, '', rule), /which this comparison does not copy/, rule);
  }
});
