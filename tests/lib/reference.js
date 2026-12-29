'use strict';
/* tests/parity/reference/: the last web page that had the home page, Settings and Diagnostics on it, with the scripts it loads, as they were on
   the day the native ones became the only ones. No part of the app: nothing of it is in the package (tests/check_package.py). It is there because
   the native screens are held to it: their pictures (tests/parity), the values in tests/fixtures and the design tokens (:core:design).
   It is frozen. What it takes from today's web/ are the words (i18n-dict.js, which the native screens read too), the fonts and the libraries.
   How a look or a rule is changed on purpose: tests/parity/README.md, "The reference".
     node tests/lib/reference.js      writes FROZEN again, after such a change */
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const ROOT = path.join(__dirname, '..', '..');
const DIR = path.join(ROOT, 'tests', 'parity', 'reference'), FROZEN = path.join(DIR, 'FROZEN');
const read = f => fs.readFileSync(path.join(DIR, f), 'utf8');
const names = () => fs.readdirSync(DIR).filter(f => f !== 'FROZEN').sort();

/** One line for each file, as sha256sum writes it. */
const sums = () => names().map(f => crypto.createHash('sha256').update(read(f)).digest('hex') + '  ' + f + '\n').join('');
/** null, or what is not as it was frozen. */
function changed() {
  const was = fs.existsSync(FROZEN) ? fs.readFileSync(FROZEN, 'utf8') : '', is = sums();
  if (was === is) return null;
  const [a, b] = [was, is].map(s => new Map(s.split('\n').filter(Boolean).map(l => l.split('  ').reverse())));
  return [...new Set([...a.keys(), ...b.keys()])].filter(f => a.get(f) !== b.get(f)).join(', ') || 'FROZEN';
}
/** What the browser gets for an address (its path) when the reference is open; null: the file is the app's own (fonts, libraries). */
function serve(pathname) {
  const f = pathname.slice(1) || 'index.html';
  if (f === 'i18n.js') return fs.readFileSync(path.join(ROOT, 'web', 'i18n-dict.js'), 'utf8') + read('i18n-core.js');
  return names().includes(f) ? read(f) : null;
}

module.exports = { DIR, read, names, changed, serve };
if (require.main === module) { fs.writeFileSync(FROZEN, sums()); console.log('frozen: ' + names().join(', ')); }
