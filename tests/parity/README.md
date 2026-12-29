# Parity: does the native piece look like the web piece?

The web screens are being replaced by Compose screens, and nobody may notice. These tools turn "it looks the same" into
numbers: `capture.js` photographs and measures a piece of the real web app (or of the frozen page that had the web home page: "The reference"), `compare.js` lays the picture of the Compose
version over it and gives a verdict, `run.js` does everything in the right order. No device is needed.

## The one command

```
node tests/parity/run.js                  # every piece that has a Compose version
node tests/parity/run.js btn-primary      # only this one
node tests/parity/run.js --demo           # the tool's own test pieces
node tests/parity/run.js --large-text     # also at 200 % of the phone's font size; 130 % is always compared ("Variants")
node tests/parity/run.js --phone          # also at two other densities, one of them the owner's phone ("Variants")
```

It builds `assets/`, captures the web pieces, deletes the old native pictures, renders the previews and compares. The report is
`tests/parity/out/report.html`. `--keep-web` leaves the web side as it is, when only Compose code has changed.

- Gradle is started as `./gradlew`; another command goes into `PARITY_GRADLE` (on the shared build machine:
  `PARITY_GRADLE=/home/claude/tools/g`).
- Playwright comes from `tests/node_modules`; if it is elsewhere, set `NODE_PATH`.
- Once per checkout: `./setup-libs.sh` and `python3 tests/make_samples.py`.

Exit code: 0 everything is PASS (or accepted), 1 there is a FAIL or a REVIEW, 2 nothing was judged.

## Building a component, step by step

1. **Capture**: `node tests/parity/capture.js btn-primary` → `out/web/btn-primary/<variant>.png` and `.json`. A piece that is not
   in `targets.js` yet is a new line there; its `expect` says what it must contain, so that it cannot turn into another element.
2. **Read the spec sheet** (the JSON) instead of the CSS; see "Reading a spec sheet".
3. **Write the preview** in the package `uz.bitik.gallery.parity` (`gallery/src/screenshotTest/…`). Its name is the target's:
   `btn-primary` → `BtnPrimary`. Nothing else connects the two.

   ```kotlin
   @PreviewTest @Parity360 @Parity412 @ParityLanguages
   @Composable
   fun BtnPrimary() = ParityStage(behind = BitikTheme.colors.chrome) { PrimaryButton(words("Saqlaş")) {} }
   ```
   - `@Parity360` and `@Parity412` always; `@ParityLanguages` when the target has `langs`. `parityLang()` gives the app's code:
     `uzc` is the Android locale `b+uz+Cyrl`, `kaa` is `kaa`.
   - `ParityStage` paints what lies behind the piece: `behind` in the sheet. **Not** the picture's corners, which can be a shadow or a
     hairline. A preview that paints nothing gets `#FAFAFA` from the render tool, and fails.
   - No `widthDp`: the piece has the width of the screen less the `gutter` on both sides, so a row must fill it by itself.
   - A piece with a shadow gets `room = shadowRoom(BitikShadows.…)`: what the capture leaves around it, worked out from the shadow as
     the capture does. Not the numbers of `bleedDp` in the sheet: those are the pixels of a 2.625 screen written in dp, and come to other
     pixels at another density. For the same reason a preview says no length in pixels: it is also rendered at 3 and at 3.25 px per dp.
4. **Say that it exists**: `native: true` on the target's line. From then on every variant is expected. A target with `native: true` and
   no preview fails, and so does a preview without it, or one that is named after nothing.
5. **Run** `run.js btn-primary` and read the report.

`compare.js` prints what it did *not* compare: targets that are still web only, variants left out on the command line.

## The reference

The home page, Settings and Diagnostics are native only; the app has no web page of them any more. What they are held to is
`reference/`: `index.html` as it was on the last day it had them, with the scripts it loads. It is **frozen** (`FROZEN` holds the sums) and
in no package. Today's `web/` still gives it the words (`i18n-dict.js`, which the native screens read too), the fonts and the libraries.

