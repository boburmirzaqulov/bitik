# Parity: does the native piece look like the web piece?

The web screens are being replaced by Compose screens, and nobody may notice. These tools turn "it looks the same" into
numbers: `capture.js` photographs and measures a piece of the real web app, `compare.js` lays the picture of the Compose
version over it and gives a verdict. No device is needed.

## Building a component, step by step

Once: `./setup-libs.sh`, `bash build.sh --assets`, `python3 tests/make_samples.py`. Where Playwright is not in
`tests/node_modules`, set `NODE_PATH` to a `node_modules` folder that has it.

1. **Capture** the web piece (all commands from `tests/parity/`):
   `node capture.js btn-primary` → `out/web/btn-primary/<variant>.png` and `<variant>.json`.
   Without a name: everything in `targets.js` (about 4 minutes). A new piece is a new line in `targets.js`.
   After a change in `web/`, run `build.sh --assets` and capture again: `out/` is never committed and does not renew itself.
2. **Read the spec sheet** (the JSON) instead of the CSS. "Reading a spec sheet" below says how its values translate.
3. **Write the preview**: a function that draws exactly the piece, on the colour that lies behind it (`corners` in the
   sheet), and carries `@PreviewTest` and one `@Preview` per variant. The preview's `name` is the variant id. For the four
   360 dp Uzbek variants there is one annotation, `@Parity360` (`gallery/src/screenshotTest/…/parity/ParityVariants.kt`).

   ```kotlin
   @PreviewTest @Parity360 @Composable
   fun BtnPrimary() { Box(Modifier.background(BitikTheme.chrome)) { PrimaryButton("Saqlaş") {} } }
   ```
   - No `widthDp`: the picture is as large as the content. A piece that fills the row gets its width from the sheet's `size`.
   - `bleedDp` in the sheet is not 0 → the same amount of padding around the piece, on the same background.
4. **Add one line** to `pairs.json`: target id → folder and function.

   ```json
   "btn-primary": "uz/bitik/gallery/ButtonShotsKt/BtnPrimary"
   ```
   All variants of the target are then expected; a missing one is a FAIL. To begin with fewer, say which:
   `"btn-primary": { "shot": "…/BtnPrimary", "variants": ["w360-light-t100-uz"] }`.
5. **Render**: `./gradlew :gallery:updateDebugScreenshotTestDefaultTestSuite`. The hash in a picture's name changes with the
   parameters of its `@Preview`; the old picture stays, and `compare.js` refuses to choose. Delete the folder and render again.
6. **Compare**: `node compare.js btn-primary`, then open `out/report.html`.

`compare.js` ends with 0 when nothing failed, 1 when something did (a missing or damaged picture is a failure), 2 when there
was nothing to compare or the list is wrong.

## Variants

`w360-light-t100-uz` = width, colour scheme, text size in %, language. Every target: 360 and 412 dp × light and dark × 100 and
130 % in Uzbek, and at 360 dp/light/100 % in `uzc`, `kaa`, `ru`, `en` where the length of the text matters (`langs`).

**130 %** is what Compose does at the phone's font size 1.3: only text grows, and large text grows less than small (16.5 sp →
20.55, not 21.45). The shipped app pins its WebView to 100 % (`setTextZoom(100)`), so today no user sees the web app like this.
Whether the native screens should follow the phone's font size is a product decision; these variants only show the outcome.

## Reading a spec sheet

All lengths are dp (= CSS px), all boxes relative to the piece. `children` is the tree as built; empty values are left out.

| In the sheet | In Compose |
|---|---|
| `picture.elementPx` | the size to hit, in px at 2.625 px/dp |
| `behind`, `corners` | the ancestor's background; the real colours at the four corners |
| `border.devicePx: 2` for a CSS `1px` | **not `1.dp`** (that draws 3 px). The browser cuts a border down to whole pixels: `floor(1.dp.toPx())` |
| `padding` + `border.width` | both are inside the box, as with `Modifier.border().padding()` when the padding includes the border |
| `shadow {x, y, blur, color @alpha}` | `Modifier.dropShadow(shape, Shadow(radius = blur, offset = …, color))`; the same number for the blur fits |
| `font.lineHeight: 16.9` | `lineHeight` with `LineHeightStyle(Alignment.Center, Trim.None)`: CSS spreads the extra height on the first and last line too |
| `font.lineHeight: "normal"` | leave `lineHeight` out |
| `letterSpacingEm` | `letterSpacing = 0.03.em` |
| `text[].box`, `baseline`, `ink` | where the line sits, its baseline, how far the letters really reach |
| `text[].visible` | what is left of the line after cutting (`ellipsis`, `maxLines`) |
| `svg` | the icon's own drawing |
| `::after` with `at`, `size` | a drawn part without an element (the knob of a switch); add its `transform` |

