# Large text: how the interface follows the phone's font size

The interface has the size the user chose in the phone's settings, or another one that they chose in Bitik's own
([below](#the-users-own-choice)); documents keep their own zoom. This page is for
whoever writes or changes a web screen. The numbers come from the phone, never from a formula of ours.

## How it works

1. A font size of the interface is written `var(--sp15,15px)`: "15 sp". The px behind the comma is the size at 100 %, and the
   name says which size the phone is asked for.
2. `web/textsize.js`, in the `<head>` of all three pages, asks the bridge (`textSizes`, `TextSizes.kt`) what this phone makes of
   every half size from 8 to 40 sp and sets those that differ as `--sp8` … `--sp15-5` … `--sp40` on `<html>`, before the first
   paint, with how much larger each is as `--x8` … `--x40`. `TextSizes.kt` uses `TypedValue.applyDimension(COMPLEX_UNIT_SP, …)`.
3. At 100 %, and in a browser without the bridge, nothing is set: the px count, and the page is what it was without all this.
4. When the setting changes, the screen is not recreated (`fontScale` in `configChanges`). `MainActivity.syncText` compares the phone's
   font size with the one the page was last given its sizes for and, when they differ, runs `BitikText.refresh()` in the page; the open
   document stays where it was, and `bitik:text` fires on `document`. It is called from four places, because Android does not always
   say that the font size changed: `onConfigurationChanged`, the application's own `ComponentCallbacks`, `onResume` and
   `onWindowFocusChanged`. (Android 7.0, by its sources, notes every screen it starts at the font size 1.0, so a change to exactly
   100 % is "no change" there and `onConfigurationChanged` is not called; on its emulator in CI a screen started at 130 % never heard
   of the change back.) A turn of the phone or the keyboard does not make the page ask.
5. The log says what happened, in fixed words and numbers (tag `Bitik`; the emulator tests read it): `text: phone 1.3, used 1.3,
   14 sp = 18.8 dp` each time a page was given its sizes; `font: resume, screen 1.0, application 1.0, page 1.3: asking the page` and
   `font: the page answered changed 1 1` when the Android side noticed a change.

`setTextZoom(100)` stays: a text zoom would enlarge the documents too.

The native link dialog ("open this address?") is Android's own and has Android's text (at a chosen size: `TextSizes.forAndroid`); one that is open while the font size changes
keeps its size until it is opened again. The player screen, like the other native ones, takes a new font size when it is made again.

**Range: 80 % to 200 %** (`TextSetting.LEAST`, `MOST`); beyond it the text has the size of the nearest end. 200 % is the most Android's own
settings offer and the end of its table: above, Android returns to the plain factor and a 30 sp title would jump from 38 to 60 dp and more.
Below 80 % the smallest letters (10 sp) would fall under 8 px, the least a WebView draws. For the same reason 9 sp is
8 px, not 7.65, at 85 %: in the WebView, and in a test browser started with `L.launch()`, which has the same limit. A browser from
`app.launch()` has none and lays such a text out at 7.65 px. Diagnostika shows the size in use, and the phone's where it is another.

## The user's own choice

Settings › "Yozuv kattaligi": "Telefondagidek" (as on the phone, the default), 100, 115, 130, 150, 175 or 200 %. It holds for everything
that otherwise follows the phone: the native pages, the web bars and dialogs, the editor, the licences, files opened from another app, and
the player, and what Android draws for us (the link dialog). Documents do not change. Toasts of Android's own and its file chooser go by the phone.

- **One place decides**: `TextSizes.of` (`:app`) makes a `TextSetting` (`:core:rules`) of the phone's font size and the choice, and
  `TextSetting.used` is what counts. Nobody else reads `fontScale` (`TextSizesTest` looks for it in the sources). What a size makes of a text of
  N sp is still Android's answer, asked of a context with that font size, by both sides in the same way: the pages get it from `textSizes` as
  `scale` beside `phone`, the native screens by `BitikTheme(dark, fontScale)`. `web/textsize.js` knows nothing of the choice and need not.
- **Kept** in the small settings file (`shared_prefs/bitik.xml`, key `text`, the per cent as a number) with the language and the theme:
  read before the first frame, whatever the database does, and part of Android's backup. Nothing there means the phone's size, so an update changes nothing;
  so does anything that is not one of the six numbers. It is not in the store: no page has this setting.
- **A new choice** reaches every open screen of the app through a listener on that file, which calls `syncText("chosen", …)`: the way
  that a change of the phone's font size takes. The `font:` lines of the log then also say `chosen 150`, or `none chosen` when it is taken back.
- Diagnostika says that the size was chosen in Bitik, and what the phone is set to.
- The menu stays open after a choice. So one size after the other can be looked at, and at 200 % the way back is still under the finger.
- The pictures of `tests/parity` have no row for it, for the web page they are compared with never had one: `SettingsState.text` is null there.

### Xiaomi

Known: on Xiaomi phones the largest step of the font size looks about twice as large on the phone's own screens, while an app is told 1.5
(`Configuration.fontScale`). Bitik goes along up to 200 % and cuts nothing there: 150 % is all it hears. Hence the choice above.

Not known: whether `Settings.System.FONT_SCALE`, which an app may read without a permission, holds the larger number on these phones. So
nothing goes by it. Diagnostika has a line for it (`Settings.System.FONT_SCALE: 200%`) when it is not the number the app is told; without
that line the two are the same, or there is none to read. Should it turn out to be the larger one, "as on the phone" could follow it: that is a decision to take
then, for it would change the text of everybody who has such a phone.

## Writing CSS

| You want | Write |
|---|---|
| a text size | `font-size:var(--sp15,15px)`; with a half: `var(--sp15-5,15.5px)` |
| the short form | `font:600 var(--sp14,14px)/1.2 var(--ui)` |
| a line height, letter spacing | a number, `em`. Never px |
| a box that holds text | `min-height:44px` and a padding, not `height:44px` |
| a length that follows a text | in the same element `em`; elsewhere `calc(36px * var(--x10,1))`: 36 px, times what 10 sp grow by |
| … by half of it, and never less than at 100 % | `:root[data-text="larger"] .x{width:calc(84px * (.5 + var(--x12,1) / 2))}`: 84 px, 126 px at 200 %. Behind the mark it can only be more than at 100 %, so it needs no `max()`. Write the factor as `(.5 + x / 2)`, not `(1 + (x - 1) / 2)`: in the second form a wrong `/ 3` is invisible at 100 %, and the guard that compares the CSS as it is at 100 % cannot see it |
| a control's own width that follows its text | behind `:root[data-text="larger"]` as well: below 100 % it keeps its width |
| a rule for larger text only | `:root[data-text="larger"] .x{…}`: there above 100 %, not at 100 % or below |
| a rule for smaller text only | `:root[data-text="smaller"] .x{…}`: there below 100 % only. This is where a control is kept from shrinking with its letters (`min-height`, a larger padding). Never write such a number ungated: a `min-height` read off a rendered text is right for one font on one machine and makes the control 1 px taller at 100 % on a phone whose font has other line metrics; and a `padding:max(…)` that an old WebView cannot compute leaves the control with no padding at all |
| other layout when the text needs more room | `flex-wrap` with a sensible `flex-basis`; or `@container` in `em`, below |
| a word that is broken only if it must be | `overflow-wrap:break-word`. `anywhere` also lets a flex item shrink to one letter |

- `@media` does not know the text size. A container query in `em` does: it counts in letters of the container's own size. "420 px, times what
  14 sp grow by" is `:root[data-text="larger"] .x{container:x/inline-size;font-size:var(--sp14,14px)}` and
  `@container x (max-width:29.99em)` (30 × 14 = 420), with the `@media` rule beside it, which alone decides at 100 % and below. The
  container stands behind the mark because its font size is inherited: give every child of it the body's size back, or a size of its own.
- **Not** following: icons, switches, paddings, gaps, borders, radii, and everything inside a document. A document starts at
  `.zin` (viewer) and `.doc` (editor), which reset the inherited size to a plain px. What the app draws on the page itself (page number in
  the corner, column letters, slide number, page break) is part of the page.
- A plain px font size is an error unless it is in `FIXED` in `tests/web/textsize.test.js`, with its reason: a document's content. The test
  reads the sources and also refuses `initial`, a px line height (also inside `font:… /20px`), px `letter-spacing` and `word-spacing`,
  `rem`, `text-size-adjust`, `<font>`, a `font-size` attribute, and a size that a script sets or puts together in any way.
- **At 100 % the CSS is the text of 3.11.0.** Everything that is not behind a `data-text` mark, a container query in `em` that cannot
  match at 100 %, or a factor that is exactly 1 there, is what it was before large text, apart from the notation
  `var(--spN,Npx)` and a `height` that became a `min-height` with the same number. `tests/lib/css-at-100.js` holds every sheet, the
  whole of `web/index.html` with its `style="…"` included, to that, rule by rule, against `tests/fixtures/css-at-100/` (the text of
  3.11.0 as released, commit 22a5617); each allowed difference stands there with its reason. Why so strict: a
  `min-height:33px` read off a render at the test machine's pixel ratio of 1 made a tab 32.67 → 33 px on every real phone (their
  line boxes are fractions of a px), and `padding:max(…)` took every button's padding away on a WebView that cannot compute it.
- **Older WebViews.** `@container` needs WebView 105: an older one drops the rule, so there the layout for large text rests on the
  `@media` rule beside it alone. A declaration with `var()` in it that the browser cannot compute (`max()` below WebView 79) does not
  fall back to an earlier declaration of the same property: it becomes `unset`. Version 3.11.0 already needs `:has()` (105) and
  `color-mix` (111) elsewhere, so the oldest WebView on which the pages are right is what it was.
- A document shown inside the page (Word saved as HTML) brings class names, ids and CSS variables of its own. `showWordHtml` gives
  its class names a prefix (`bd-`), so that a `class="note"` in a file does not take the app's rule for `.note`; the file's own
  `[class…]` rules are pointed at the original value, kept in `data-bd-class`. The app's `--spN` and `--xN` are reset on `.zin`, so that no
  `var(--sp30,12px)` of a file finds them. An id is renamed only where an element of the app has the same one. Write nothing that
  relies on a class of a document. A rule for larger text that reaches into the viewer needs a class in its selector
  (`.pgwrap #pgNow`).
- `CssDriftTest` compares the CSS as it is at 100 %: `var(--sp15,15px)` counts as `15px`, `calc(36px * var(--x10,1))` as `36px`. A calc
  with something else in it (`vw`, `%`) stays as it is written and needs its line in `CssSizeMap.kt`. If a `height` becomes a
  `min-height`, its line moves too; a new selector or `@container` needs one.

## Writing JavaScript

- HTML in a template: `style="font-size:var(--sp14,14px)"`. Never `e.style.fontSize = '14px'`.
- Whatever was placed by its measured size (a menu under its button) is placed again on `bitik:text`
  (`document.addEventListener('bitik:text', …)`; `placeMenu` in `i18n-core.js` is an example). CSS follows by itself.
- `BitikText.scale` is for showing (Diagnostika), not for sums: since Android 14 sizes do not grow alike.
- A hook that a page looks for on `window` must be asked for as a function (`typeof window.x === 'function'`), never as `window.x &&`:
  a document in the page can have an element with that id, and the window answers the name with the element.
- **A script that follows the text writes nothing at 100 %, and never an inherited custom property on an ancestor of a document.**
  One such property on the viewer's body restyled every element of an open Word file each time it was written: five taps on full
  screen took 2.2 s instead of 70 ms on a long file, at 100 % too. Set the one length on the one element that needs it, only above
  100 %, only when it changes; a test counts the style writes (`tests/web/largetext-viewer.test.js`).

## Testing a screen

**At 100 %, compare at a phone's pixel ratio, and with a second font.** A comparison of the boxes before and after at the test
machine's ratio of 1 proves nothing about phones: 0 of 521 states differed there while 374 differed at 2.625 and 3
(`--force-device-scale-factor`, `app.phoneArgs` in `tests/lib/app.js`), and as many with `--ui` forced to Roboto. `tests/lib/at-100.js`
walks the states of a page (the viewer's too: `--part viewer`, `--sizes` for the font sizes) and compares every box with another
build's; each large-text test file keeps one such check.

```js
const L = require('../lib/textsize');
const browser = await L.launch();                        // like app.launch(), with the WebView's least letter size of 8 px
const page = await L.openAt(browser, 'index.html', 1, { lang: 'ru', viewport: { width: 320, height: 640 } });
await page.click('#setBtn');
await L.assertScreen(page, '#settings');                 // at 130 % and 200 %, compared with 100 %
await L.assertScreen(page, '#settings', { scales: [.85, 1.3, 2], android: 13 });   // Android 7-13: larger titles
await L.assertScreen(page, '#recent', { ignore: [/^shortened: .* in b\.name/] });   // a file's name: shortened at 100 % too when long
await L.setPhone(page, 2);                               // to look, or to test something else at 200 %
```

`assertScreen` leaves the page in its state, changes only the phone's setting and sets it back at the end to what it was. It fails with
a list. What is as bad at 100 % is not reported.

| Line | What it is |
|---|---|
| **clipped** | a text or control cut by a box: `overflow`, `contain:paint`, a `clip-path` |
| **off the screen** | outside the screen where nothing scrolls |
| **sticks out** | of its card or button |
| **overlap** | two texts, two controls, or a text on a picture (also a button's label on its own icon) |
| **covered** | a text under something painted over it |
| **out of reach** | a finger does not find the control, also after scrolling; or the control is gone |
| **smaller** | a control below 48 px that was larger at 100 % |
| **squeezed** | an icon or picture (`svg`, `img`) smaller than at 100 %, at a size above 100 % |
| **scrolls sideways** | a pane, or the page, in which something is wider than it now and was not at 100 %. `overflow-y:auto` makes `overflow-x` `auto` too, so in Settings, the ⋮ menu and a dialog a row that is too wide is not cut: it lies behind a sideways scroll |
| **broken word** | a word cut in two that would fit into a line of its own |
| **shortened** | a text that ends in "…" now and did not at 100 %. The rule is "no new …"; where a person has decided that this text may be shortened, the line goes into `ignore` with the reason |

`checkScreen` answers the same as data, `{ problems, look }`: `look` holds the "shortened" lines and "broken" (a word wider than a whole
line), which only a person can judge; `ignore` does not apply to `look`. `shot: scale => file` takes pictures. Give it the dialog or
menu itself, not the page behind it, and not an area with a document in it.

A part of the page that is drawn again on `bitik:text` stays the same part for the judge (its controls are not "gone"). A sheet that is
closed by a transform that moves it off the screen is not looked at. A strip that scrolls sideways at 100 % may scroll further. `setPhone`
comes back after two frames and the end of the CSS transitions that are running then.

**It does not see**:
- whether it looks good, colours, whether a cut text still makes sense, a control in a closed menu;
- text that CSS makes (`::before`, `::after` with `content`): it has no box that a script can read. The interface has none today;
- a text under a painted layer that lets touches through (`pointer-events:none`): found only as a pair of texts or controls;
- a `clip-path` that cuts inside its element's own box (it is taken for the border box), and a mask;
- a control that got smaller but is still 48 px or more, and a picture that shrinks below 100 %;
- what a transform that is still running will do: it waits for transitions, not for animations;
- anything outside the root it was given, except a pane around it that scrolls sideways.

Test 360 and 320 px, the five languages, and Android 13 as well as 15: on Android 7-13 a 30 sp title is 60 px at 200 %, on 14 and later 38.

Sizes in the tests come from `tests/fixtures/font-scale.json`, made by Android's own classes (`node tests/lib/font-scale-fixture.js`) for
three behaviours: 13 (7-13), 14, 15 (15 and 16). `FontScaleFixtureTest` holds Compose against the same file, `TextSizesTest` (`:app`) the
answer that the Android side gives the page, and what is a choice and what is not.
Parity: `node tests/parity/run.js` compares every native piece with text at 100 % and 130 %; `--large-text` adds 200 % (both sides with the
sizes of Android 15 and later; the run says so), `--phone` adds the owner's phone (394 dp at 3.25 px per dp) and 360 dp at 3 at 100 %, for
every piece, and both together also 130 and 200 % on those two phones: 941 pairs, the run of CI. The home page and Settings as a whole (`screen-…`) are among them,
at 130 and 200 % and, with both options, at 200 % also on 320 and 800 dp. Not compared: Android 7-14's sizes, single pieces at 320 dp, other
languages at larger text. There only the layout is checked, without the web (`LargeTextCheck` in the gallery: nothing cut, nothing on top of another).

On a device (`tests/device`, CI: API 35 and API 24): the name in the viewer's bar grows and the document under it does not; a change in
front and in the background; 250 % on the phone is 200 % in the app. The accessibility tree gives boxes in whole CSS px, so a line of
a document may be one CSS px higher or lower in it after the bar above has grown by a fraction: the scenarios allow exactly that.

## Layout rules

One set for the web screens and the native components. Changes go through the integrator.

Decided by the integrator on a proposal of the native engineer. The web screens are what ships; the native pieces must
come out equal. Whoever finds that a rule does not work on a real screen says so to the integrator (who updates this
file) instead of quietly doing something else. At 100 % none of these rules changes a pixel.

### Sizes
- A text of N sp is as large as the PHONE makes it: `TypedValue.applyDimension(COMPLEX_UNIT_SP, N, metrics)`.
  Measured by running the framework's own FontScaleConverterFactory (one build of 14, six of 15, three of 16):
  - Android 7–13: the plain factor at every scale (there is no table in the system).
  - Android 14: depends on the build. Early builds (AOSP 14 r1–r37) have tables from 1.15 and use the plain factor
    below it; r50/r61 add a table at 1.1; r74 is identical to Android 15. So "SDK 34" is three different phones:
    never decide by version — ask the phone (TypedValue) for the sizes.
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
- Recent row: when the texts would get less than 50 % of the row's full width, the star and the time go to a line of
  their own under the facts (at the texts' left edge, 1 dp below). Every row is judged alike, as if it had a star
  (14 dp and its 6 dp gap) and a time 3 em wide, em being the size of the time's own 13 sp text (the widest real time,
  "00:00", is 2.78 em; with 3 em no common screen width — 320, 360, 384, 393, 411, 432, 480 dp — is within 4 dp of the
  limit at any text size). So: under, when rowWidth − 12 − tile − 12 − 12 − (20 + 3 × sp13) − 14 < rowWidth / 2, that
  is when rowWidth < 140 dp + 2 × tile + 6 × sp13 (tile = 36 dp × the growth of 10 sp). Beside the texts, star and time
  take their real width and the texts all the rest. (Before: decided per row — a starred row wrapped alone across a
  40 dp band of widths, and plain rows flipped with the digits of their time.)
- Shelf caption: its button stays at the RIGHT edge when it is on a line of its own.
- Settings row AND menu row with a value ("1024 / 2048", a language with its flag), above 100 % only: when the text
  does not fit on ONE line beside the value (was: "when its longest word does not fit" — that flipped between two
  equally tall forms at neighbouring widths), the value (with its flag) goes UNDER THE TEXT, at the text's left edge, 2 dp below it, and
  may reach to the row's right padding; the icon and the arrow stay centred on the text line. A switch never moves.
- Dialog buttons: at 100 % they shrink as today. When text is larger than 100 % and both do not fit side by side in one
  line, the second goes UNDER the first: both right-aligned, natural width, same height, 8 dp apart
  (web: flex-wrap:wrap with justify-content:flex-end, only at large text).
- Viewer bar: the 420 dp limit from which the edit button shows its words is multiplied by the growth of the button's
  14 sp text (at 200 %: 780 dp); below it the narrow bar with the icon only.
- Viewer bar, above 100 % only: when the title would have room for fewer than 8 of its own letters (8 em of the title's
  size), the file-type tag is not shown — the facts line under the title already names the type ("PDF · 2,4 KB").
  (At 200 % on 320 dp the bar showed "Taq…".)
- A word is broken only when it is wider than a whole line.
- The toast, above 100 % only: it may be as wide as the screen less 16 dp on each side (at 100 % it is at most half the
  screen wide — an accident of how it is centred, kept at 100 %; at 200 % that made a two-sentence toast 8 lines high).
  The editor's toast already does this.
- The main floating button ("Fayl oçiş"), above 100 % only: when its label does not fit on one line beside the
  new-document button it wraps to two lines (left-aligned, 8 dp above and below, the corner radius stays 26 dp, the
  icon centred on the whole label); "…" only if a single word is wider than the button. (At 200 % it read "Открыть …".)
- "…" only where there is one at 100 %, with ONE exception: the search field's placeholder, which cannot wrap, ends in
  "…" when it does not fit (web: text-overflow:ellipsis with :placeholder-shown).

### Below 100 %
- A control must not get smaller than at 100 % when its letters shrink. Every rule that sees to that is gated by
  `:root[data-text="smaller"]` (the page sets it below 100 %; `"larger"` above). Never ungated: a `min-height` read off a
  rendered text is right for one font on one machine (it made two controls 1 px taller at 100 % with Roboto), and a
  `padding:max(…)` that an old WebView cannot compute leaves a button with no padding at all. At 100 % the CSS of the
  controls is what it was in 3.11.0.

### Always
- Dialogs, sheets and menus that become taller than the screen scroll inside; their buttons stay reachable.
- Touch targets are never smaller than at 100 %.
- The floating buttons stay in reach and do not cover the last row for good (the list can be scrolled past them).

### Screens with rules of their own (decided by their engineers, judged sound in review)
- Find bar of the viewer: when the field would have room for fewer than five letters it takes a line of its own, with
  the counter and the buttons under it at the right (tab order unchanged). Its placeholder ends in "…" when it does
  not fit.
- Reading switch (Word): it wraps to more lines; its side paddings give way first (16 → 8 dp) so that Russian at 200 %
  takes two lines, not three; the document gets a bottom margin as high as the switch, so its last line can be read.
- Footer of a text/JSON view: wraps, with the copy button at the right end.
- File facts: a value goes under its name when the dialog is narrower than 17 em.
- Bar over a table being edited: the button goes under the words when the longest word has no room beside it; in a
  window up to 430 px high the words get one and a half lines (they scroll), and none while a cell is typed in — the
  table keeps some rows in sight.
- Theme buttons in Settings: three equal columns while each has room for 4.2 em (5.2 em in Karakalpak, whose word is
  longer), otherwise three full-width lines, never two and one.
- Diagnostika: the dialog scrolls at every size; its journal box keeps 96 dp as its least height (it does not grow
  with the text: grown, it pushed the buttons out).
- Player (native only): the times stand under the slider at every size, so that neither takes room from the other. Over a picture the
  name keeps one line and is cut; around a sound and an error it is whole, and what does not fit scrolls. In a window lower than 440 dp a sound has no disc. In one lower than 260 dp (half of a screen on its side)
  the buttons over a picture stand in the upper bar beside the name.
- Editor: the ribbon scrolls and is at most 30 % of the screen's height above 100 %; the page keeps 120 dp or a quarter
  of a low screen. Find and replace takes the place of the tabs and the ribbon while it is open above 100 % (from
  115 % on squeezing left the page 171 → 120 dp, and nothing with the keyboard up); in a window up to 430 px high the
  top bar goes too; Esc, Back and ✕ bring everything back as it was. The document's name takes a line of its own when
  it would get fewer than 8 letters. The status line's zoom buttons go under the counts when the counts would get less
  than half the line.