| Who reads it | What for |
|---|---|
| `capture.js` | the states whose name begins with `home`, `first-run`, `settings` or `diagnostics` (`reference: true`, set in `targets.js`): 53 of the 123 targets |
| `tests/lib/rules-fixture.js`, `diag-fixture.js`, `tests/web/data-parity.test.js` | the functions that only those pages had (`kept()` in `tests/lib/page-source.js`) |
| `:core:design` (`WebPage.kt` in its tests), `tests/web/design.test.js`, `icons.test.js` | CSS rules, icons and elements that only those pages had |

Everything else is taken from the real page: the viewer, its menu, its dialogs, the colours, and whatever both had. A rule is never read from the reference while
`web/index.html` has it: `kept()` and `WebPage.kt` stop when a piece is in both.

**Changing a look or a rule on purpose**

1. The page still has it (a colour, a dialog, a button of the viewer): change `web/` and the Kotlin side, as ever. Where the reference has the same
   rule, change it there too, or the home page's pictures keep the old one.
2. Only the home page, Settings or Diagnostics have it: change the file in `reference/`, then
   `node tests/lib/reference.js` (freezes it again). For a rule also `node tests/lib/rules-fixture.js`, for the text of Diagnostics
   `node tests/lib/diag-fixture.js`. Then the Kotlin side, until its tests and `run.js` pass.
3. Say in the commit that it is on purpose. `tests/web/reference.test.js` and `capture.js` refuse a reference that differs from `FROZEN`.

Something new that the web never had (a row in Settings, another screen) does not go into the reference: leave it out of the parity preview, as the size of the text is
(`SettingsState.text`), and let the gallery's own pictures and `behaviour/` hold it.

The player (`PlayerScreen`) is such a thing as a whole: what it takes the place of is Android's own `MediaController`, not a page. It has no target here. Its look is held by the
pictures of `PlayerSheet.kt`, what it does by `behaviour/PlayerBehaviour.kt`, its layout at every text size and in every language by `CheckPlayer`.

## Accepting a REVIEW

REVIEW means "a person must look", and until then the run fails. When it is right, copy the line that `compare.js` prints into
`accepted.json` and write the reason:

```json
[{ "target": "fab-new", "variant": "w360-light-t100-uz", "reason": "looked at: …", "native": "…", "piece": "…",
   "checks": { "box button#newBtn.fab-new shadow": 2.8, "surroundings": 3.4 } }]
```
An acceptance made on one machine holds on another with a different browser build, because it is not tied to the web *picture*:

- `native`: the hash of the native picture, which the renderer draws alike everywhere.
- `piece`: the hash of what the web side says the piece is (texts, colours, fonts, paddings, shadows, icons), without measured places.
- `checks`: the checks it covers, each up to a number. The printed line leaves some room above the measured one, a quarter of the way from PASS to
  FAIL. `"look"` stands for a check that has no number; where there is one, it does not help.

It is void when the native picture or the web piece changes, when a number grows past its ceiling, or when another check says REVIEW. A FAIL cannot be accepted.

## Nothing old is judged

A picture is tied to what it was made from (`lib/fresh.js`). `capture.js` refuses an `assets/` that was not built from the present `web/`;
`compare.js` refuses captures of an older `web/`, and native pictures that did not come out of the last `run.js` or whose previews or
modules have changed since. The native pictures are not committed.

**Not comparable.** Karakalpak ǵ is not in the app's font, so the browser takes a font of the machine it runs on, and a phone takes its own.
Such captures say nothing about a user's screen: the targets concerned say so (`systemFont`), and both tools list them. They count neither
as right nor as wrong. Any *other* text drawn with a system font stops the capture.

## Variants

`w360-light-t100-uz` = width (with `d325` or `d3` for a density other than 2.625), colour scheme, text size, language.

