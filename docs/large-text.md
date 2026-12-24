# Large text: how the interface follows the phone's font size

The interface has the size the user chose in the phone's settings; documents keep their own zoom. This page is for
whoever writes or changes a web screen. The numbers come from the phone, never from a formula of ours.

## How it works

1. A font size of the interface is written `var(--sp15,15px)`: "15 sp". The px behind the comma is the size at 100 %, and the
   name says which size the phone is asked for.
2. `web/textsize.js`, in the `<head>` of all three pages, asks the bridge (`textSizes`, `TextSizes.kt`) what this phone makes of
   every half size from 8 to 40 sp and sets those that differ as `--sp8` … `--sp15-5` … `--sp40` on `<html>`, before the first
   paint, with how much larger each is as `--x8` … `--x40`. `TextSizes.kt` uses `TypedValue.applyDimension(COMPLEX_UNIT_SP, …)`.
3. At 100 %, and in a browser without the bridge, nothing is set: the px count, and the page is what it was without all this.
4. When the setting changes, the screen is not recreated (`fontScale` in `configChanges`). `onConfigurationChanged` calls
   `BitikText.refresh()`; the open document stays where it was, and `bitik:text` fires on `document`.

`setTextZoom(100)` stays: a text zoom would enlarge the documents too.

**Range: 80 % to 200 %** (`TextSizes.MIN`, `MAX`); beyond it the text has the size of the nearest end. 200 % is the most Android's own
settings offer and the end of its table: above, Android returns to the plain factor and a 30 sp title would jump from 38 to 60 dp and more.
Below 80 % the smallest letters (10 sp) would fall under 8 px, the least a WebView draws. For the same reason 9 sp is
8 px, not 7.65, at 85 %. Diagnostika shows the size in use, and the phone's where it is another.

## Writing CSS

| You want | Write |
|---|---|
| a text size | `font-size:var(--sp15,15px)`; with a half: `var(--sp15-5,15.5px)` |
| the short form | `font:600 var(--sp14,14px)/1.2 var(--ui)` |
| a line height, letter spacing | a number, `em`. Never px |
| a box that holds text | `min-height:44px` and a padding, not `height:44px` |
| a length that follows a text | in the same element `em`; elsewhere `calc(36px * var(--x10,1))`: 36 px, times what 10 sp grow by |
| … by half of it, and never less than at 100 % | `max(84px, calc(84px * (1 + (var(--x12,1) - 1) / 2)))`: 84 px, 126 px at 200 % |
| a rule for larger text only | `:root[data-text="larger"] .x{…}`: there above 100 %, not at 100 % or below |
| other layout when the text needs more room | `flex-wrap` with a sensible `flex-basis`; or `@container` in `em`, below |
| a word that is broken only if it must be | `overflow-wrap:break-word`. `anywhere` also lets a flex item shrink to one letter |

- `@media` does not know the text size. A container query in `em` does: it counts in letters of the container's own size. "420 px, times what
  14 sp grow by" is a container with `container-type:inline-size;font-size:var(--sp14,14px)` and `@container (max-width:29.99em)`
  (30 × 14 = 420). Below 100 % it gives way earlier, so keep the `@media` rule beside it.
- **Not** following: icons, switches, paddings, gaps, borders, radii, and everything inside a document. A document starts at
  `.zin` (viewer) and `.doc` (editor), which reset the inherited size to a plain px. What the app draws on the page itself (page number in
  the corner, column letters, slide number, page break) is part of the page.
- A plain px font size is an error unless it is in `FIXED` in `tests/textsize.test.js`, with its reason: a document's content.
- `CssDriftTest` compares the CSS as it is at 100 %: `var(--sp15,15px)` counts as `15px`, `calc(36px * var(--x10,1))` as `36px`. A calc
  with something else in it (`vw`, `%`) stays as it is written and needs its line in `CssSizeMap.kt`. If a `height` becomes a
  `min-height`, its line moves too; a new selector or `@container` needs one.

## Writing JavaScript

- HTML in a template: `style="font-size:var(--sp14,14px)"`. Never `e.style.fontSize = '14px'`.
- Whatever was placed by its measured size (a menu under its button) is placed again on `bitik:text`
  (`document.addEventListener('bitik:text', …)`; `placeMenu` in `i18n-core.js` is an example). CSS follows by itself.
- `BitikText.scale` is for showing (Diagnostika), not for sums: since Android 14 sizes do not grow alike.

## Testing a screen

```js
const L = require('./lib/textsize');
const page = await L.openAt(browser, 'index.html', 1, { lang: 'ru', viewport: { width: 320, height: 640 } });
await page.click('#setBtn');
await L.assertScreen(page, '#settings');                 // at 130 % and 200 %, compared with 100 %
await L.assertScreen(page, '#settings', { scales: [.85, 1.3, 2], android: 13 });   // Android 7-13: larger titles
await L.setPhone(page, 2);                               // to look, or to test something else at 200 %
```

