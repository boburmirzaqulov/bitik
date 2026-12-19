/* Prepares a big photo off the main thread, so the screen stays responsive while it is decoded.
   In:  { blob, nw, nh, long, detailMax, tile }   nw x nh: the size the page shows (EXIF orientation applied)
   Out: { ok, flat, preview, dw, tiles: [{ x, y, w, h, bm }] }   all bitmaps are transferred, not copied;
        flat: the pixels already stand the way they are shown (see flat() below)
   The photo is decoded once. "preview" fits the screen (at most `long` px a side); "tiles" cut a copy of at most
   `detailMax` pixels into tile x tile pieces for drawing sharp detail when zoomed in. */
'use strict';
/* A bitmap that came from a rotated (EXIF) photo may keep the rotation as a note instead of in its pixels, and
   some ways of showing it ignore that note (a 'bitmaprenderer' canvas does). Drawing it on a canvas applies the
   rotation, so every bitmap sent back has its pixels the way the page shows them. */
function flat(w, h, draw) {
  if (typeof OffscreenCanvas !== 'function') return null;
  const c = new OffscreenCanvas(w, h), g = c.getContext('2d');
  if (!g) return null;
  g.imageSmoothingEnabled = true; g.imageSmoothingQuality = 'high';
  draw(g);
  return c.transferToImageBitmap();
}
self.onmessage = async function (e) {
  const m = e.data;
  let D = null;
  try {
    const r = Math.min(1, Math.sqrt(m.detailMax / (m.nw * m.nh)));
    const opt = { imageOrientation: 'from-image' };
    D = await createImageBitmap(m.blob, r < 1 ? Object.assign({}, opt, { resizeQuality: 'medium', resizeWidth: Math.round(m.nw * r), resizeHeight: Math.round(m.nh * r) }) : opt);
    if (Math.abs(D.width / D.height - m.nw / m.nh) > 0.02) throw new Error('orientation');
    const pr = Math.min(1, m.long / Math.max(D.width, D.height));
    const pw = Math.round(D.width * pr), ph = Math.round(D.height * pr);
    let preview = flat(pw, ph, function (g) { g.drawImage(D, 0, 0, pw, ph); });
    const isFlat = !!preview;
    if (!preview) preview = await createImageBitmap(D, pr < 1 ? { resizeWidth: pw, resizeHeight: ph, resizeQuality: 'high' } : {});
    const tiles = [];
    if (pr < 0.87) {          // the screen copy is clearly smaller: tiles of the sharp copy are worth keeping
      for (let y = 0; y < D.height; y += m.tile) for (let x = 0; x < D.width; x += m.tile) {
        const w = Math.min(m.tile, D.width - x), h = Math.min(m.tile, D.height - y);
        const bm = flat(w, h, function (g) { g.drawImage(D, x, y, w, h, 0, 0, w, h); }) || await createImageBitmap(D, x, y, w, h);
        tiles.push({ x: x, y: y, w: w, h: h, bm: bm });
      }
    }
    const dw = D.width;
    D.close(); D = null;
    self.postMessage({ ok: true, flat: isFlat, preview: preview, dw: dw, tiles: tiles }, [preview].concat(tiles.map(function (t) { return t.bm; })));
  } catch (err) {
    if (D) D.close();
    self.postMessage({ ok: false, error: String(err && err.message || err) });
  }
};