| | Variants | For |
|---|---|---|
| always | 360 and 412 dp × light and dark, in Uzbek, at 100 % | every target |
| always | at 360 dp in light also `uzc`, `kaa`, `ru`, `en` | targets whose text's length matters (`langs`) |
| always | **85 %** of the phone's font size, 360 dp, light (`w360-light-t85-uz`) | the targets that say `small`: what the page has rules for under `data-text="smaller"`, and what shrinks with its text; `@ParitySmallText` |
| always | **130 %** of the phone's font size, 360 dp, light and dark (`w360-light-t130-uz`, `w360-dark-t130-uz`) | every target that does not say `oneSize` |
| `--large-text` | **200 %**, 360 dp, light and dark (`…-t200-uz`) | the same targets |
| `--phone` | **other densities**, at 100 %: `w394d325-light-t100-uz`, the owner's phone (394 × 790 dp at 3.25 px per dp, 520 dpi), and `w360d3-light-t100-uz` (360 × 800 dp at 3 px per dp, 480 dpi, the density of most phones) | every target |
| `--large-text --phone` | **130 and 200 % on those two phones**, in light (`w394d325-light-t130-uz`, `…-t200-uz`, `w360d3-light-t130-uz`, `…-t200-uz`) | the targets without `oneSize` |

A target says `oneSize` in `targets.js` with the reason: nothing in it follows the font size, or it is there for the focus ring and its
text is another target's. Its preview has no `@ParityLargeText` then. A target without `oneSize` and without these pictures fails, and so
does a preview that has them for a target with `oneSize`. Every preview has `@ParityPhone`.

**130 % is in every run** because it is the common large setting and the first at which pieces are arranged in another way (a recent
row gets its third line, the buttons of a dialog stand under each other); 200 % and the other densities are the fuller, slower run. Larger
text at the other densities follows from neither: at 200 % and 3 px per dp letters of 75 px have an ascent of 73.5, a half that no other
variant has, and a card of four rows was 8 px short there while everything at 2.625, and everything at 100 %, was right.

| Run | Pairs | Here | On CI |
|---|---|---|---|
| `run.js` | 689 | 17 min (reckoned) | 13 min (reckoned) |
| `run.js --large-text --phone` | 1417 | 30 min | 25 min (reckoned) |

The 14 whole screens are 152 of these pairs. Measured here: photographing 21 min, drawing 3, comparing 6. The render always draws every
preview, however many pairs are compared.

Photographing the web takes most of it, about a second a picture. **`PARITY_BROWSERS=2`** lets two browsers take the pictures from one
queue: 11 minutes instead of 21. Four of those 1417 pictures were not the same to the bit: three by one step in one pixel, which two runs with one
browser also give, and an icon by 6 steps at most. CI does that, for the job may take 45 minutes and would have needed all of them;
with the demo and the setting up it should come to about 33 (reckoned). A desk that others use has one browser, unless you say otherwise.

Before any variant goes, for each was added after a fault that no other showed.

**A whole screen** (`screen: true`, the targets `screen-…`) has variants of its own, because its picture is 50 times as large as a button's and
its parts are targets already. What a screen adds is where they stand beside each other, and what a width changes.

| | Variants |
|---|---|
| always | 360 dp at 100 % in light and dark, 130 % in light; those whose texts' length matters (`langs`) also in `uzc`, `ru`, `en` |
| `--large-text` | 200 % in light |
| `--phone` | the owner's phone, `w320d2` (320 × 640 dp) and `w800d2` (a tablet, 800 × 600 dp), both at 2 px per dp |
| `--large-text --phone` | 200 % on these three |

