'use strict';
/* Every number that decides a verdict, in one place. A check gives PASS up to `pass`, REVIEW up to `review`, FAIL beyond.
   REVIEW fails the run too, until a person has looked and written the pair into accepted.json.
   Behind each limit: "noise" is the most that was measured between Chromium and Compose when nothing is wrong (the 64 pairs
   of `run.js --demo`, web side by Chromium 158), "error" the least that a real mistake gave (about 60 wrong Compose previews and 110 altered web
   renders). 1 dp is 2.625 px in these pictures. */
module.exports = {
  // Width and height, px. Both systems round to whole pixels, each in its own way. Noise 1, error (0.8 dp) 2.
  sizePx: { pass: 1, review: 1 },

  // Flat colours, in steps of 0–255 in the worst channel: equal or wrong. Noise 0, error 1.
  colorSteps: { pass: 0, review: 0 },
  // The same where something half transparent is mixed in (opacity, a colour with alpha): each renderer rounds the mix. Noise 1.
  blendSteps: { pass: 1, review: 1 },
  // Letters too thin to have fully covered pixels never show the pure colour; then the darkest shades are compared.
  thinSteps: { pass: 24, review: 48 },
  // A flat colour counts from this share of the picture and this many pixels on: fewer are crumbs in letters and curves.
  flatShare: 0.003, flatMinPx: 40,
  // a whole screen only: a colour on less than this share may be one band of a shadow, if the other picture is within shadowSteps.pass of it there
  bandShare: 0.02,
  // and on less than this, if it is within one step there: under a dark scrim a shadow has so few shades that each is a wide band
  wideBandShare: 0.05,

  // LETTERS. What is left of a letter after laying the two over each other: the largest mean difference in coverage (0–1) of
  // any 3 × 3 pixels. Noise 0.14 (of 1266 letters), error 0.75 (the least of 60 wrong, missing or altered letters);
  // another weight of the font 0.29–0.43.
  glyphRest: { pass: 0.22, review: 0.35 },
  // Where the ink of a line begins and ends, px. Noise 1.0, error (1 dp) 2.5.
  textPx: { pass: 1.25, review: 1.9 },
  // How much longer or higher the line is, px: rounding moves a line, it does not stretch it. Noise 0.4, errors: 0.1 px of
  // letter spacing on five letters 1.0, 0.2 sp of size on five letters 1.6.
  textStretchPx: { pass: 0.65, review: 1.2 },
  // How much ink there is, as a deviation from 1. Light on dark and dark on light are smoothed differently. Noise 0.05, error (next weight) 0.14.
  // Browsers smooth differently too: the Chromium 153 that CI downloads gave 0.07 for dark text on light where Chromium 158 gives 0.05
  // (the four light switch rows of --demo), so the limit lies between the two builds' noise and the review limit.
  inkMass: { pass: 0.08, review: 0.1 },

  // ICONS and other drawings: the same measures. Noise 0.13, errors: a stroke of 1.6 instead of 2 0.29, a star at 90 % 0.45.
  iconRest: { pass: 0.22, review: 0.35 },
  // Noise 1.25 (the browser puts an icon on fractions of a pixel, Compose on whole ones), error 2.0.
  // One pixel, 0.4 dp, cannot be told from rounding.
  iconPx: { pass: 1.4, review: 1.9 },
  // Noise 0.5 (its size is rounded too), error (90 %, 108 %) 2.3.
  iconStretchPx: { pass: 0.8, review: 1.3 },
  // Noise 0.04, error (90 %, 108 %, a thinner stroke) 0.17.
  iconMass: { pass: 0.065, review: 0.1 },

  // BOXES: where the edges are, px. Noise 1.0, error (1 dp) 2.6.
  boxPx: { pass: 1.05, review: 1.6 },
  // How far a box has moved on the box it lies on (a knob on its switch), px. Noise 0.5, error (0.5 dp, drawn as one whole pixel) 1.0.
  boxCentrePx: { pass: 0.75, review: 1.5 },
  // Corner radius, dp, from the area a corner leaves empty. Noise 0.4, error (1 dp) 0.95.
  radiusDp: { pass: 0.45, review: 0.85 },
  // Measured so only where the box differs from its ground by this many steps: a menu's border in its own shadow, 9 steps, came out 0.9 dp off.
  cornerSteps: 16,
  // A drawing or a corner that lies on the other with no more than this left over has not moved.
  stillRest: 0.03,
  // A corner too faint to be measured that way is laid over the other like a drawing. Noise 0.22, error 0.49.
  cornerRest: { pass: 0.27, review: 0.4 },
  // The corners of what lies over a whole screen have its letters, or the shadow of a neighbour, behind them, which are up to a part of a pixel elsewhere.
  // Noise 0.94 and 0.30, error (2 dp) 2.0 and 0.5 to 0.7. To half a dp they are measured on a flat ground, in the target of the piece itself; the menu of
  // languages has none.
  // And their edges: a light button with a light border in two shadows has them up to 1.3 px off by this measure, 2 px are an error.
  pageBoxPx: { pass: 1.4, review: 1.4 },
  pageRadiusDp: { pass: 1.1, review: 1.5 },
  pageCornerRest: { pass: 0.4, review: 0.5 },
  // Border thickness, px. Noise 0.3 (on a circle), error (`1.dp` for a CSS "1px") 0.7–1.0.
  borderPx: { pass: 0.35, review: 0.6 },

  // OUTLINES (the focus ring): thickness and place, px. Both sides draw it in whole pixels from the edge of the box. Error 1.
  outlinePx: { pass: 0.35, review: 0.6 },
  // How much of its two edges is half covered, px: none on the web; a ring a quarter of a pixel off the grid (5.25 px) has 0.5.
  outlineSoftPx: { pass: 0.2, review: 0.35 },

  // SHADOWS along the four normals of a box: the largest difference in steps, over five pixels. REVIEW reaches a share of the
  // shadow's darkest place further. Noise 2.1, errors: 1 dp of offset on the faintest shadow 2.6–3.0 (REVIEW), 2 dp of offset or 4–6 dp of blur 4.5–8.
  shadowSteps: { pass: 2.3, reviewShare: 0.04 },
  // The rest of the surroundings (corners of the shadow), in steps after a 5 × 5 mean. Noise 2.0, error (the same) 3.0–5.
  aroundSteps: { pass: 3, review: 4.5 },

  // THE PICTURE AS A WHOLE, for what no check above looks at. Share (%) of the pixels on edges and letters without a counterpart within 1 px. Noise 0.3.
  structurePct: { pass: 3, review: 8 },
  // Whole screens, squares of 8 px without letters and edges (no channel varies by more than calmRange) that are off by calmSteps in the mean. Noise 7 squares,
  // error (the shadow of a button gone where it is up to 4 steps dark) 77.
  calmRange: 10, calmSteps: 2.5, calmSquares: { pass: 14, review: 35 },
  // The colour of a box that is left to the picture counts from this many pixels on.
  leftMinPx: 60,
  // The largest group of such pixels touching each other, px. Noise 9.
  lumpPx: { pass: 16, review: 40 },
  // "No counterpart": farther out of the neighbours' range than base + share × local contrast.
  structureTol: { base: 6, share: 0.25 }
};
