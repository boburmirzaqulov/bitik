# core/i18n: the app's words in Kotlin

The same words, alphabets and dates as the web side (`web/i18n-dict.js`, `web/i18n-core.js`), for native screens.
Pure Kotlin/JVM: no Android classes, and nothing that Android 7 lacks.

**What comes from what.** A translation is written only in `web/i18n-dict.js`. The task `generateWords` (its program is in
`src/generator`) turns that file into `build/generated/words/…/Dictionary.kt` before every compile that needs it. It
accepts only the shape the file has today and fails the build on anything else (also on keys and placeholders whose names
mean something to JavaScript itself, such as `toString`), with the line number. The rules (choice
of the language, placeholders, English singulars, Cyrillic, dates) are written by hand here and in `web/i18n-core.js`.

**API**
- `Lang`: `UZ, UZC, KAA, RU, EN` with `code`, `label`, `short`, `tag`; `Lang.ofCode(code)`, `Lang.pick(saved, systemLocaleTag)`
- `Words.t("{n} ta fayl", lang, mapOf("n" to 3))`: the key is the Uzbek text itself
- `UzbekCyrillic.of(text)`: Uzbek Latin interface text into Cyrillic (the web side's `cyrUI`)
- `Day.of(millis)` or `Day(2026, 12, 24)`, then `.long(lang)`, `.dayMonth(lang)`, `.short(lang, withYear)`

**Keeping both sides equal.** `tests/fixtures/i18n.tsv` holds what the real JavaScript answers for every key in every
language and for the tricky cases. `tests/web/i18n.test.js` fails when the JavaScript no longer answers that;
`FixtureTest` here fails when Kotlin does not. After a change to a word or a rule on the web side:

    node tests/lib/i18n-fixture.js        # writes the fixture again; look at the diff
    ./gradlew :core:i18n:test             # a changed word passes at once, a changed rule must be ported

A new kind of case (a new rule) also needs an input in `tests/lib/i18n-fixture.js`, or nobody compares it.