Their preview has `@ParityScreen` (and `@ParityScreenLanguages`). The limits are the same as for a piece, in pixels, whatever the area. Three things differ:
- What is cut by the edge of the screen or of a list, lies under something else (`over` names what does) or beside something that stands
  askew cannot be measured as a box. It is left to the comparison of the pictures; `leftToThePicture` in its sheet lists it. So is the shadow of what lies over the page, which shows through it.
  What stands beside another thing of `over` is measured. The *colours* of a box that is left out are in its sheet (`coloursLeft`) and must be in both pictures (check `colour #…`).
  A line of text that the edge of a scrolling part cuts through has no height to be judged. A box that lies over the page is measured
  more loosely in its corners, for what is under them is not one colour (`pageRadiusDp`, `pageCornerRest`); its edges are not (`pageBoxPx`).
- A shadow has room for bands of one colour that are larger than a flat colour needs to be (0.3 % of the picture). Such a colour is asked for pixel by
  pixel: no further from it in the other picture than two shadows may be (`bandShare` and `shadowSteps` in `thresholds.js`). More than 2 % of the picture is no band; up to 5 % if it is
  within one step everywhere, for under a dark scrim a shadow has few shades and each is a wide band.
- `calm areas`: where the web is smooth over 8 × 8 px and holds no text or box, the other picture may not be off by more than 2.5 steps on average in many
  such squares. It sees half a shadow that is gone, which no colour and no lump shows (noise 7 squares, a shadow of 4 steps gone: 77 and more).
- Flat colours are the only thing whose limit grows with the area: what covers less than 0.3 % of a screen (5,954 px at 360 dp, two thirds of a file's tile) is
  judged by the box it belongs to, or by the lump it makes.

`end: selector` in a state scrolls that part to its end, again after every change of the text size.

Android's versions enlarge text differently (`docs/large-text.md`), so both sides of a pair at another text size must stand for the same
Android: **15 and later** (`ANDROID` in `targets.js`).
- The web page gets the setting the way a phone gives it, with that table of `tests/fixtures/font-scale.json`. The sheet says so
  (`textSizes`: the Android, the percent, and what the page itself made of 14 sp), and `compare.js` refuses a sheet that says otherwise.
- The preview has `fontScale = 1.3f` or `2f`, and `BitikTheme` asks no phone in a preview: its sizes are Compose's own table, which has
  the numbers of Android 15 (`FontScaleFixtureTest` in `:core:design`). `PreviewsHaveTheNewestSizes` in the gallery stops the render
  if a preview has other sizes. (The renderer calls itself Android 13; that is not what its pictures show.)

The comparison ends with a line that says which Android the large-text pairs stand for.

**Other densities.** Everything else is drawn at 2.625 px per dp, where the components were first made to fit. At another density a
browser and Compose round in other places: 6 dp are 15.75 px at 2.625, 19.5 px at 3.25 and 18 px at 3. A component is right at all of
them only if it adds its lengths before it rounds (`WholePixels.kt` in `:core:design`); `--phone` is what shows whether it does. The
renderer has no 520 dpi: the preview of the owner's phone asks for the next step (560) and lays the piece out at 3.25 itself (`OnThePhone`
in `Parity.kt`). The limits of "Verdicts" are in pixels and were measured at 2.625; at 3.25 a pixel is a smaller part of a dp, so a
difference of one pixel means less.

Every preview is rendered in every run (the optional pictures too: they wait, listed under NOT COMPARED); the web side captures the
optional variants only when asked.

## Reading a spec sheet

All lengths are dp (= CSS px), all boxes relative to the piece. `children` is the tree as built; empty values are left out.

