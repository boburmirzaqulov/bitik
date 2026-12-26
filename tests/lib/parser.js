'use strict';
/* A real JavaScript parser for the tests, without a new dependency: the one that Node carries for itself (acorn). Node shows it only to a
   process that was started with a flag for it, so each question goes to such a process:
     awaits(js)     every `await x` of a program: where it begins and where its x begins and ends
     program(js)    what a program is: a sum over its whole tree, with the line and column of every part, and its comments as [start, end] */
const { execFileSync } = require('node:child_process');

const opt = { ecmaVersion: 'latest', sourceType: 'script', allowReturnOutsideFunction: true, allowAwaitOutsideFunction: true };
const DO = {
  awaits(acorn, js) {
    const out = [];
    (function walk(n) {
      if (!n || typeof n !== 'object') return;
      if (Array.isArray(n)) { n.forEach(walk); return; }
      if (n.type === 'AwaitExpression') out.push([n.start, n.argument.start, n.argument.end]);
      for (const k in n) if (k !== 'type') walk(n[k]);
    })(acorn.parse(js, opt));
    return out.sort((a, b) => a[0] - b[0]);
  },
  program(acorn, js) {
    const comments = [], tree = acorn.parse(js, { ...opt, locations: true, onComment: (block, text, start, end) => comments.push([start, end]) });
    delete tree.loc;          // the whole program ends where the text does: earlier, if a comment without a line end was the last thing
    // start and end count characters, and those change with the blanks at the ends of lines; line and column must not
    const text = JSON.stringify(tree, (k, v) => k === 'start' && typeof v === 'number' || k === 'end' && typeof v === 'number' ? undefined : typeof v === 'bigint' ? `${v}n` : v);
    return { sum: require('node:crypto').createHash('sha256').update(text).digest('hex'), size: text.length, comments };
  },
};
if (require.main === module) {
  const acorn = require('internal/deps/acorn/acorn/dist/acorn');
  process.stdout.write(JSON.stringify(DO[process.argv[2]](acorn, require('node:fs').readFileSync(0, 'utf8'))));
} else {
  for (const what of Object.keys(DO)) exports[what] = js => JSON.parse(execFileSync(process.execPath, ['--expose-internals', __filename, what], { input: js, maxBuffer: 1 << 28, stdio: ['pipe', 'pipe', 'inherit'] }));
}
