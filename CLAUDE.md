# Working on Bitik

Bitik (`uz.bitik.muharrir`) is an Android document viewer and Word-like editor used by real people. What the user sees is a web app in a
WebView (`web/`) inside a small Java/Kotlin shell (`app/`). It is being moved to Kotlin and Compose piece by piece:
the plan, its phases and the decisions are in `docs/native-migration.md`. Start with `README.md` (file table, build, tests);
what lives where, which module may use which and where a new file goes is in `docs/architecture.md`. Before touching text sizes
or layout read `docs/large-text.md`, before the native components `core/design/README.md` and `tests/parity/README.md`.

## What must never break

- No permission in the manifest (no INTERNET either) and no new exported component.
- No signing key, password, `.apk` or `.aab` in the repository. `keys/` is there only while a release is being built.
- Logs and the error journal hold numbers and codes only: never a file name, path, URI, document text, a password or a favourite's own title.
- Previews are kept only for favourites and for pictures among the recent files: never for other documents, files that Telegram
  passes for a moment, or a PDF with a password.
- A file that is opened is hostile input. The pages run under a strict CSP (`build.sh` computes the script hashes): no inline handlers, no
  `eval`, no new origin.
- An update keeps the user's favourites, recent files and reading positions.
- What a user sees does not change by accident: at the phone's font size of 100 % the CSS is the released text, and a native piece equals the
  web one it replaces (`tests/parity`).
- Samples are synthetic. A document or screenshot that somebody sent is never copied into the repository, a test or a commit message.

## Rules of the code

- Interface strings are in the reformed Uzbek Latin alphabet (ş, ç, ö, ğ), in five languages, in `web/i18n-dict.js`; after a change run
  `node tests/lib/i18n-fixture.js`.
- What Home decides (order, search, days, limits) is in `web/index.html` and in `:core:rules` alike; after a change on the page run
  `node tests/lib/rules-fixture.js`.
- Comments and commit messages are in English and say why. The README, `docs/architecture.md` and
  `docs/native-migration.md` are in Uzbek.
- A new asset or bridge method needs its line in `tests/check_package.py`: the guard pins what is in the package.
- An important test must be able to fail: break the code, see it fail, put it back.
- No new dependency without a strong reason; `gradle/verification-metadata.xml` holds the checksums.

## Commands

```bash
./setup-libs.sh                       # web libraries, once
bash build.sh --assets                # the web part alone, needed before browser tests
python3 tests/make_samples.py         # test files
(cd tests && npm install && npx playwright install chromium)       # once
(cd tests && node --test --test-concurrency=1 web/textsize.test.js)    # one browser test file
./gradlew :core:i18n:test :core:rules:test :core:design:testDebugUnitTest :core:data:testDebugUnitTest :feature:home:testDebugUnitTest :feature:viewer:testDebugUnitTest :app:testDebugUnitTest
node tests/parity/run.js              # web against Compose: must end in 0 REVIEW, 0 FAIL
./build.sh && python3 tests/check_package.py Bitik-sinov.apk Bitik.aab    # without keys/ it is signed with a throwaway key
```

With a throwaway key delete `keys/`, `Bitik.aab` and `Bitik-sinov.apk` afterwards. `tests/device/run.sh` reinstalls Bitik and clears its data:
an emulator only, never the owner's phone.

## Git

- One open pull request at a time: while it is open, further work is added to it as commits, not as another branch or pull request.
- Merge with a merge commit, and only when all five CI jobs are green. No force-push.
- A release raises `VERSION_CODE` and `VERSION_NAME` in `version.properties`.