| In the sheet | In Compose |
|---|---|
| `picture.elementPx` | the size to hit, in px at 2.625 px/dp |
| `behind` | `behind` of `ParityStage` |
| `picture.bleedDp`, `shadow` | `room = shadowRoom(…)` of `ParityStage`: the same room from the shadow's token, at every density |
| `border.devicePx: 2` for a CSS `1px` | **not `1.dp`** (that draws 3 px). The browser cuts a border down to whole pixels: `floor(1.dp.toPx())` |
| `padding` + `border.width` | both are inside the box |
| `shadow {x, y, blur, color @alpha}` | `bitikShadow` of `:core:design`: Android makes another sigma of the same number than CSS |
| `outline {width, offset}` | `focusRing`. The browser cuts both to whole pixels: `2px` and `2px` are 5 px and 5 px here, not 5.25 |
| `opacity` with a `shadow` | a layer (`alpha`, `graphicsLayer`) is as large as its element and cuts the shadow off: put the room inside it |
| `font.lineHeight` | `LineHeightStyle(Center, Trim.None)`. Compose rounds each line up to whole pixels: three lines of 16.8 dp are 3 px taller than on the web, and need 16.76 |
| `letterSpacingEm` | `letterSpacing = 0.03.em` |
| `text[].box`, `baseline`, `ink`, `glyphs` | where the line sits, how far the letters reach, `[letter, left, width]` for each |
| `text[].visible` | what is left of the line after cutting (`ellipsis`, `maxLines`) |
| `svg` | the icon's own drawing |
| `::after` with `box` | a drawn part without an element, such as the knob of a switch |

- Use `textMotion = TextMotion.Animated` (`BitikType` does). The default rounds every letter's width to whole pixels.
- **Rounding adds up.** Compose rounds every padding, gap and icon by itself, the browser adds first. 12 + 36 + 12 dp are 159 px in a `Row` and
  157.5 on the web. A row that is 2 px off without a wrong value in it needs a layout of its own that adds the exact lengths and rounds each
  place once: `WholePixels.kt` in `:core:design` says how (`ValueRow`, `PixelRows`, the recent row). Do not take the pixel out of one gap:
  that is right at one density and wrong at the next (`--phone`).
- `fontsUsed`: the `latin-ext` files (ş, ğ, ı) call themselves "GolosText-Regular" in every weight; their weight is right. Weight 700 in the CSS
  is drawn with the 600 file: there is no bolder one.

## Verdicts

Every check gives PASS, REVIEW or FAIL, and a pair is as good as its worst check. The score only sorts the report.

| Check | What it does | PASS | REVIEW | Noise (Chromium 158) | Least error |
|---|---|---|---|---|---|
| size | of the picture; if this fails, nothing else is judged | ≤ 1 px | – | 1 | 2 (0.8 dp) |
| fill, behind | flat colours, both ways; what lies behind | equal | – | 0 | 1 step |
| … where something is half transparent | each renderer rounds the mix | ≤ 1 step | – | 1 | 2 (page pill, opaque) |
| text … letters | each letter laid over its counterpart: the largest one-sided difference in 3 × 3 px | ≤ 0.22 | ≤ 0.35 | 0.14 | 0.75 |
| text … position | where the ink begins and ends | ≤ 1.25 px | ≤ 1.9 | 1.1 | 2.0 |
| text … length | longer or higher: size, letter spacing, rounded widths | ≤ 0.65 px | ≤ 1.2 | 0.4 | 1.0 (0.1 px spacing) |
| text … weight | amount of ink | ± 8 % | ± 10 % | 5 % (7 % with the browser of CI) | 14 % |
| text, icon … colour | of fully covered pixels | equal | – | 0 | 1 step |
| icon … drawing | as for a letter; also covers and drawings of several colours | ≤ 0.22 | ≤ 0.35 | 0.13 | 0.29 (thinner stroke) |
| icon … position / size | | ≤ 1.4 / 0.8 px | ≤ 1.9 / 1.3 | 1.3 / 0.5 | 2.0 / 2.7 |
| icon … ink | | ± 6.5 % | ± 10 % | 4 % | 17 % |
| box … edges | of every box with a background or border | ≤ 1.05 px | ≤ 1.6 | 1.0 | 2.0 |
| … on the box it lies on | a knob on its switch | ≤ 0.75 px | ≤ 1.5 | 0.5 | 1.0 (0.5 dp) |
| box … radius | from the area a corner leaves empty | ≤ 0.45 dp | ≤ 0.85 | 0.4 | 0.95 (1 dp) |
| box … corner | where a radius cannot be measured: laid over each other | ≤ 0.27 | ≤ 0.4 | 0.22 | 0.49 |
| box … border | colour equal; thickness. Under a ring inside the box: covered on both sides | ≤ 0.35 px | ≤ 0.6 | 0.3 | 0.7 |
| outline … thickness, place | the focus ring, on all four sides, against its box where that can be seen | ≤ 0.35 px | ≤ 0.6 | 0.0 | 1 |
| outline … sharpness | how much of its two edges is half covered: a ring off the pixel grid is blurred | ≤ 0.2 px | ≤ 0.35 | 0.01 | 0.5 (a quarter of a pixel) |
| outline … colour, corners | equal; laid over each other. A corner that a round card cuts off on the web must be missing here too | as above | | 0 | 1 step |
| box … shadow | along the four normals | ≤ 2.3 steps | + 4 % of its darkest | 2.1 | 2.6 (1 dp offset) |
| surroundings | the rest of the shadow, without the focus ring, which has the outline checks | ≤ 3 steps | ≤ 4.5 | 2.0 | 3.0 |
| structure, largest lump | edge pixels without a counterpart, for what no other check looks at | ≤ 3 %, 16 px | ≤ 8 %, 40 px | 0.3 %, 9 px | – |

