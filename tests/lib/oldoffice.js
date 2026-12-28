'use strict';
/* Files of the old Office for the tests, made here: no sample of somebody's is needed. */
const path = require('path');
const app = require('./app');

/** A file of the old Office: a compound file with these streams, by the library that reads it. */
const ole = streams => { const { CFB } = require(path.join(app.ASSETS, 'xlsx.full.min.js')), c = CFB.utils.cfb_new(); for (const [n, b] of streams) CFB.utils.cfb_add(c, '/' + n, b); return Buffer.from(CFB.write(c, { type: 'buffer' })); };
function oldWord(text) {
  const t = Buffer.from(text.replace(/\n/g, '\r'), 'latin1'), wd = Buffer.alloc(2048 + t.length); wd.writeUInt16LE(0xA5EC, 0); wd.writeInt32LE(t.length, 0x4C); wd.writeUInt32LE(0, 0x1A2); wd.writeUInt32LE(21, 0x1A6); t.copy(wd, 2048);
  const tb = Buffer.alloc(4096); tb[0] = 2; tb.writeUInt32LE(16, 1); tb.writeUInt32LE(0, 5); tb.writeUInt32LE(t.length, 9); tb.writeUInt32LE((2048 * 2 | 0x40000000) >>> 0, 15);
  return ole([['WordDocument', wd], ['0Table', tb]]);
}

module.exports = { ole, oldWord };
