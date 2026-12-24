'use strict';
/* Every number that decides a verdict, in one place. A check gives PASS up to `pass`, REVIEW up to `review`, FAIL beyond:
   REVIEW means "a person looks at the pictures", not "good enough". 1 dp is 2.625 px in these pictures.
   The numbers were chosen between two measured things (README, "Why these numbers"): what the same design gives in the two
   renderers, and what a mistake of 1 dp / one colour step / 2 dp of radius gives. */
module.exports = {
  // Width and height, px. Both systems round to whole pixels in their own way (52 dp = 136.5 px), so one pixel is nobody's mistake.
  // There is no REVIEW: two pictures of different size cannot be laid over each other.
  sizePx: { pass: 1, review: 1 },

  // Colours of flat areas, border and text, in steps of 0–255 in the worst channel. A flat colour does not depend on the
  // renderer: it is equal or it is wrong.
  colorSteps: { pass: 0, review: 0 },
  // Letters too thin to have one fully covered pixel never show the pure text colour; then the darkest shades are compared, roughly.
  thinTextSteps: { pass: 24, review: 48 },
  // A flat colour counts when it covers this share of the picture (and at least this many pixels): fewer are crumbs inside
  // letters and of curved edges.
  flatShare: 0.003, flatMinPx: 40,

  // Where a box's edges are, px, measured to a fraction of a pixel. A whole-pixel rounding on each side is allowed.
  boxPx: { pass: 1, review: 1.6 },
  // Where the ink of a line of text begins and ends, px. Letters sit on fractions of a pixel in the browser.
  textPx: { pass: 1.25, review: 1.9 },
  // How much ink a line has, native / web, as a deviation from 1. Another weight of the font differs by 8 % and more.
  inkMass: { pass: 0.06, review: 0.12 },
  // Corner radius, dp, worked out from the area a corner leaves empty.
  radiusDp: { pass: 0.4, review: 0.8 },
  // Border thickness, whole px. A CSS "1px" border is 2 px here, `1.dp` in Compose is 3: visible, and avoidable (README).
  borderPx: { pass: 0, review: 0 },

  // The picture as a whole: share (%) of the pixels on edges and letters that find no counterpart within 1 px in the other picture.
  structurePct: { pass: 3, review: 8 },
  // The largest group of such pixels touching each other, px. Rendering noise is scattered; a missing icon, a wrong letter or
  // a moved line is one lump, however large the rest of the picture is.
  lumpPx: { pass: 12, review: 40 },
  // What "no counterpart" means: farther out of the neighbours' range than base + share × local contrast (0–255). The first
  // number keeps faint hairlines (contrast 20) visible to the tool, the second allows for different smoothing of black on white.
  structureTol: { base: 6, share: 0.25 },

  // The surroundings of a piece with a shadow (`bleed`): the largest difference after a small blur, in colour steps.
  // The same shadow gives 2; 2 dp of offset, 6 dp of blur or a tenth of alpha too much give 8 to 11.
  shadowSteps: { pass: 4, review: 7 }
};
