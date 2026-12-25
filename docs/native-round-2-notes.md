# Native components, large text, round 2: unfinished (delete this file when done)

State of 25 December 2026: the commit under this one is work in progress. It was stopped in the middle, it has not been verified as a whole, and
nothing of it ships: no Compose piece is on a screen yet. It started from 8f81851; the released main (3.12.0) is newer: merge main first.

First: `./gradlew :core:design:testDebugUnitTest`, then `node tests/parity/run.js` (the default must end in 0 REVIEW, 0 FAIL), then
`--large-text --phone`. The brief it worked from follows.

# Large text, native side, round 2: follow the web's final rules, close the open defects, judge every piece at 130 % and 200 %

You take over the native side of the "large text" work (the design system `core/design` — Compose, no Material, 33
components not yet on any screen — and the comparison tool `tests/parity`). Two engineers worked on it before you;
they are not available. Read CLAUDE.md first (task, invariants, machine rules — binding), then
`docs/large-text.md` (the mechanism AND, in "Layout rules", the final rules — the web screens are finished and merged:
they are the reference now), `core/design/README.md`, `tests/parity/README.md`.

`core/design/**`, `gallery/**`, `tests/parity/**`. Do NOT touch `web/**`, `editor-src.html`, `app/**`, other tests: the
web side is frozen for a release; if you find the web wrong, report it. Commit in your worktree (code and gallery in
one or a few commits, `tests/parity` in its own); do not push.

## A. Rules that changed on the web after the native side was last touched — implement them
(exact wording: docs/large-text.md, "Layout rules"; the numbers below are from the web engineers' reports)
1. `RecentRow`: every row is judged alike — under, when rowWidth < 140 dp + 2 × tile + 6 × sp13 (tile = 36 dp × the
   growth of 10 sp; i.e. as if each row had a star of 14 dp with its 6 dp gap and a time 3 em of the 13 sp text wide).
   Beside the texts, star and time take their real width. Form changes at these screen widths (Android 15 sizes):
   115 %: 345.4 dp; 130 %: 368.8; 150 %: 400.0; 180 %: 439.6; 200 %: 466.0 (Android ≤ 13: 344.5 / 367.0 / 397.0 / 442.0 /
   472.0) — your arithmetic must give the same.
2. `OpenFileButton`: above 100 %, `maxLines = 2`, soft wrap, ellipsis only for a word wider than the room, 8 dp vertical
   padding with `heightIn(min = 52.dp)`, radius 26 dp, icon and text centred vertically, text start-aligned; wrapped, it
   takes the whole width given (screen − 32 − 52 − 10); the line height stays the font's own; on Android ≤ 13 at 200 %
   a one-line button is 54 dp. The list's bottom padding becomes 96 − 52 + 16 + 2.5 × 16 sp.
3. `BitikToast`: above 100 %, its width is min(words on one line + paddings, screen − 32 dp) instead of half the
   screen. A word wider than that is broken, at 100 % too (the web now breaks it at every size). The action stays inline.
4. `SettingsRow`/`MenuRow` (`ValueRow`), `DialogButtons`, `ViewerTopBar` (tag dropped under 8 em), `SearchField`
   placeholder: already implemented last round — verify against the finished web at 130 % and 200 %.
5. Theme buttons, Diagnostika, the editor, the viewer's find bar, reading switch, footers have no native piece yet:
   nothing to do, but read their rules so that nothing you build contradicts them.

## B. Open native defects from the last round — fix them
- Ellipsis kerning: Android shapes the "…" with the letter before it, so after F or r it sits up to 4.6 px left of the
  browser's (at 100 % too whenever the cut falls after such a letter; `recent-card` FAILs with it at the owner's
  phone's density). A single-line cut text that draws its own dots, as `ClampedText` does, plus a marker so
  `LayoutCheck` still counts its letters.
- `SwitchRow` rounding: its Row and Column round each length; it needs one layout that adds first, like the recent
  row's (toggle 1 px off at 130 %; at 200 % the card is 3 px lower).
- Multi-line hints drift about half a pixel per line (whole-pixel line heights): see whether placing each line from a
  running sum (as `PixelRows` does for rows) is possible for `WrappingText`; if not, say why and what the tool should
  allow.
- The owner's phone (394 dp, density 3.25): of 16 targets at 100 %, 8 FAIL by rounding at a density the components
  were not tuned for (fab-open and toast 2 px higher; name-dialog and action-sheet 3 px higher; viewer-top-edit 1 px
  higher with the tag 1–2 px low; settings-card flag 2 px left; switch-row-off toggle 1 px off). The components'
  corrections must come from the rule "the browser adds first and rounds once", not from numbers that happen to work
  at 2.625: find what is density-specific and make it right at 2.625, 3.0 and 3.25 alike. This is the most valuable
  part of this round: the first native screens will be judged on that phone.

## C. Parity at large text, now that the web is finished
- Run `--large-text` (t130 and t200) for ALL targets, and `--phone` for its dozen (extend it to every target if the
  cost allows). Last time 404 of 496 passed and most failures were "the web is not hardened yet": now every difference
  is a native defect, a tool defect, or a real disagreement about a rule. Fix native and tool defects; for a real
  disagreement, the web wins — unless the web is plainly wrong, which you report with the numbers.
- Targets whose `move` offsets or hand-set preview sizes were tuned for 100 % (`fav-cover-narrow`, `name-field`,
  `btn-secondary` …) need large-text equivalents or an honest `oneSize` with the reason.
- Then decide what the DEFAULT run should be, with numbers: today 300 pairs take about 7 minutes here and CI's job
  about 15 (limit 30). Proposal to evaluate: t100 for everything as today + t130 for every target with text (the
  common large setting) by default; t200 and `--phone` behind their options and in a second CI step if the time
  allows. The default run must be 0 FAIL, 0 REVIEW on this machine and must be expected to be so on CI (Chromium 153
  there, 158 here; the tool already starts the browser without font hinting) — nothing accepted into accepted.json
  that is not honestly a "look at it yourself" case with a reason.
- Update tests/parity/README.md and the "Parity" lines of docs/large-text.md? — NO: docs/ is the integrator's; put the
  text you want there into your report.

## Done means
- `./gradlew :core:design:testDebugUnitTest` green; the gallery redrawn as README says (delete the committed
  pictures outside parity/, render, commit what changed); `cd tests && node --test
  --test-concurrency=1 parity/compare.test.js` green.
- `node tests/parity/run.js` (the default,
  whatever you make it) with 0 FAIL, 0 REVIEW; and the full `--large-text --phone` table in your report: per target
  PASS / REVIEW / FAIL at t130, t200 and the phone, each difference with its cause and what became of it.
- `LargeTextCheck` (inside the gallery render) green, with the new rules.
- Report: commits; each item of A, B, C — what it became, with numbers; the table; what you want in docs/large-text.md
  and the CI workflow (exact lines); what the author of the first native screen must know; what is not verified.
