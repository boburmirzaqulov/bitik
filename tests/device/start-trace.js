'use strict';
/* MEASUREMENT ONLY, never to be merged. Why "Cold start with a PDF, full lists" takes longer than in 3.12.4: the steps of each start, and
   other ways of doing them, all in one package and measured in turns (StartTrace.kt; the intent says which). Every start has the same data
   and the same machine a minute apart, so the differences in the table are taken pair by pair within a turn, which is much finer than two medians.
     node tests/device/start-trace.js --rounds 6 before.apk after.apk */
const fs = require('node:fs');
const path = require('node:path');
const { parseArgs } = require('node:util');
const d = require('./lib/device');
const st = require('./start-time');

const VARIANTS = {
  0: 'as it is', 8: 'as it is, once more: what differs from the line above is noise', 1: 'no rehearsal', 2: 'the page does not wait for the answer to a change',
  3: 'the first write to the database (and the second file) 8 s after the change', 4: 'the database is not read while the WebView starts, only when the page asks',
  5: 'without the store at all: the page on its localStorage', 6: 'the recent list is written 0.3 s after the first page is on the screen', 7: '1, 3 and 6 together',
  9: 'A: the page builds no Home', 10: 'B: the page says that it is ready at once, not from a timer', 11: 'C: A and B'
};
const ALL = [0, 8, 9, 10, 11], TURNS = 4;          // 1 to 7 were measured before (2ac613c)

/** Four turns of all variants a round, each time beginning elsewhere and every other time backwards. */
function order(round) {
  return Array.from({ length: TURNS }, (_, k) => { const at = (round * TURNS + k) * 2 % ALL.length, l = [...ALL.slice(at), ...ALL.slice(0, at)]; return k % 2 ? l.reverse() : l; }).flat();
}

/** { step: ms from the start } of one start. A step that happens again gets a number: "write<", "write< 2"... */
function read(log, t0) {
  const steps = {}, add = (name, ms) => { let n = name, i = 1; while (n in steps) n = `${name} ${++i}`; steps[n] = Math.round(ms - t0); };
  for (const l of log.split(/\r?\n/)) {
    const one = l.match(/^trace (\S+) (\d+)$/), page = l.match(/^trace-page (.*)$/);
    if (one) add(one[1], +one[2]);
    if (page) { const w = page[1].trim().split(' '); for (let i = 0; i + 1 < w.length; i += 2) add(w[i], +w[i + 1]); }
  }
  return steps;
}

const num = (s, sign) => s ? `${sign && s.median > 0 ? '+' : ''}${s.median.toFixed(0)}` : '–';
const range = s => s ? ` (${s.q1.toFixed(0)}…${s.q3.toFixed(0)})` : '';
const line = c => `| ${c.join(' | ')} |`;

const value = (s, k) => k in s ? s[k] : s.steps[k] ?? NaN;

function report(samples) {
  const before = samples.filter(s => s.apk === 'before'), after = samples.filter(s => s.apk === 'after');
  const turnOf = new Map();          // sample -> its turn: each holds every variant once
  for (const v of ALL) after.filter(s => s.variant === v).forEach((s, i) => turnOf.set(s, i));
  const base = new Map(after.filter(s => s.variant === 0).map(s => [turnOf.get(s), s]));
  const pairs = (v, k) => st.stats(after.filter(s => s.variant === v && base.has(turnOf.get(s))).map(s => value(s, k) - value(base.get(turnOf.get(s)), k)).filter(Number.isFinite));
  const all = (l, k) => st.stats(l.map(s => value(s, k)).filter(Number.isFinite));
  const out = ['### Cold start with a PDF, full lists', '', 'Median (quartiles) in ms. "Against 0": the differences of pairs within one turn, their median and quartiles.', '',
    line(['', 'starts', 'usable', 'against 0', 'first frame', 'against 0', 'page-ready', 'against 0', 'page drawn', 'against 0']), line(Array(10).fill('---')),
    line(['before', before.length, num(all(before, 'usable')) + range(all(before, 'usable')), '', num(all(before, 'frame')) + range(all(before, 'frame')), '', '', '', '', ''])];
  for (const v of ALL) {
    const l = after.filter(s => s.variant === v), u = all(l, 'usable'), f = all(l, 'frame'), more = k => [num(all(l, k)) + range(all(l, k)), v ? num(pairs(v, k), true) + range(pairs(v, k)) : ''], du = v ? pairs(v, 'usable') : null, df = v ? pairs(v, 'frame') : null;
    out.push(line([`${v}: ${VARIANTS[v]}`, l.length, num(u) + range(u), v ? num(du, true) + range(du) : '', num(f) + range(f), v ? num(df, true) + range(df) : '', ...more('page-ready'), ...more('page')]));
  }
  const at = (v, step) => st.stats(after.filter(s => s.variant === v).map(s => s.steps[step] ?? null));
  const names = [...new Set(after.flatMap(s => Object.keys(s.steps)))].map(n => [n, st.stats(after.map(s => s.steps[n] ?? null)).median]).sort((a, b) => a[1] - b[1]).map(x => x[0]);
  out.push('', '### The steps, ms after the start (median)', '', '"<" begins, ">" ends; "js" is the page. A number: the second, third... of its kind.', '', line(['step', ...ALL]), line(['---', ...ALL.map(() => '---:')]));
  for (const n of names) out.push(line([n.replace(/</g, '&lt;'), ...ALL.map(v => num(at(v, n)))]));
  return out.join('\n');
}

async function main() {
  const { values: o, positionals: files } = parseArgs({ allowPositionals: true, options: { rounds: { type: 'string', default: '6' }, compile: { type: 'string' } } });
  if (files.length !== 2 || !(+o.rounds >= 1) || (o.compile && !/^[a-z-]+$/.test(o.compile))) throw new Error('usage: start-trace.js [--rounds N] [--compile MODE] before.apk after.apk');
  const use = st.signAlike(files, path.join(d.OUT, 'start-time-apks')), began = Date.now();
  const apks = files.map((f, i) => ({ label: ['before', 'after'][i], file: use[i], bytes: fs.statSync(f).size })), samples = [];
  const save = (env, text) => { fs.mkdirSync(d.OUT, { recursive: true }); fs.writeFileSync(path.join(d.OUT, 'start-trace.json'), JSON.stringify({ env, compile: o.compile || null, samples, text }, null, 1)); };
  const r = await st.run({ apks, rounds: +o.rounds, compile: o.compile, trace: { read, order, before: 4 } });
  samples.push(...r.samples);
  const cores = d.sh('nproc', { allowFail: true }).trim();
  const text = `${report(samples)}\n\nBefore: ${apks[0].version}, after: ${apks[1].version}. API ${r.env.sdk}, WebView ${r.env.webview}, ${cores} cores, compiled: ${o.compile || 'as installed'}, ${o.rounds} rounds, ${((Date.now() - began) / 60000).toFixed(1)} min.\n`;
  save({ ...r.env, cores }, text);
  console.log(text);
  if (process.env.GITHUB_STEP_SUMMARY) fs.appendFileSync(process.env.GITHUB_STEP_SUMMARY, text);
}

module.exports = { read, order, report, ALL };
if (require.main === module) main().catch(e => { console.error(e); process.exitCode = 1; });
