#!/usr/bin/env node
'use strict';
/* Lays the native pictures over the web captures and judges them. Usually started by run.js, which first captures and renders.
     node compare.js                       every target with native: true in targets.js
     node compare.js btn-primary           only these targets
     node compare.js --variant w360-light-t100-uz
     node compare.js --demo                the tool's own test pieces instead
     node compare.js --large-text          also the optional variants at 200 % (130 % is always compared)
     node compare.js --phone               also the optional variants at other densities: the owner's phone and the commonest one; with both, also 130 and 200 % on those two
   Nothing maps a target to its preview: the preview of btn-primary is fun BtnPrimary() in the package uz.bitik.gallery.parity.
   Exit code: 0 all PASS (or accepted), 1 a FAIL or a REVIEW nobody has accepted, 2 nothing was judged. */
const fs = require('fs');
const path = require('path');
const png = require('./lib/png');
const { compare } = require('./lib/measure');
const { html } = require('./lib/report');
const { accept, entry, pieceHash, pictureHash } = require('./lib/accept');
const fresh = require('./lib/fresh');
const T = require('./targets');

const PACKAGE = path.join('uz', 'bitik', 'gallery', 'parity'), REFERENCE = path.join(fresh.ROOT, 'gallery', 'src', 'screenshotTestDefaultDebug', 'reference');
const DEFAULTS = { web: path.join(__dirname, 'out', 'web'), native: REFERENCE, out: path.join(__dirname, 'out', 'report.html'), accepted: path.join(__dirname, 'accepted.json'), stamp: path.join(__dirname, 'out', 'render.json') };
const ORDER = ['FAIL', 'REVIEW', 'ACCEPTED', 'NOT COMPARABLE', 'PASS'];

/** The native pictures by preview and variant: { BtnPrimary: { 'w360-light-t100-uz': [file, …] } }, and the files whose name says neither. */
function nativePictures(root, demo) {
  const base = path.join(root, PACKAGE, demo ? 'demo' : ''), shots = {}, odd = [];
  for (const dir of fs.existsSync(base) ? fs.readdirSync(base).filter(d => /Kt$/.test(d)).sort() : []) for (const f of fs.readdirSync(path.join(base, dir)).sort()) {
    if (!f.endsWith('.png')) continue;
    const m = /^([A-Za-z0-9]+)_([a-z0-9-]+)_[0-9a-f]+_0\.png$/.exec(f); if (!m) { odd.push(path.join(dir, f)); continue; }
    ((shots[m[1]] = shots[m[1]] || {})[m[2]] = shots[m[1]][m[2]] || []).push(path.join(base, dir, f));
  }
  return { shots, odd };
}

function judge(target, variant, files, o, stamp) {
  const r = { id: target + '.' + variant, target, variant, checks: [], verdict: 'FAIL', score: 0 }, fail = (name, note) => r.checks.push({ name, verdict: 'FAIL', note });
  const base = path.join(o.web, target, variant); let sheet = null;
  try {
    sheet = JSON.parse(fs.readFileSync(base + '.json', 'utf8')); const stale = sheet.made !== o.webHash(target);
    // an optional variant that the capture could not photograph: it left the reason in the place of the sheet
    if (sheet.cannotCapture && !stale) { fail('web capture', 'the web piece could not be photographed: ' + sheet.cannotCapture); return r; }
    r.web = png.decode(fs.readFileSync(base + '.png'));
    if (sheet.target !== target || !sheet.variant || sheet.variant.id !== variant) fail('web capture', `the sheet in this place is of ${sheet.target} ${sheet.variant && sheet.variant.id}`);
    else if (stale) fail('web capture', 'stale: web/ or the capture tool has changed since: node capture.js ' + target);
    else if (sheet.picture.px[0] !== r.web.w || sheet.picture.px[1] !== r.web.h) fail('web capture', 'picture and sheet do not belong together: capture again');
    // large text: Android's versions enlarge differently, and the previews have the sizes of one of them
    else if (T.isLargeText(variant) && !(sheet.textSizes && sheet.textSizes.android === T.ANDROID && sheet.textSizes.sp14)) fail('web capture', `the page had ${sheet.textSizes ? 'the text sizes of Android ' + sheet.textSizes.android + (sheet.textSizes.sp14 ? '' : ', and did not take them') : 'no text sizes of a phone'}; the previews have those of Android ${T.ANDROID}`);
  } catch (e) { fail('web capture', e.code === 'ENOENT' ? 'not captured: node capture.js ' + target : e.message); }
  if (sheet) r.browser = sheet.browser;
  if (sheet && sheet.notComparable) { r.verdict = 'NOT COMPARABLE'; r.checks = [{ name: 'web capture', verdict: 'LOOK', note: sheet.notComparable }]; return r; }
  if (!files || !files.length) fail('native render', `no picture: is there a fun ${T.previewName(target)}() with @Preview(name = "${variant}")?`);
  else if (files.length > 1) fail('native render', `${files.length} pictures of this preview (${files.map(f => path.basename(path.dirname(f)) + '/' + path.basename(f)).join(', ')}): two functions of one name, or an old picture: run.js`);
  else {
    r.nativePath = path.relative(o.native, files[0]);
    try { r.native = png.decode(fs.readFileSync(files[0])); } catch (e) { fail('native render', e.message); }
    if (stamp && stamp.pictures[r.nativePath] !== fresh.fileHash(files[0])) fail('native render', 'stale: this picture did not come from the last run.js');
  }
  if (r.checks.length) return r;
  r.hashes = { native: pictureHash(r.native), piece: pieceHash(sheet) };
  return Object.assign(r, compare(r.web, r.native, sheet));
}

