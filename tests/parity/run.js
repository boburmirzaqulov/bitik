#!/usr/bin/env node
'use strict';
/* The one command: builds the web app's assets, captures the web pieces, renders the previews, compares.
     node tests/parity/run.js                  every target with native: true
     node tests/parity/run.js btn-primary      only these targets
     node tests/parity/run.js --demo           the tool's own test pieces (needs the app's fonts in :core:design)
     node tests/parity/run.js --large-text     also the optional variants at 200 % (130 % is always compared; Android 15's text sizes on both sides)
     node tests/parity/run.js --phone          also the optional variants at other densities (the owner's phone, 394 dp at 3.25 px per dp; 360 dp at 3); with both, also 130 and 200 % on those two
     … --keep-web                              do not build and capture again (compare.js refuses captures that are too old)
   PARITY_GRADLE is the Gradle command, started in the project's folder; without it ./gradlew.
   The old native pictures are deleted first: a deleted preview must not live on as a picture. */
const fs = require('fs');
const path = require('path');
const { spawnSync } = require('child_process');
const fresh = require('./lib/fresh');
const T = require('./targets');
const { run, PACKAGE, DEFAULTS } = require('./compare');

const TASK = ':gallery:updateDebugScreenshotTestDefaultTestSuite', FONT = 'core/design/src/main/res/font/golos_text_semibold.ttf';
function step(what, cmd, args) {
  console.log(`\n== ${what}`); const t0 = Date.now(), r = spawnSync(cmd, args, { cwd: fresh.ROOT, stdio: 'inherit' });
  if (r.error || r.status !== 0) throw new Error(`${what}: ${r.error ? r.error.message : 'ended with ' + r.status}`);
  console.log(`== ${((Date.now() - t0) / 1000).toFixed(0)} s`);
}
function main(argv) {
  const keep = argv.includes('--keep-web'), demo = argv.includes('--demo'), rest = argv.filter(a => a !== '--keep-web'), ids = rest.filter((a, i) => !a.startsWith('--') && rest[i - 1] !== '--variant');
  // the demo's pieces are copied by hand at 100 % (two of them in the other languages too): only that size is captured and compared,
  // unless the caller names variants
  if (demo && !rest.includes('--variant')) for (const v of T.variantsOf({ oneSize: 'demo', langs: [...new Set(T.DEMO.flatMap(id => T.TARGETS[id].langs || []))] }).map(T.variantId)) rest.push('--variant', v);
  if (demo && !fs.existsSync(path.join(fresh.ROOT, FONT))) throw new Error(`the demo needs the app's fonts, and ${FONT} is not there: every text would differ`);
  const list = (demo ? T.DEMO : Object.keys(T.TARGETS).filter(id => T.TARGETS[id].native)).filter(id => !ids.length || ids.includes(id));
  if (!list.length) throw new Error('nothing to compare: no target has native: true yet (see README.md; --demo shows how it works)');
  if (!keep) {
    step('web app', 'bash', ['build.sh', '--assets']);
    step('web pictures', process.execPath, [path.join(__dirname, 'capture.js'), ...list, ...rest.filter((a, i) => a === '--large-text' || a === '--phone' || a === '--variant' || rest[i - 1] === '--variant')]);
  }
  const mine = path.join(DEFAULTS.native, PACKAGE), sources = fresh.nativeHash(), [gradle, ...args] = (process.env.PARITY_GRADLE || './gradlew').split(/\s+/).filter(Boolean);
  fs.rmSync(DEFAULTS.stamp, { force: true }); for (const f of fs.existsSync(mine) ? fs.readdirSync(mine) : []) if (f !== '.gitignore') fs.rmSync(path.join(mine, f), { recursive: true });
  step('native pictures', gradle, [...args, TASK, '--rerun']);          // --rerun: Gradle does not count the deleted pictures as a change
  if (fresh.nativeHash() !== sources) throw new Error('the sources changed while they were rendered: start again');
  if (!fresh.writeStamp(DEFAULTS.stamp, DEFAULTS.native)) throw new Error('the render left no picture');
  console.log('\n== comparison');
  return run(rest);
}
if (require.main === module) { try { process.exitCode = main(process.argv.slice(2)); } catch (e) { console.error('run: ' + e.message); process.exitCode = 2; } }
