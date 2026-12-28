#!/usr/bin/env node
'use strict';
/* Writes tests/fixtures/font-scale.json: how large Android makes N sp at the phone's font sizes, for the tests of both sides
   (the web pages: tests/lib/textsize.js; Compose: FontScaleFixtureTest in core/design).
     node tests/lib/font-scale-fixture.js            needs a JDK (17 or newer) and, for about 60 MB, the network
   The numbers are not worked out here: Android's own FontScaleConverterFactory does it, the class behind
   TypedValue.applyDimension, in the real framework that Google publishes for rendering on a computer (layoutlib), one
   build per behaviour:
     13  Android 7-13: a plain factor at every setting (no table exists)
     14  Android 14: a table from 115 % on, a plain factor below
     15  Android 15 and 16: a table from 103/105 % on. Both are run, and must agree
   Run it again only for another scale, another size or a new Android version. */
const fs = require('fs'), os = require('os'), path = require('path'), crypto = require('crypto'), https = require('https');
const { execFileSync } = require('child_process');

const JARS = {
  14: ['14.0.11', '9a8ab05c9617ec18a3bd8546ef9d56b4ea6271208ade27710b0baf564fe4dd59'],
  15: ['15.2.3', 'e826a88e448a0c1d42abc30c9d047131badbac6fc3922b8e93ac3ea27bb0eb2c'],
  16: ['16.1.0-jdk17', 'cc2f6e01c9d5904b0896a3d66d8b1b169ea8163d762d1ddd3c51548c72ca6182'],
};
const SCALES = [.8, .85, 1, 1.1, 1.15, 1.3, 1.5, 1.75, 1.8, 2];          // those of phones, and those that Settings offer (TextChoice)
const SP = []; for (let n = 8; n <= 40; n += .5) SP.push(n);          // the sizes web/textsize.js asks for
const OUT = path.join(__dirname, '..', 'fixtures', 'font-scale.json');

const JAVA = `import android.content.res.*;
public class FontScale { public static void main(String[] a) {
  for (String s : a[1].split(",")) { float scale = Float.parseFloat(s);
    // TypedValue.applyDimension(COMPLEX_UNIT_SP): through the converter that Resources got for the setting, or times the factor
    FontScaleConverter c = a[0].equals("table") ? FontScaleConverterFactory.forScale(scale) : null;
    StringBuilder b = new StringBuilder(s); for (String n : a[2].split(",")) { float sp = Float.parseFloat(n); b.append(' ').append(Math.round((c != null ? c.convertSpToDp(sp) : sp * scale) * 1000) / 1000.0); }
    System.out.println(b); } } }`;

const get = (url, file) => new Promise((ok, no) => https.get(url, r => {
  if (r.statusCode !== 200) return no(new Error(url + ': ' + r.statusCode));
  r.pipe(fs.createWriteStream(file)).on('finish', ok).on('error', no);
}).on('error', no));

async function main() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'font-scale-')), src = path.join(dir, 'FontScale.java'); fs.writeFileSync(src, JAVA);
  const run = (jar, how) => Object.fromEntries(execFileSync('java', ['-cp', jar, src, how, SCALES.join(), SP.join()], { encoding: 'utf8' }).trim().split('\n').map(l => { const [s, ...px] = l.split(' '); return [String(+s), px.map(Number)]; }));
  try {
    const t = {};
    for (const [api, [v, sha]] of Object.entries(JARS)) {
      const jar = path.join(process.env.LAYOUTLIB_DIR || dir, `layoutlib-${v}.jar`);          // LAYOUTLIB_DIR: a folder that has them already
      if (!fs.existsSync(jar)) await get(`https://dl.google.com/dl/android/maven2/com/android/tools/layoutlib/layoutlib/${v}/layoutlib-${v}.jar`, jar);
      const have = crypto.createHash('sha256').update(fs.readFileSync(jar)).digest('hex');
      if (have !== sha) throw new Error(`layoutlib ${v}: sha256 ${have}, expected ${sha}`);
      if (!t[13]) t[13] = run(jar, 'plain');
      t[api] = run(jar, 'table');
    }
    if (JSON.stringify(t[15]) !== JSON.stringify(t[16])) throw new Error('Android 15 and 16 do not agree: they need a table each');
    const tables = { 13: t[13], 14: t[14], 15: t[15] };
    const text = JSON.stringify({ madeBy: 'node tests/lib/font-scale-fixture.js', unit: 'dp (= CSS px) of each sp at a font size, by Android version: 13 stands for 7-13, 15 for 15 and 16',
      layoutlib: Object.fromEntries(Object.entries(JARS).map(([k, v]) => [k, v[0]])), sp: SP, dp: tables }, null, 1).replace(/\[[^[\]]*\]/g, m => m.replace(/\s+/g, ' '));
    fs.writeFileSync(OUT, text + '\n');
    console.log('written: ' + path.relative(process.cwd(), OUT));
  } finally { fs.rmSync(dir, { recursive: true, force: true }); }
}
main().catch(e => { console.error('font-scale-fixture: ' + e.message); process.exit(1); });
