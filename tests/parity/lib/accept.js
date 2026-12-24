'use strict';
/* Acceptances (accepted.json): a REVIEW that a person has looked at and found right.
   They are made on one machine and have to hold on another, whose browser smooths letters a little differently. So an entry is
   not tied to the web picture, but to
     native   the hash of the native picture: the renderer gives the same bytes everywhere;
     piece    the hash of what the web side SAYS the piece is: texts, colours, fonts, paddings, shadows, drawings. Another
              browser build says the same; another web piece does not. (Measured places are left out: they are the browser's.);
     checks   the checks it is about, each with a ceiling for its number (a list where the check has several), or "look" for
              one that has no number.
   Nothing else is covered: with the native picture fixed, whatever changes on the web side shows as a larger number or as another
   check, and both void the acceptance. A FAIL cannot be accepted. */
const crypto = require('crypto');
const png = require('./png');

const sha = (...p) => { const h = crypto.createHash('sha256'); for (const x of p) h.update(x); return h.digest('hex').slice(0, 16); };
/** The hash of what a picture shows (not of its file: another compression is the same picture). */
const pictureHash = i => sha(`${i.w}x${i.h}`, i.data);

const SAYS = ['el', 'padding', 'border', 'radius', 'background', 'opacity', 'shadow', 'filter', 'outline', 'minWidth', 'minHeight', 'position', 'font', 'textAlign', 'whiteSpace', 'ellipsis', 'maxLines', 'input', 'color', 'svg'];
function pieceHash(sheet) {
  const flat = s => s.replace(/\s+/g, ''), of = n => [SAYS.map(k => n[k] === undefined ? null : typeof n[k] === 'string' ? flat(n[k]) : n[k]), n.backgroundImage ? flat(n.backgroundImage.image) : null, flat((n.text || []).map(t => t.text).join('')), (n.children || []).map(of)];
  return sha(JSON.stringify([sheet.behind, of(sheet.spec)]));
}

const list = v => [].concat(v), open = r => r.checks.filter(c => c.verdict === 'REVIEW');
/* Room above the measured number, for another browser: a quarter of the way from "pass" to "fail" */
const ceiling = c => { if (c.blind || c.value === undefined) return 'look'; const l = list(c.limit), v = list(c.value).map((x, i) => Math.ceil(Math.min(l[i].review, Math.max(l[i].pass, x + (l[i].review - l[i].pass) / 4)) * 1000 - 1e-6) / 1000); return Array.isArray(c.value) ? v : v[0]; };
/** The entry that would accept this pair, its reason still to be written. */
const entry = r => ({ target: r.target, variant: r.variant, reason: '', native: r.hashes.native, piece: r.hashes.piece, checks: Object.fromEntries(open(r).map(c => [c.name, ceiling(c)])) });

const covers = (c, max) => c.blind || c.value === undefined ? max === 'look' : max !== 'look' && list(max).length === list(c.value).length && list(c.value).every((v, i) => v <= list(max)[i] + 1e-9);
function validate(a, targets) {
  const max = a.checks && Object.values(a.checks);
  if (!targets[a.target] || !a.variant || !(a.reason || '').trim() || !a.native || !a.piece || !max || !max.length || !max.every(m => m === 'look' || (list(m).length && list(m).every(Number.isFinite)))) throw new Error(`accepted.json: an entry needs a known target, variant, reason, native, piece and checks (each with a number or "look"): ${JSON.stringify(a)}`);
}
/** Turns the REVIEWs that are accepted into ACCEPTED; says what became of the other entries. */
function accept(results, entries, targets) {
  const notes = [], seen = new Set();
  for (const a of entries) {
    validate(a, targets); const name = `${a.target} ${a.variant}`; if (seen.has(name)) throw new Error(`accepted.json: two entries for ${name}`); seen.add(name);
    const r = results.find(x => x.target === a.target && x.variant === a.variant); if (!r) continue;
    if (r.verdict === 'PASS') { notes.push(`${name} passes with this browser: if it does on CI too, remove it from accepted.json`); continue; }
    if (r.verdict === 'FAIL') { notes.push(`${name} fails: accepted.json has no say in that`); continue; }
    if (r.verdict !== 'REVIEW') continue;
    const bare = open(r).filter(c => !Object.hasOwn(a.checks, c.name) || !covers(c, a.checks[c.name]));
    const why = r.hashes.native !== a.native ? 'the native picture has changed' : r.hashes.piece !== a.piece ? 'the web piece has changed' : bare.length ? bare.map(c => Object.hasOwn(a.checks, c.name) ? `${c.name} is now ${list(c.value === undefined ? 'without a number' : c.value).map(v => typeof v === 'number' ? Math.round(v * 1000) / 1000 : v).join(', ')}, accepted was up to ${list(a.checks[c.name]).join(', ')}` : `it does not name ${c.name}`).join('; ') : null;
    if (why) notes.push(`${name}: its acceptance ("${a.reason}") is void: ${why}`); else { r.verdict = 'ACCEPTED'; r.reason = a.reason; }
  }
  return notes;
}
module.exports = { accept, entry, pieceHash, pictureHash };