function run(argv, roots = {}) {
  const o = { ...DEFAULTS, ...roots }, ids = [], only = [];
  for (let i = 0; i < argv.length; i++) {
    const m = /^--(web|native|out|accepted|stamp|variant)$/.exec(argv[i]);
    if (argv[i] === '--demo') o.demo = true; else if (argv[i] === '--large-text') o.largeText = true; else if (argv[i] === '--phone') o.phone = true;
    else if (!m) { if (argv[i].startsWith('--')) throw new Error('unknown option ' + argv[i]); ids.push(argv[i]); }
    else { const v = argv[++i]; if (!v) throw new Error(argv[i - 1] + ' needs a value'); if (m[1] === 'variant') only.push(v); else o[m[1]] = v; }
  }
  for (const id of ids) if (!T.TARGETS[id]) throw new Error(`no target "${id}" in targets.js`);
  const why = fresh.staleNative(o.stamp, o.root); if (why) throw new Error(`stale: ${why}. Start node tests/parity/run.js${o.demo ? ' --demo' : ''}, it renders and compares`);
  const stamp = JSON.parse(fs.readFileSync(o.stamp, 'utf8')); o.webHash = o.webHash || fresh.webHash;
  const list = o.demo ? T.DEMO : Object.keys(T.TARGETS).filter(id => T.TARGETS[id].native), { shots, odd } = nativePictures(o.native, o.demo), results = [], left = [];
  for (const id of list) {
    if (ids.length && !ids.includes(id)) { left.push(`${id}: left out on the command line`); continue; }
    const mine = shots[T.previewName(id)] || {}, all = T.variantsOf(T.TARGETS[id], o).map(T.variantId), out = [], on = option => option.split(' ').every(k => k === '--phone' ? o.phone : o.largeText);
    if (T.TARGETS[id].oneSize) left.push(`${id}: at 100 % only (${T.TARGETS[id].oneSize})`);
    // (the demo's pieces are copied by hand, most of them only in Uzbek, all at 100 %: a variant in another language or at another text size that has no picture is left out there)
    for (const v of all) if (!only.length || only.includes(v)) { if (o.demo && !mine[v] && (!/-uz$/.test(v) || T.isLargeText(v))) { out.push(v); continue; } results.push(judge(id, v, mine[v], o, stamp)); } else out.push(v);
    if (out.length) left.push(`${id}: ${out.join(', ')}`);
    // a picture of an optional variant waits for its option; with the option on, the target must have the variant
    const order = T.variantsOf(T.TARGETS[id], { largeText: true, phone: true }).map(T.variantId), waits = Object.keys(mine).filter(v => !all.includes(v) && T.optionOf(v) && !on(T.optionOf(v))).sort((a, b) => order.indexOf(a) - order.indexOf(b));
    for (const option of ['--large-text', '--phone', '--large-text --phone']) { const l = waits.filter(v => T.optionOf(v) === option); if (l.length) left.push(`${id}: ${l.join(', ')} (only with ${option})`); }
    for (const v of Object.keys(mine).filter(v => !all.includes(v) && !waits.includes(v))) results.push({ id: id + '.' + v, target: id, variant: v, verdict: 'FAIL', score: 0, checks: [{ name: 'native render', verdict: 'FAIL', note: `targets.js does not have this variant for the target (${T.isLargeText(v) ? 'it says oneSize' : 'is it missing in langs'}?)` }] });
  }
  // the other way round: a preview that stands for nothing would never be looked at
  const known = new Map(Object.keys(T.TARGETS).map(id => [T.previewName(id), id]));
  if (!ids.length && !only.length) {
    for (const name of Object.keys(shots)) if (!list.includes(known.get(name))) results.push({ id: name, target: known.get(name) || name, variant: '', verdict: 'FAIL', score: 0, checks: [{ name: 'preview', verdict: 'FAIL', note: known.has(name) ? `there is a fun ${name}(), but targets.js does not say native: true for ${known.get(name)}` : `fun ${name}() is not named after any target of targets.js` }] });
    for (const f of odd) results.push({ id: f, target: f, variant: '', verdict: 'FAIL', score: 0, checks: [{ name: 'preview', verdict: 'FAIL', note: 'the name of the picture does not say preview and variant: does its @Preview have a name from targets.js, without dots?' }] });
  }
  if (!results.length) throw new Error('nothing to compare: ' + (list.length ? 'nothing fits the filter' : 'no target has native: true yet'));
  const notes = accept(results, JSON.parse(fs.readFileSync(o.accepted, 'utf8')), T.TARGETS);
  results.sort((a, b) => ORDER.indexOf(a.verdict) - ORDER.indexOf(b.verdict) || a.score - b.score);
  const web = o.demo ? [] : Object.keys(T.TARGETS).filter(id => !T.TARGETS[id].native); if (web.length) left.push(`${web.length} targets are still web only: ${web.join(', ')}`);
  fs.mkdirSync(path.dirname(o.out), { recursive: true });
  // which browser drew the web side: two builds smooth letters differently, and a report should say whose it is
  const browsers = [...new Set(results.map(r => r.browser).filter(Boolean))].sort().join(' and ') || 'an unknown browser';
  fs.writeFileSync(o.out, html(results, 'Bitik: web and native side by side', left, notes, browsers));
  for (const r of results) {
    if (r.verdict === 'PASS') { console.log(`PASS   ${String(r.score).padStart(3)}  ${r.target} ${r.variant}`); continue; }
    console.log(`${r.verdict.padEnd(6)} ${String(r.score).padStart(3)}  ${r.target} ${r.variant}${r.reason ? ': ' + r.reason : ''}`);
    for (const c of r.checks) if (c.verdict !== 'PASS') console.log(`         ${c.verdict} ${c.name}: ${[c.web && 'web ' + c.web, c.native && 'native ' + c.native, c.delta && 'difference ' + c.delta, c.note].filter(Boolean).join('; ')}`);
    if (r.verdict === 'REVIEW') console.log(`         look at it in the report; if it is right, for accepted.json: ${JSON.stringify(entry(r))}`);
  }
  for (const n of notes) console.log('NOTE   ' + n);
  for (const l of left) console.log('NOT COMPARED  ' + l);
  const n = v => results.filter(r => r.verdict === v).length;
  console.log(`${results.length} pairs: ${ORDER.slice().reverse().map(v => `${n(v)} ${v}`).join(', ')}. ${path.relative(process.cwd(), o.out)}`);
  console.log('web pictures by ' + browsers);
  // which Android the pairs at another font size stand for: on the web side the sheets say it (judge refuses others), the previews have Compose's own table
  if (results.some(r => T.isLargeText(r.variant))) console.log(`large text: both sides with the text sizes of Android ${T.ANDROID} and later (web: tests/fixtures/font-scale.json; native: Compose's own table, the same numbers)`);
  if (n('NOT COMPARABLE') === results.length) throw new Error('nothing was judged');
  return n('FAIL') || n('REVIEW') ? 1 : 0;
}

if (require.main === module) { try { process.exitCode = run(process.argv.slice(2)); } catch (e) { console.error('compare: ' + e.message); process.exitCode = 2; } }
module.exports = { run, PACKAGE, REFERENCE, DEFAULTS };
