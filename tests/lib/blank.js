'use strict';
/* Our web files as the package has them, without their comments: build.sh does it with tools/blank_comments.py, and so do the tests that compare web/ with assets/. */
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const TOOL = path.join(__dirname, '..', '..', 'tools', 'blank_comments.py');

/** The tool on these files, which it rewrites. */
function blankFiles(files) {
  const r = spawnSync('python3', [TOOL, ...files], { encoding: 'utf8' });
  if (r.error || r.status) throw new Error(r.error ? 'python3: ' + r.error.message : r.stderr.trim().split('\n').pop());
}
/** The same for texts, {name: text} in and out; the ending of a name tells what it is. */
function blank(texts) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'bitik-comments-')), names = Object.keys(texts), at = n => path.join(dir, n);
  try {
    for (const n of names) fs.writeFileSync(at(n), texts[n]);
    blankFiles(names.map(at));
    return Object.fromEntries(names.map(n => [n, fs.readFileSync(at(n), 'utf8')]));
  } finally { fs.rmSync(dir, { recursive: true, force: true }); }
}
module.exports = { blank, blankFiles };
