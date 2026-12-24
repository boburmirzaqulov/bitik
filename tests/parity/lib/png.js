'use strict';
/* PNG in and out, for 8-bit non-interlaced pictures: all that Chromium and the preview renderer write. Pure Node (zlib),
   so the comparison and its self-test need nothing installed. An image is { w, h, data } with data = RGBA bytes. */
const zlib = require('zlib');
const SIG = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
const CHANNELS = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 };

function decode(buf) {
  if (buf.length < 33 || !buf.subarray(0, 8).equals(SIG)) throw new Error('not a PNG');
  let w = 0, h = 0, type = 0, plte = null, trns = null; const idat = [];
  for (let o = 8; o + 8 <= buf.length;) {
    const len = buf.readUInt32BE(o), kind = buf.toString('latin1', o + 4, o + 8), body = buf.subarray(o + 8, o + 8 + len);
    if (kind === 'IHDR') {
      w = body.readUInt32BE(0); h = body.readUInt32BE(4); type = body[9];
      if (body[8] !== 8 || !(type in CHANNELS) || body[12] !== 0) throw new Error(`unsupported PNG (depth ${body[8]}, type ${type}, interlace ${body[12]})`);
    } else if (kind === 'PLTE') plte = body; else if (kind === 'tRNS') trns = body; else if (kind === 'IDAT') idat.push(body); else if (kind === 'IEND') break;
    o += 12 + len;
  }
  const n = CHANNELS[type], stride = w * n, raw = zlib.inflateSync(Buffer.concat(idat));
  if (!w || !h || raw.length !== (stride + 1) * h) throw new Error('damaged PNG');
  const px = Buffer.alloc(stride * h);
  for (let y = 0; y < h; y++) {
    const f = raw[y * (stride + 1)], src = y * (stride + 1) + 1, dst = y * stride;
    for (let i = 0; i < stride; i++) {
      const a = i >= n ? px[dst + i - n] : 0, b = y ? px[dst + i - stride] : 0, c = i >= n && y ? px[dst + i - stride - n] : 0;
      let p = 0;
      if (f === 1) p = a; else if (f === 2) p = b; else if (f === 3) p = (a + b) >> 1;
      else if (f === 4) { const q = a + b - c, da = Math.abs(q - a), db = Math.abs(q - b), dc = Math.abs(q - c); p = da <= db && da <= dc ? a : db <= dc ? b : c; }
      else if (f !== 0) throw new Error('damaged PNG (filter ' + f + ')');
      px[dst + i] = raw[src + i] + p;
    }
  }
  const data = Buffer.alloc(w * h * 4);
  for (let i = 0, o = 0, s = 0; i < w * h; i++, o += 4, s += n) {
    if (type === 6) { data[o] = px[s]; data[o + 1] = px[s + 1]; data[o + 2] = px[s + 2]; data[o + 3] = px[s + 3]; continue; }
    data[o + 3] = 255;
    if (type === 2) { data[o] = px[s]; data[o + 1] = px[s + 1]; data[o + 2] = px[s + 2]; }
    else if (type === 3) { const k = px[s]; data[o] = plte[k * 3]; data[o + 1] = plte[k * 3 + 1]; data[o + 2] = plte[k * 3 + 2]; if (trns && k < trns.length) data[o + 3] = trns[k]; }
    else { data[o] = data[o + 1] = data[o + 2] = px[s]; if (type === 4) data[o + 3] = px[s + 1]; }
  }
  return { w, h, data };
}

const CRC = new Uint32Array(256).map((_, n) => { for (let k = 0; k < 8; k++) n = n & 1 ? 0xEDB88320 ^ (n >>> 1) : n >>> 1; return n >>> 0; });
const crc = b => { let c = 0xFFFFFFFF; for (const x of b) c = CRC[(c ^ x) & 255] ^ (c >>> 8); return (c ^ 0xFFFFFFFF) >>> 0; };
function chunk(kind, body) {
  const b = Buffer.alloc(12 + body.length); b.writeUInt32BE(body.length, 0); b.write(kind, 4, 'latin1'); body.copy(b, 8);
  b.writeUInt32BE(crc(b.subarray(4, 8 + body.length)), 8 + body.length); return b;
}
function encode({ w, h, data }) {
  const ihdr = Buffer.alloc(13); ihdr.writeUInt32BE(w, 0); ihdr.writeUInt32BE(h, 4); ihdr[8] = 8; ihdr[9] = 6;
  const raw = Buffer.alloc((w * 4 + 1) * h);
  for (let y = 0; y < h; y++) {          // "up" filter: flat interface pictures become mostly zeros
    raw[y * (w * 4 + 1)] = 2;
    for (let i = 0; i < w * 4; i++) raw[y * (w * 4 + 1) + 1 + i] = data[y * w * 4 + i] - (y ? data[(y - 1) * w * 4 + i] : 0);
  }
  return Buffer.concat([SIG, chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}

/** The part of a picture; everything asked for must lie inside it. */
function crop(img, x, y, w, h) {
  if (x < 0 || y < 0 || w < 1 || h < 1 || x + w > img.w || y + h > img.h) throw new Error(`crop ${w}×${h} at ${x},${y} is outside the picture (${img.w}×${img.h})`);
  const data = Buffer.alloc(w * h * 4);
  for (let r = 0; r < h; r++) img.data.copy(data, r * w * 4, ((y + r) * img.w + x) * 4, ((y + r) * img.w + x + w) * 4);
  return { w, h, data };
}

const hex = c => '#' + c.slice(0, 3).map(v => v.toString(16).padStart(2, '0').toUpperCase()).join('');
const at = (img, x, y) => { const o = (y * img.w + x) * 4; return [img.data[o], img.data[o + 1], img.data[o + 2], img.data[o + 3]]; };
const hexAt = (img, x, y) => hex(at(img, x, y));

module.exports = { decode, encode, crop, at, hex, hexAt };
