'use strict';
/* Is a picture still a picture of the present code? Every picture is tied to a hash of what it was made from. File times
   would not do: git gives every file a new one, and Gradle leaves a picture alone when nothing changed. */
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { blank } = require('../../lib/blank');
const ROOT = path.join(__dirname, '..', '..', '..');

function filesUnder(p) {
  if (!fs.existsSync(p)) return [];
  if (!fs.statSync(p).isDirectory()) return [p];
  return fs.readdirSync(p).sort().flatMap(f => filesUnder(path.join(p, f)));
}
/** One hash over the names and contents of files and folders (relative to root). A place that does not exist counts as absent. */
function hashOf(places, root = ROOT) {
  const h = crypto.createHash('sha256'); let n = 0;
  for (const f of places.flatMap(p => filesUnder(path.join(root, p)))) { h.update(path.relative(root, f) + '\0'); h.update(fs.readFileSync(f)); h.update('\0'); n++; }
  if (!n) throw new Error('nothing to hash: ' + places.join(', '));
  return h.digest('hex').slice(0, 16);
}
/* what a web capture depends on: the page, the frozen one, the fonts and the capture tools themselves */
const WEB = ['web', 'tools/blank_comments.py', 'version.properties', 'tests/lib', 'tests/fixtures/font-scale.json', 'tests/parity/capture.js', 'tests/parity/lib/sheet.js', 'tests/parity/lib/png.js', 'tests/parity/fonts', 'tests/parity/reference'];
/* what a native render depends on: the previews and every module a preview may use */
const nativePlaces = root => ['gallery/src/main', 'gallery/src/screenshotTest', 'gallery/build.gradle.kts', 'gradle/libs.versions.toml',
  ...['core', 'feature'].filter(d => fs.existsSync(path.join(root, d))).flatMap(d => fs.readdirSync(path.join(root, d)).sort().flatMap(m => [`${d}/${m}/src/main`, `${d}/${m}/build.gradle.kts`]))];
let webFiles = null;
/** For one target: those files and what targets.js says about it, except what changes no picture: that its Compose version exists, and which optional variants it has. */
function webHash(id) {
  const T = require('../targets'), { native, oneSize, phone, ...target } = T.TARGETS[id]; webFiles = webFiles || hashOf(WEB);
  return crypto.createHash('sha256').update(webFiles + JSON.stringify([target, T.STATES[target.state], T.LISTS, T.NOW, T.HEIGHT])).digest('hex').slice(0, 16);
}
const nativeHash = (root = ROOT) => hashOf(nativePlaces(root), root);
const fileHash = f => crypto.createHash('sha256').update(fs.readFileSync(f)).digest('hex').slice(0, 16);

/** The record run.js leaves after a render: what it was made from, and the hash of every picture that came out. */
function writeStamp(file, dir, root = ROOT) {
  const pictures = {}; for (const f of filesUnder(dir).filter(f => f.endsWith('.png'))) pictures[path.relative(dir, f)] = fileHash(f);
  fs.mkdirSync(path.dirname(file), { recursive: true }); fs.writeFileSync(file, JSON.stringify({ sources: nativeHash(root), pictures }, null, 1) + '\n');
  return Object.keys(pictures).length;
}
/** null when the native pictures are of the present sources, otherwise why they cannot be judged. */
function staleNative(file, root = ROOT) {
  if (!fs.existsSync(file)) return 'nobody knows what the native pictures were made from';
  return JSON.parse(fs.readFileSync(file, 'utf8')).sources === nativeHash(root) ? null : 'the previews or the design system have changed since the native pictures were rendered';
}
/** Whether assets/ was built from the present web/. The build takes the comments out (tools/blank_comments.py, asked here too) and adds the version and the
    security policy; blanks are not compared where it does. A change of a comment alone changes no asset, so it does not count. */
function assetsMatchWeb(assets, root = ROOT) {
  const read = f => fs.readFileSync(f, 'utf8'), version = /VERSION_NAME=(\S+)/.exec(read(path.join(root, 'version.properties')))[1], bare = s => s.replace(/<meta http-equiv="Content-Security-Policy"[^>]*>/, '').replace(/__VERSION__/g, version).replace(/\s+/g, '');
  const names = ['index.html', 'errlog.js', 'theme.js', 'textsize.js', 'thumbs.js', 'viewerbars.js', 'safe.js', 'i18n-dict.js', 'i18n-core.js'], bared = blank(Object.fromEntries(names.map(f => [f, read(path.join(root, 'web', f))])));
  const web = f => bared[f], built = f => read(path.join(assets, f));
  return bare(web('index.html')) === bare(built('index.html')) && bare(web('errlog.js')) === bare(built('errlog.js')) && ['theme.js', 'textsize.js', 'thumbs.js', 'viewerbars.js', 'safe.js'].every(f => web(f) === built(f)) && bare(web('i18n-dict.js') + web('i18n-core.js')) === bare(built('i18n.js'));
}

module.exports = { ROOT, hashOf, webHash, nativeHash, fileHash, writeStamp, staleNative, assetsMatchWeb };
