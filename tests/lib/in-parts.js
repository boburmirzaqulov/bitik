'use strict';
/* `npm test` in several parts at the same time, for a machine that has room for it:  node lib/in-parts.js 2
   The files are those of the "test" script in package.json, and node itself deals them out (--test-shard), so none is left out or run twice. A part's output is
   shown when the part is done, not mixed with another's. Fails if one part fails, and also if a part says nothing of how many tests it ran. */
const { spawn } = require('child_process'), path = require('path');
const root = path.join(__dirname, '..'), parts = Number(process.argv[2] || 2);
const [node, flag, ...rest] = require('../package.json').scripts.test.split(' ');
if (node !== 'node' || flag !== '--test' || !(parts >= 1 && parts <= 8)) throw new Error('package.json: "test" is not `node --test …`, or no such number of parts');
for (const f of rest.filter(a => !a.startsWith('-'))) if (!require('fs').existsSync(path.join(root, f))) throw new Error('package.json names a test that is not there: ' + f);      // node would leave it out without a word
const run = i => new Promise(done => {
  const p = spawn(process.execPath, ['--test', `--test-shard=${i}/${parts}`, ...rest], { cwd: root }), out = [];
  p.stdout.on('data', d => out.push(d)); p.stderr.on('data', d => out.push(d));
  p.on('close', code => {
    const text = Buffer.concat(out).toString(), count = w => Number((text.match(new RegExp(`^(?:#|ℹ) ${w} (\\d+)$`, 'm')) || [])[1] ?? NaN);
    console.log(`\n===== part ${i} of ${parts} =====\n${text}`);
    done({ i, code, tests: count('tests'), pass: count('pass'), fail: count('fail') });
  });
});
(async () => {
  const all = await Promise.all(Array.from({ length: parts }, (_, i) => run(i + 1)));
  for (const r of all) console.log(`part ${r.i}: ${r.tests} tests, ${r.pass} passed, ${r.fail} failed, exit ${r.code}`);
  console.log(`together: ${all.reduce((n, r) => n + r.tests, 0)} tests`);
  process.exitCode = all.every(r => r.code === 0 && r.tests > 0) ? 0 : 1;
})();
