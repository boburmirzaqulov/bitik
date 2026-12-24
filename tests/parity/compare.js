#!/usr/bin/env node
'use strict';
/* Lays native renders over the web captures and judges them.
     node compare.js                         every pair of pairs.json
     node compare.js btn-primary             only these targets
     node compare.js --variant w360-light-t100-uz
     node compare.js --pairs other.json --web dir --native dir --out report.html
   pairs.json, one line per rebuilt piece:
     "btn-primary": "uz/bitik/gallery/ButtonShotsKt/BtnPrimary"
   = the folder and the preview function. Its @Preview names are the variants (w360-light-t100-uz …), so the picture of a
   variant is <folder>/<function>_<variant>_<hash>_0.png. Every variant targets.js lists for the target is expected; a piece
   that exists in fewer says so: { "shot": "…", "variants": ["w360-light-t100-uz"] }.
   Exit code: 0 no FAIL, 1 at least one FAIL (a missing picture is one), 2 nothing was compared. */
const fs = require('fs');
const path = require('path');
const png = require('./lib/png');
const { compare, RANK } = require('./lib/measure');
const { html } = require('./lib/report');
const T = require('./targets');

const DEFAULTS = { pairs: path.join(__dirname, 'pairs.json'), web: path.join(__dirname, 'out', 'web'), native: path.join(__dirname, '..', '..', 'gallery', 'src', 'screenshotTestDefaultDebug', 'reference'), out: path.join(__dirname, 'out', 'report.html') };

/** The one picture of a preview function in a variant. The hash in the name changes with the preview's parameters: an old
 *  picture may still lie beside the new one, and choosing for the engineer could mean judging the wrong one. */
function nativePicture(root, shot, variant) {
  const dir = path.join(root, path.dirname(shot)), fn = path.basename(shot);
  const re = new RegExp(`^${fn}_${variant}_[0-9a-f]+_0\\.png$`), hits = fs.existsSync(dir) ? fs.readdirSync(dir).filter(f => re.test(f)) : [];
  if (hits.length > 1) throw new Error(`${hits.length} pictures of ${fn} ${variant} (${hits.join(', ')}): delete the folder and render again`);
  if (!hits.length) throw new Error(`no picture ${path.join(path.dirname(shot), fn)}_${variant}_*.png: is there a @Preview(name = "${variant}"), and was it rendered?`);
  return path.join(dir, hits[0]);
}

function judge(target, variant, shot, dirs) {
  const r = { id: target + '.' + variant, target, variant, checks: [], verdict: 'FAIL', score: 0 }, fail = (name, e) => { r.checks.push({ name, verdict: 'FAIL', note: e.message }); };
  let sheet, base = path.join(dirs.web, target, variant);
  try { r.web = png.decode(fs.readFileSync(base + '.png')); sheet = JSON.parse(fs.readFileSync(base + '.json', 'utf8')); } catch (e) { fail('web capture', e.code === 'ENOENT' ? new Error('not captured: node capture.js ' + target) : e); }
  try { const f = nativePicture(dirs.native, shot, variant); r.nativePath = path.relative(dirs.native, f); r.native = png.decode(fs.readFileSync(f)); } catch (e) { fail('native render', e); }
  return r.checks.length ? r : Object.assign(r, compare(r.web, r.native, sheet));
}

function run(argv) {
  const o = { ...DEFAULTS }, ids = [], only = [];
  for (let i = 0; i < argv.length; i++) {
    const m = /^--(pairs|web|native|out|variant)$/.exec(argv[i]);
    if (!m) { if (argv[i].startsWith('--')) throw new Error('unknown option ' + argv[i]); ids.push(argv[i]); continue; }
    const v = argv[++i]; if (!v) throw new Error(argv[i - 1] + ' needs a value'); if (m[1] === 'variant') only.push(v); else o[m[1]] = v;
  }
  const pairs = JSON.parse(fs.readFileSync(o.pairs, 'utf8')), results = [];
  for (const id of ids) if (!(id in pairs)) throw new Error(`"${id}" is not in ${path.basename(o.pairs)}`);
  for (const [target, entry] of Object.entries(pairs)) {
    if (ids.length && !ids.includes(target)) continue;
    if (!T.TARGETS[target]) throw new Error(`${path.basename(o.pairs)}: targets.js has no "${target}"`);
    const all = T.variantsOf(T.TARGETS[target]).map(T.variantId), { shot, variants = all } = typeof entry === 'string' ? { shot: entry } : entry;
    if (!shot || !variants.length) throw new Error(`${path.basename(o.pairs)}: "${target}" names no preview or no variant`);
    for (const v of variants) { if (!all.includes(v)) throw new Error(`${target}: targets.js does not capture the variant ${v}`); if (!only.length || only.includes(v)) results.push(judge(target, v, shot, o)); }
  }
  if (!results.length) throw new Error('nothing to compare: ' + (Object.keys(pairs).length ? 'no pair fits the filter' : path.basename(o.pairs) + ' is empty'));
  results.sort((a, b) => RANK[b.verdict] - RANK[a.verdict] || a.score - b.score);
  fs.mkdirSync(path.dirname(o.out), { recursive: true });
  fs.writeFileSync(o.out, html(results, 'Bitik: web and native side by side'));
  for (const r of results) {
    console.log(`${r.verdict.padEnd(6)} ${String(r.score).padStart(3)}  ${r.target} ${r.variant}`);
    for (const c of r.checks) if (c.verdict !== 'PASS' || c.blind) console.log(`         ${c.blind ? 'look' : c.verdict} ${c.name}: ${[c.web && 'web ' + c.web, c.native && 'native ' + c.native, c.delta && 'difference ' + c.delta, c.note].filter(Boolean).join('; ')}`);
  }
  const n = v => results.filter(r => r.verdict === v).length;
  console.log(`${results.length} pairs: ${n('PASS')} PASS, ${n('REVIEW')} REVIEW, ${n('FAIL')} FAIL. ${path.relative(process.cwd(), o.out)}`);
  return n('FAIL') ? 1 : 0;
}

if (require.main === module) { try { process.exitCode = run(process.argv.slice(2)); } catch (e) { console.error('compare: ' + e.message); process.exitCode = 2; } }
module.exports = { run };
