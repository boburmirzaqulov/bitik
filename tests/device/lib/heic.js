'use strict';
/* What the helper app's own try at the picture (Probe.java) says about this Android: "480x640; hevc: c2.android.hevc.decoder" or "DecodeException; hevc: none". */

/** true: it can, and a card is Bitik's fault. false: it has no decoder at all, and the card is right. Anything else is no answer to build on, and an error: a decoder that is there and fails, a
 *  picture of another size, a helper app that is broken. ci: on CI's emulator, which has the decoder, also "none" is one, or the scenarios would be skipped for good and nobody would see it. */
function canUnpack(probe, { sdk, ci }) {
  if (/^480x640; hevc: /.test(probe)) return true;
  if (probe !== 'DecodeException; hevc: none') throw new Error(`the helper app could not try the picture as expected: ${probe}`);
  if (ci && sdk >= 35) throw new Error(`this emulator (API ${sdk}) is known to have a decoder, and now there is none: ${probe}`);
  return false;
}

module.exports = { canUnpack };