*Noise* is the most in the 64 pairs of `--demo`, where nothing is wrong, measured with Chromium 158.0.8127 and unhinted letters (`phoneArgs` in
`tests/lib/app.js`); another build smooths a little differently, so the run and its report end with the browser that drew the web side. *least error* the least that a deliberate mistake gave, in rendered
Compose previews and altered web renders. The limits are in `thresholds.js`; change one only with new measurements, and write them there.

## What the tool cannot see

- **REVIEW by design**, because the numbers lie too close to the noise: letter spacing off by 0.1 px on a short word (1.0 px of length), a faint shadow
  1 dp too low (2.6 steps), a knob 1 px off its place, a radius off by half a dp.
- **PASS although it may be meant otherwise**: anything moved by one pixel (0.4 dp) as a whole. Correct pieces do that too. A font size off by 0.2 sp
  on two or three letters. A letter that looks exactly like another (Latin B, Cyrillic В).
- **On a whole screen**: a shadow of 2 or 3 steps that is missing (4 are seen); something under a scrim, or both floating buttons together, moved by exactly
  one pixel, which is the tolerance everywhere.
- **The real window of a dialog, a sheet or a menu.** In a preview it is drawn in its place in the screen (`LocalDialogsInPlace`): how dark Android makes
  what lies under it, the window's size, its insets and the keyboard are for a device.
- Motion, touch feedback, scrolling, focus order; TalkBack, contrast, tap targets. What a tap does is in the gallery's `behaviour/`.
- A real phone: these are 420 dpi pictures made on a computer. Other densities round differently (`--phone` shows two of them, 480 and 520 dpi).
- **The width of the owner's phone in pixels.** 394 dp at 3.25 px per dp are 1280.5 px: the capture's browser makes 1281 of them, and a
  phone with a screen of 1280 px calls itself 394 dp too. Which of the two the phone has is not known here. It makes no difference to the
  rule: asked at both widths, Chromium rounds a half up on the screen (what hangs 214.5 px from the end of a row begins at 963 in a row of 1177 px and
  at 962 in one of 1176; the content of a dialog ends at 1167 on both), and so do the components, which take the width from the window's
  pixels (`ComponentsTest` has both). Pictures are compared at 1281; at 1280 the gallery's layout check looks (`CheckOwnersPhone`).
- What a target leaves out (`hide`), and widths, themes and languages that are not among its variants.
- Of a photograph or another picture whose content is not part of the piece: nothing.