- Use `textMotion = TextMotion.Animated` in text styles. The default rounds every letter's width to whole pixels: "Saqlaş" at
  130 % comes out 5 px (2 dp) narrower than in the browser, and long lines drift further.
- `fontsUsed` lists the font files that drew the text; "(system)" means a fallback. The `latin-ext` files (ş, ğ, ı) call
  themselves "GolosText-Regular" in every weight; their weight is right, only the name inside is wrong. Weight 700 in the CSS
  is drawn with the 600 file: there is no bolder one.

## Verdicts

Every check gives PASS, REVIEW or FAIL, and a pair is as good as its worst check. REVIEW = look at the pictures and decide.
The score (0–100) only sorts the report. All limits are in `thresholds.js`.

| Check | What it does | PASS | REVIEW |
|---|---|---|---|
| size | width and height of the picture. If this fails, nothing else is judged | ≤ 1 px | – |
| background | a see-through pixel in the preview | none | – |
| fill | colours of flat areas (a pixel and all its neighbours equal), both ways | equal | – |
| box … edges | where each box with a background or border begins and ends | ≤ 1 px | ≤ 1.6 px |
| box … border | its colour and thickness | equal | – |
| box … radius | from the area a corner leaves empty | ≤ 0.4 dp | ≤ 0.8 dp |
| text … colour | the most frequent fully covered pixel of the letters | equal | – |
| text … position | where the ink begins and ends on all four sides | ≤ 1.25 px | ≤ 1.9 px |
| text … weight | the amount of ink | ± 6 % | ± 12 % |
| shadow around | difference in the `bleed` area after a blur | ≤ 4 steps | ≤ 7 |
| structure | share of edge pixels with no counterpart within 1 px | ≤ 3 % | ≤ 8 % |
| largest lump | the largest connected group of such pixels | ≤ 12 px | ≤ 40 px |

### Why these numbers

Two renderers never give the same bytes: letters sit on fractions of a pixel in the browser, and each rounds sizes its own way.
Flat colours do not depend on any of that, so they must be equal. For the rest, the limits lie between what a correct piece and
what a wrong one gives:

| | correct, measured | wrong, measured |
|---|---|---|
| text position | 0.2–1.0 px | 1 dp of padding: 2.5–3.3 px |
| radius | 0.0–0.2 dp | 1 dp: 0.95 dp; 2 dp: 2.1 dp |
| shadow | 2.2 steps | offset −2 dp: 8.5; blur +6 dp: 7.6; alpha +0.1: 11 |
| text weight | 0–3 % | another font: 8 % |
| structure | 0–0.3 % | 1 dp: 19–27 % |
| lump | 0–8 px | ş written as s: 61 px; 1 dp: 55–126 px |

Change a limit only with new measurements, and write them here.

## What the tool cannot see

- Motion, touch feedback, scrolling, focus order, anything that is not in a still picture.
- A real phone: these are 420 dpi pictures made on a computer. Other densities round differently, and a phone's own font
  rendering and font settings are not here.
- What a target leaves out. `hide` removes the neighbours, and the variants are the listed ones, not every width.
- Checks marked LOOK, "not measured" (a faint corner inside a shadow; letters touching a box's edge): they do not lower the
  verdict, so a PASS with such a line is a PASS of the rest. Look at those places yourself.
- Pictures of different size: only the size is reported. Fix that first.
- It says nothing about TalkBack, contrast or tap targets.

## How the web is photographed

The real app from `assets/`, through the harness of the browser tests, with the time fixed (`NOW` in `targets.js`), animations
off, timers stopped (so a toast stays), fonts loaded. Chromium runs with its *own* pixel ratio of 2.625
(`--force-device-scale-factor`): that is how a phone lays out. Playwright's `deviceScaleFactor` only enlarges a layout made at 1,
with 3 px borders and line heights rounded to whole dp, up to 1 dp off per line. Two captures of the same build are equal byte for byte.

## The demonstration

`demo.pairs.json` with `ParityDemo.kt` in the gallery: the primary button and the section title rebuilt by hand from their
sheets. Throwaway: delete both when real components are in `pairs.json`. The committed previews use the system font, because the
repository has Golos Text only as `.woff2`; `node compare.js --pairs demo.pairs.json` therefore FAILS on the text, rightly. With
the 600 weight converted and put into `gallery/src/main/res/font/golos_demo_600.ttf` (not committed) all eight pairs pass.

## Self-test

`node --test tests/parity/compare.test.js`: the mathematics on drawn pictures and the command's failure cases. No browser, no
Gradle, about 3 seconds.