`assertScreen` leaves the page in its state, changes only the phone's setting, and fails with a list: **clipped**, **off the screen**,
**sticks out** (of its card or button), **overlap**, **covered**, **out of reach** (a finger does not find the control, also after scrolling),
**smaller** (a control below 48 px that was larger at 100 %), **broken word**. What is as bad at 100 % is not reported.
`checkScreen` answers the same as data, with a second list, `look`, that a person must judge: texts that end in "…" now, words wider
than a line. `shot: scale => file` takes pictures. Give it the dialog or menu itself, not the page behind it, and not an area
with a document in it.

It does not see: whether it looks good, colours, whether a cut text still makes sense, or a control in a closed menu. Test 360 and
320 px, the five languages, and Android 13 as well as 15: on Android 7-13 a 30 sp title is 60 px at 200 %, on 14 and later 38.

Sizes in the tests come from `tests/fixtures/font-scale.json`, made by Android's own classes (`node tests/lib/font-scale-fixture.js`) for
three behaviours: 13 (7-13), 14, 15 (15 and 16). `FontScaleFixtureTest` holds Compose against the same file.
Parity at 130 %: `node tests/parity/run.js --large-text`.

## Layout rules

One set for the web screens and the native components. Changes go through the integrator.

Decided by the integrator on a proposal of the native engineer. The web screens are what ships; the native pieces must
come out equal. Whoever finds that a rule does not work on a real screen says so to the integrator (who updates this
file) instead of quietly doing something else. At 100 % none of these rules changes a pixel.

### Sizes
- A text of N sp is as large as the PHONE makes it: `TypedValue.applyDimension(COMPLEX_UNIT_SP, N, metrics)`.
  Measured by running the framework's own FontScaleConverterFactory (one build of 14, six of 15, three of 16):
  - Android 7–13: the plain factor at every scale (there is no table in the system).
  - Android 14 alone: the plain factor below 1.15; from 1.15 on the non-linear table.
  - Android 15 and 16: the non-linear table from 1.03/1.05 on (at 1.1, 14 sp = 15.6 dp; on Android 14 it is 15.4) —
    the same numbers as Compose 1.13's own table at every scale compared (1.05, 1.1, 1.15, 1.2, 1.3, 2.0).
  - Above 2.0: the plain factor (14 and 16 checked at 2.2), as in Compose.
  Compose 1.13 uses its table on every Android version, so raw Compose `sp` is NOT the truth on Android 7–14: the web
  takes its numbers from TypedValue on the device, `BitikTheme` converts as the phone does, and the test fixture names
  the Android version its numbers are for (13, 14, 15+).

### What stays in dp (does not grow)
- Icons, switches, paddings, gaps, borders, radii, icon-only buttons, the document.

### What grows
- A fixed height that holds text becomes a minimum height (search field 44, name field 48, tags, page pill 44,
  floating button 52, rows 52): the box grows with its text, never clips it.
- File-type tile: 36 dp × (size of its 10 sp letters / 10).
- Favourite cover: wider by half of its name's growth (84 dp → 126 dp at 200 %), so that a name still has whole words
  and the tag fits on the page.
  Never narrower than at 100 % (at 85 % it stays 84 dp), while the file tile does shrink at 85 %. The tag on a cover
  keeps its 16 dp from the bottom.
- The app honours a phone setting from 0.8 to 2.0 and clamps outside it (web and `BitikTheme` alike).

### What wraps
- Recent row: when the texts would get less than 40 % of the row's width, the star and the time go to a line of their
  own under the facts.
- Shelf caption and settings row: when the longest word of the text does not fit beside the button / value, that
  button / value goes to the next line (flex-wrap).
- Shelf caption: its button stays at the RIGHT edge when it is on a line of its own.
- Settings row AND menu row with a value ("1024 / 2048", a language with its flag): when the text's longest word does
  not fit beside the value, the value (with its flag) goes UNDER THE TEXT, at the text's left edge, 2 dp below it, and
  may reach to the row's right padding; the icon and the arrow stay centred on the text line. A switch never moves.
- Dialog buttons: at 100 % they shrink as today. When text is larger than 100 % and both do not fit side by side in one
  line, the second goes UNDER the first: both right-aligned, natural width, same height, 8 dp apart
  (web: flex-wrap:wrap with justify-content:flex-end, only at large text).
- Viewer bar: the 420 dp limit from which the edit button shows its words is multiplied by the growth of the button's
  14 sp text (at 200 %: 780 dp); below it the narrow bar with the icon only.
- A word is broken only when it is wider than a whole line.
- The toast keeps its present rule (it already wraps).
- "…" only where there is one at 100 %, with ONE exception: the search field's placeholder, which cannot wrap, ends in
  "…" when it does not fit (web: text-overflow:ellipsis with :placeholder-shown).

### Always
- Dialogs, sheets and menus that become taller than the screen scroll inside; their buttons stay reachable.
- Touch targets are never smaller than at 100 %.
- The floating buttons stay in reach and do not cover the last row for good (the list can be scrolled past them).