## How the web is photographed

The real app from `assets/` (or the reference), through the harness of the browser tests, with the time fixed, animations off, fonts loaded, and the page at rest. Chromium
runs with its *own* pixel ratio of 2.625 (`--force-device-scale-factor`), which lays out in device pixels as a phone does. Playwright's
`deviceScaleFactor` only enlarges a layout made at 1, with 3 px borders and line heights rounded to whole dp. Room for a shadow is three sigmas of it; the capture stops
when the picture does not end in the plain background.

**A focus ring needs nothing from you.** Chromium paints a page in tiles, and the corner pixels of the same ring differ with where a tile ends. So the
capture gives whatever has a ring *outside* its box a layer of its own, and puts a piece that has a ring itself on whole device pixels (by half of one at
most): a box of 115.5 px is then 116 px, as in Compose. Use `move` only to get a piece away from the edge of the screen.

**A piece whose size is no whole number of pixels** is painted a pixel wider or narrower by the part of a pixel it begins at: a browser paints
from the rounded left edge to the rounded right edge. Where the place on the page is one of many (a cover in its strip, 260.48 px wide at
130 %), the target says `whole: true`, and the capture puts the piece on whole device pixels like a ringed one: there it has its size rounded,
which is what Compose makes of it at every text size and density. No `move` by a part of a pixel that was found for one size. A dialog says
`wholeTop: true`: it knows where it stands between the sides of the screen, not how far down.

**A piece that is cut off by the edge of the screen or by its own scrolling** (a row of sheet tabs, "Nusxa" under a JSON) says `cut: true`:
what is not seen is left out of the spec sheet, and what is seen in part is judged by the picture and its colours; `asPicture` names more of
those. **`noLayer: true`** is for a focus ring in such a row: the ring otherwise gets a layer of its own, and that moved its neighbours by a pixel.

**An edge at exactly half a pixel** comes to JavaScript as 1652.4999999, and the browser, which counts in 64ths of a pixel, paints from 1653.
The capture rounds to 64ths first; before it did, the picture of such a piece (a toast at 130 %, a dialog at 412 dp) began a row or a column
before the piece, and the comparison was a pixel off without saying so. For the same reason the places in a spec sheet have four decimals of
a dp, and the comparison rounds to 64ths too (`pixelsOf` in `lib/measure.js`): with two decimals the switch of a settings row, from 962.5 px at
3.25 px per dp, was looked for at 962, and its edge was taken for the shadow of its knob.

One browser is open at a time (one for each width and density, one after the other): the machine is shared.

**Monospace.** The journal of Diagnostika is drawn in the phone's own `monospace`. The previews' renderer has Android's Droid Sans Mono, so a state with
`mono: true` gives Chromium the same file: `fonts/DroidSansMono.ttf`, from `data/fonts` of `layoutlib-runtime-16.1.0-jdk17.jar` (Apache 2.0). It is in no
package. Android does not break a line after a hyphen that stands before a digit ("1-10"), Chromium does. On a phone a line of the journal
may therefore end a word earlier than on the web; the samples avoid it, because a FAIL cannot be accepted and a character put in would be copied along.

**A text the app does not have**, such as one that breaks at a hyphen: the step `['text', selector, text]` puts it in the place of the element's
only text. Leave a few dp between the end of each line and its room, or the two renderers may break it at different words by a hair.

Two captures of the same build are equal byte for byte.

## The demo

`gallery/…/parity/demo/Demo.kt`: fourteen pieces copied by hand from their sheets. They are no components; they show that the chain works and
measure the noise that the limits stand on. They need the app's fonts in `:core:design`; without them `run.js --demo` stops with exit code 2.
The default run does not look at them.

## Self-test

`node --test tests/parity/compare.test.js`: the mathematics on drawn pictures and the command's rules. No browser, no Gradle, about ten seconds.
