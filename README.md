# Bitik

Androidʼda istalgan hujjatni ochadigan koʻruvchi va Wordʼga oʻxshash muharrir.
Interfeys oʻzbek tilining 2026-yilgi yangi lotin alifbosida (Ö, Ğ, Ş, Ç), shuningdek
oʻzbek kirill, qoraqalpoq, rus va ingliz tillarida.

**Ochadi:** Word (.docx, .doc, lex.uz Word-HTML), Excel (.xlsx, .xls, .csv), PowerPoint,
PDF, matn va JSON (chiroyli koʻrinishda), rasmlar (Android 9 dan HEIC ham), video va audio, .zip/.rar/.7z arxivlar
(ichidagi fayllar ilovaning oʻzida ochiladi), Visio, XPS va boshqa Office fayllari.

**Muharrir:** shrift, roʻyxat, jadval, rasm, sahifa hoshiyalari, .docx saqlash,
lotin ↔ kirill oʻgirish, eski ↔ yangi alifboga oʻtkazish.

## Tuzilishi

Modullar bir-biriga qanday tayanadi, yangi fayl qayerga qoʻyiladi va nega shunday: [docs/architecture.md](docs/architecture.md).

| Papka / fayl | Vazifasi |
|---|---|
| `web/index.html` | Koʻruvchi (WebView ichida ishlaydi) |
| `web/editor-src.html` | Muharrir |
| `web/i18n-dict.js`, `web/i18n-core.js` | Tarjimalar: manba til — oʻzbek lotin (yangi alifbo), kirill avtomatik hosil qilinadi |
| `app/` | Android moduli: `build.gradle.kts`, R8 qoidalari (`proguard-rules.pro`), manifest va resurslar (`src/main/`) |
| `app/src/main/kotlin/` | Android qismining Java va Kotlin kodi: WebView, fayl koʻprigi, video pleyer, tanlanganlar |
| `Front.kt`, `PhoneHome.kt`, `HomeWatch.kt`, `WarmUp.kt`, `WebRoom.java` (`app/src/main/kotlin/`) | Native bosh sahifa WebView ustida: qaysi biri oldinda, native ekranlar telefondan nima soʻraydi, ochilishda xato bilan yopilsa jurnalga nima yoziladi, orqadagi sahifa birinchi hujjatga qachon tayyorlanadi va unga hech kim (barmoq, klaviatura, TalkBack) yetmasligi |
| `core/i18n/` | Tarjimalar Kotlinʼda: lugʻat yigʻish vaqtida `web/i18n-dict.js` dan hosil qilinadi, lotin → kirill oʻgirish, sanalar. Android kerak emas (oddiy Kotlin/JVM) |
| `core/rules/` | Bosh sahifa qoidalari, Android sinflarisiz: fayl turi, kunlar, qidiruv, nomlar, chegaralar, qaysi kichik rasm turishi mumkin, maʼlumotning ikki nusxasini birlashtirish. Sahifa javoblari bilan bir xil |
| `core/design/` | Dizayn tizimi Jetpack Composeʼda: ranglar, shriftlar, oʻlchamlar, soyalar, ikonkalar (veb ilovaning oʻz SVGʼlaridan) va komponentlar (`components/`). Qiymatlar veb ilovaning CSSʼi bilan test orqali bogʻlangan. Batafsil: [core/design/README.md](core/design/README.md) |
| `feature/home/` | Native bosh sahifa va Sozlamalar: `HomeScreen` (nom berish va amallar oynasi bilan), `SettingsScreen` (til va yozuv kattaligi menyulari, Diagnostika bilan), yangi foydalanuvchiga `LanguageScreen` (til tanlash), hammasining ustida bitta bildirishnoma joyi — `AppToasts`. Har biri bitta oʻzgarmas holatdan (`HomeState`, `SettingsState`) chiziladi va hodisa bilan javob beradi. `HomeModel` hodisalarni bajaradi: ombor bilan (`HomeStore`) oʻzi, telefon bilan `HomeHost` orqali. 3.14.0 dan beri ilovada (`PhoneHome`) |
| `feature/viewer/` | Ochiq hujjat ustidagi native qismlar (ilovaga `PhoneViewer` ulaydi): `ViewerTop` (panel va qidiruv), `ViewerBottom` (pastki panel, varaqlar, oʻqish tugmalari, sahifa belgisi, bildirishnoma) va oynalar; `ViewerPanels` ularni ikkita `View` qilib beradi. `PlayerScreen` va `PlayerPanel` — video va ovoz pleyerining boshqaruvi (ilovaga `PhonePlayer` ulaydi). Hammasi `:core:rules` dagi `Viewer` holatidan chiziladi va bosilganini unga aytadi |
| `core/data/` | Native ombor (Room): soʻnggi fayllar, tanlanganlar, oʻqish joylari, sozlamalar. 3.13.0 dan beri asosiy manba shu (`LibraryStore`); sahifaning `localStorage` i uning nusxasi |
| `web/store.js` | Roʻyxatlar va sozlamalar native omborda: sahifa ochilishda undan oladi, oʻzgarishni unga yuboradi. Qolgan kod `localStorage` bilan ishlayveradi, bu kalitlar uchun unga `store.js` javob beradi |
| `web/rarworker.js` | .rar arxivlar (RAR5 va RAR4), parolli va parolsiz: sarlavhalarni oʻqiydi, roʻyxatni tuzadi va shifrni ochadi, alohida oqimda; parol hech qayerga yozilmaydi. Siqilgan faylni `rarunpack.js` ochadi; har bir fayl arxivdagi nazorat yigʻindisi bilan solishtiriladi, mos kelmagani koʻrsatilmaydi. Sarlavhalari oxirigacha oʻqilmaydigan arxiv libarchive ga qoladi |
| `web/rarunpack.js` | RAR siqqan maʼlumotni ochadi: RAR5 (LZ, toʻrtta filtr) va RAR 2.9–4.x (LZ, PPMd, oltita standart filtr), «solid» arxivlar bilan. libarchive RAR4 da 4 MB dan katta fayllarda xato bayt beradi va «solid» arxivni ochmaydi; RAR5 da oynasi oʻzgaradigan «solid» arxivni buzilgan deydi, hajmi aytilmagan faylni ochmaydi, baʼzi buzilgan arxivda toʻxtamay aylanadi. Oyna uchun xotira chiqadigan maʼlumotdan oshmaydi va koʻpi bilan 256 MB; undan uzoqqa qaraydigan fayl ochilmaydi. RAR7 ning yangi usuli (1-versiya) ham ochilmaydi. `rarworker.js` uni birinchi kerak boʻlganda yuklaydi |
| `web/safe.js` | Hujjat ichidagi zararli havola va belgilarni tozalaydi, havola bosilganda manzilni tekshiradi; ZIP boʻlgan hujjatni (docx, pptx, odt, xlsx…) kutubxona xotiraga ochishidan oldin tekshiradi: ichidagi qism eʼlon qilinganidan katta yoki hujjat xotiraga sigʻmaydigan darajada katta boʻlsa, ochilmaydi. Muharrirning mammothʼiga faylning oʻzi emas, faqat tekshirilgan qismlardan yigʻilgan arxiv beriladi. Chegaralar faylning oʻzida, oʻlchangan sonlar bilan |
| `web/zipworker.js` | .zip dan chiqqan faylni arxivdagi nazorat yigʻindisi (AES da — HMAC kodi) bilan solishtiradi, fayl ochilganda, alohida oqimda: JSZip ham, libarchive ham faylning buzilganini aytmaydi. Ishonchli yigʻindi boʻlmasa, fayl oldingidek ochiladi |
| `web/viewerbars.js` | Koʻrish oynasining native panellari bilan sahifa orasidagi kelishuvning sahifa tomoni: hujjat haqidagi faktlarni aytadi, buyruqlarni bajaradi, panellar oʻrnida boʻsh joy qoldiradi. Native tomon `nativeViewer()` da `all` yoki `parts` demasa, hech narsa oʻzgarmaydi |
| `web/textsize.js` | Interfeys matni telefon sozlamasidagi shrift oʻlchamiga ergashadi (hujjatning oʻzi emas): oʻlchamlarni telefondan soʻrab oladi. Sozlamalarda «Yozuv kattaligi» tanlangan boʻlsa, oʻshanga (`TextSizes.kt`, `TextSetting.kt`). Qoidalar va CSS yozish tartibi: [docs/large-text.md](docs/large-text.md) |
| `gallery/` | Ilovaga kirmaydigan modul: Compose qismlarining rasmlari qurilmasiz, shu kompyuterda chiziladi (dizayn tizimi varaqlari repozitoriyda, `tests/parity` uchun rasmlar esa har safar yangidan) |
| `web/fonts/` | Oflayn shriftlar (Golos Text, Tinos, Arimo, PT Serif, PT Sans — SIL OFL) |
| `version.properties` | Versiya raqami va nomi — yagona joy; `build.sh` ham, Gradle ham shu yerdan oʻqiydi |
| `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/`, `gradlew` | Gradle: sozlamalar, vositalar versiyalari (`gradle/libs.versions.toml`), bogʻliqliklarning sha256 yigʻindilari (`gradle/verification-metadata.xml`), wrapper |
| `build.sh`, `setup-libs.sh` | Veb qismi va relizni yigʻish; veb kutubxonalarni yuklash |
| `tools/blank_comments.py` | `web/` dagi izohlarni paketga tushadigan nusxalardan olib tashlaydi (`build.sh --assets` va `check_package.py` chaqiradi); qator va ustun raqamlari oʻzgarmaydi, kutubxonalarga tegilmaydi |
| `docs/native-migration.md` | Native Kotlin + Jetpack Compose ilovaga bosqichma-bosqich oʻtish rejasi |

Interfeys koʻrinishini oʻzgartirmasdan, qismma-qism WebViewʼdan native Kotlinʼga oʻtkazilmoqda: qarorlar, bosqichlar va ularning
holati — [docs/native-migration.md](docs/native-migration.md). 3.14.0 dan beri bosh sahifa, Sozlamalar, Diagnostika va birinchi
ochilishdagi til oynasi native (Jetpack Compose, `feature/home`); hujjatlarni koʻrish va muharrir hali WebView ichida. Eski (veb) bosh
sahifa ilovadan olib tashlandi. Roʻyxatlar va sozlamalar 3.13.0 dan beri native
omborda: asosiy manba — ombor, sahifaning `localStorage` i uning nusxasi. Diagnostika ombor oʻzining diskdagi ikki fayliga mos
kelishini koʻrsatadi.

## Yigʻish

Kerak:

- JDK 25 (`java` va `keytool` PATHʼda; Gradle aynan 25 ni talab qiladi va uni oʻzi yuklab olmaydi), Node/npm, Python 3.9+, `bash`, `curl`, `tar`, `unzip`, `sha256sum`;
- Android SDK (cmdline-tools bilan): `platforms;android-36`, `platforms;android-37.1` (Compose modullari uchun),
  `build-tools;36.0.0`; SDK papkasining yoʻli `ANDROID_HOME` oʻzgaruvchisida (`export` qilingan);
- bundletool 1.18.1: `$ANDROID_HOME/bundletool/bundletool-all.jar` (boshqa joyda boʻlsa, yoʻli `BUNDLETOOL_JAR` da).

Gradleʼni oʻrnatish shart emas: `./gradlew` kerakli versiyani (9.6.1) oʻzi yuklaydi va sha256 yigʻindisini tekshiradi.
JDK 25 topilmasa, Gradle «Unable to download toolchain matching the requirements ({languageVersion=25 …})» deb toʻxtaydi:
bu JDK 25 ni oʻrnatish kerakligini bildiradi.

SDK qismlari va bundletool (bir marta):

```bash
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-36" "platforms;android-37.1" "build-tools;36.0.0"
mkdir -p "$ANDROID_HOME/bundletool"
curl -fL -o "$ANDROID_HOME/bundletool/bundletool-all.jar" \
  https://github.com/google/bundletool/releases/download/1.18.1/bundletool-all-1.18.1.jar
echo "675786493983787ffa11550bdb7c0715679a44e1643f3ff980a529e9c822595c  $ANDROID_HOME/bundletool/bundletool-all.jar" | sha256sum -c -
```

Ilovani yigʻish:

```bash
./setup-libs.sh      # veb kutubxonalarni libs/ ga yuklaydi (bir marta)
./build.sh           # Bitik.aab (Google Play) va Bitik-sinov.apk (sinov uchun)
```

`build.sh` Gradleʼning `:app:bundleRelease` vazifasini ishga tushiradi: veb qismi `assets/` ga yigʻiladi
(`build.sh --assets`), Java va Kotlin kompilyatsiya qilinadi, R8 ishlatilmaydigan kodni olib tashlaydi (nomlar va qator raqamlari saqlanadi),
natija imzolanadi. Keyin bundletool shu `Bitik.aab` dan `Bitik-sinov.apk` ni yasaydi.

`build.sh` imzolash uchun `keys/bitik-upload.jks` va `keys/parol.txt` dan foydalanadi.
Ikkalasi ham boʻlmasa, yangi kalit va parol yaratiladi (bunday build reliz emas). Faqat bittasi boʻlsa, `build.sh` xato
bilan toʻxtaydi. `keys/` papkasi hech qachon repozitoriyga qoʻshilmaydi.

Tayyor paketni `python3 tests/check_package.py Bitik-sinov.apk Bitik.aab` tekshiradi (Java, `git`, `ANDROID_HOME` dagi
build-tools, .aab uchun bundletool kerak): paket nomi, minSdk/targetSdk va versiya; hech qanday ruxsat yoʻqligi;
komponentlar va ularning `exported` qiymati; manifest bayroqlari; R8ʼdan keyin JS koʻprigi metodlari va nomi bilan topiladigan
sinflar (Room) joyida ekani, xato izidagi qator raqamlari manbadagidek ekani;
sahifalar va ularning CSPʼsi; `.woff2`, `.wasm`, `.bcmap` fayllari siqilmagani; ortiqcha fayl, kalit yoki native kod
yoʻqligi; APK hajmi (8,5 MB gacha); APK va AAB bitta yigʻishdan ekani. `assets/` dagi har bir fayl hisobga olinadi: oʻz
fayllarimiz repozitoriydagi manbalar bilan, shriftlar git bilan, kutubxona fayllari esa `tests/assets.sha256` roʻyxati
bilan bayt-bayt solishtiriladi.
Imzo kaliti faqat `--expect-cert <sertifikat SHA-256 ining boshi, kamida 8 belgi>` berilganda solishtiriladi; usiz istalgan
kalit oʻtadi. Relizdan oldin `--release --expect-cert <...>` bilan ishga tushiring: bu rejimda kalit ham, .aab ham shart, manbalar esa
oxirgi commit bilan bir xil boʻlishi kerak (commit qilinmagan oʻzgarish boʻlsa, tekshiruv rad etadi).
Tekshiruvning oʻzi `python3 tests/test_check_package.py Bitik-sinov.apk Bitik.aab` bilan sinaladi: u yuzga yaqin
ataylab buzilgan paket yasaydi va har birini tekshiruv ushlashini talab qiladi.

Har bir chiqarilgan `.aab` saqlanadi (repozitoriyda emas): jurnaldagi native ekranlarga oid xatoni faqat uning ichidagi xarita bilan oʻqib boʻladi
([qanday oʻqiladi](docs/native-migration.md#modullar), «Jurnaldagi qatorni oʻqish»).

### Gradle va Android Studio

Gradleʼni toʻgʻridan-toʻgʻri ham ishlatish mumkin (avval `./setup-libs.sh`; veb qismini Gradle oʻzi yigʻadi).
Bunga bundletool ham, imzo kaliti ham kerak emas: `keys/bitik-upload.jks` yoki `keys/parol.txt` dan biri boʻlmasa,
reliz imzolanmagan holda chiqadi. Debug APK boshqa kalit bilan imzolanadi, shuning uchun uni reliz ustidan oʻrnatib boʻlmaydi.

```bash
./gradlew :app:assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:lintRelease       # Android lint
./gradlew :core:i18n:test :core:rules:test :core:design:testDebugUnitTest :core:data:testDebugUnitTest :feature:home:testDebugUnitTest :feature:viewer:testDebugUnitTest :app:testDebugUnitTest    # modullarning oʻz sinovlari (qurilmasiz)
```

Dizayn tizimidagi biror qiymat, ikonka yoki koʻrinish oʻzgarsa, rasmlarni qayta chizib, commit qiling (eski rasmlar avval
oʻchiriladi: nomi oʻzgargan koʻrinishning eskisi oʻzicha yoʻqolmaydi):

```bash
find gallery/src/screenshotTestDefaultDebug/reference -name '*.png' -not -path '*/parity/*' -delete
./gradlew :gallery:updateDebugScreenshotTestDefaultTestSuite
git add -A gallery/src/screenshotTestDefaultDebug/reference
```

CI ham xuddi shunday qiladi va repozitoriydagidan farq chiqsa (oʻzgargan, ortiqcha yoki yetishmayotgan rasm), toʻxtaydi.

Yigʻish hozircha faqat Linuxʼda sinalgan (CI va ishlab chiqish kompyuteri). Android Studio, macOS va Windowsʼda sinalmagan.
Loyihani Android Studioʼda ochish uchun uning Android Gradle plugin 9.5.3 ni qoʻllab-quvvatlaydigan versiyasi kerak boʻladi.
Veb qismini yigʻish vazifasi `bash` va `python3` ni chaqiradi, shuning uchun Windowsʼda Git Bash yoki WSL kerak boʻlishi
mumkin (qaysi `bash` ishlatilishini `-Pbitik.bash=<yoʻl>` bilan koʻrsatsa boʻladi). `setup-libs.sh` esa `sha256sum` ni chaqiradi.

### Bogʻliqliklarni yangilash

`gradle/verification-metadata.xml` faylida yigʻish vaqtida ishlatiladigan har bir bogʻliqlikning sha256 yigʻindisi saqlanadi;
roʻyxatda yoʻq yoki mos kelmagan faylni Gradle rad etadi. `gradle/libs.versions.toml` da versiya oʻzgargach:

```bash
./gradlew --gradle-user-home "$(mktemp -d)" --no-daemon --no-build-cache --rerun-tasks --continue --write-verification-metadata sha256 \
  help :app:bundleRelease :app:lintRelease :app:assembleDebug :app:lintDebug \
  :core:i18n:test :core:rules:test :core:design:testDebugUnitTest :core:data:testDebugUnitTest :feature:home:testDebugUnitTest :feature:viewer:testDebugUnitTest :app:testDebugUnitTest \
  :gallery:updateDebugScreenshotTestDefaultTestSuite :core:data:connectedDebugAndroidTest
git diff gradle/verification-metadata.xml     # har bir yangi yozuvni koʻrib chiqing
```

Boʻsh Gradle keshi (`--gradle-user-home`) va `--rerun-tasks` shart: kesh toʻla boʻlsa, Gradle ayrim yordamchi fayllarni
(ota POM va BOM) roʻyxatga yozmaydi va toza kompyuterda (CI) yigʻish «Dependency verification failed» bilan toʻxtaydi.

Oxirgi vazifa (`connectedDebugAndroidTest`) qurilma ulanmagan boʻlsa xato bilan tugaydi — bu kutilgan hol: unga kerakli fayllar
shungacha yuklab olinadi va roʻyxatga yoziladi (`--continue` shuning uchun). Xotirasi kam kompyuterda vazifalarni bir nechta
buyruqqa boʻlib, bitta `--gradle-user-home` bilan ketma-ket ishga tushirish mumkin.

Buyruq vazifalarni haqiqatan bajaradi, shuning uchun Android SDK va `./setup-libs.sh` kerak. U yangi yozuvlarni qoʻshadi,
eski versiyalarnikini oʻchirmaydi: ularni qoʻlda olib tashlang. `aapt2` uchun faqat buyruq ishlagan operatsion tizimning
yozuvi qoʻshiladi. Windows va macOS uchun `aapt2` yozuvlari qoʻlda qoʻshilgan (bu tizimlarda yigʻish sinalmagan): Android
Gradle plugin yangilanganda ularning jar fayllarini Googleʼning Maven repozitoriyidan yuklab, sha256 yigʻindisini qayta
yozish kerak.

Gradleʼning oʻzi yangilanganda: `./gradlew wrapper --gradle-version <versiya> --gradle-distribution-sha256-sum <sha256>`.

Veb kutubxonalar (pdf.js, SheetJS va boshqalar) ham sha256 bilan qotirilgan. Birortasini yangilash uchun:

```bash
npm pack <nom>@<versiya> && sha256sum <nom>-<versiya>.tgz     # yigʻindini setup-libs.sh ga yozing
npm view <nom>@<versiya> dist.integrity                       # npm reyestridagi qiymat bilan solishtiring
./setup-libs.sh && ./build.sh
python3 tests/check_package.py Bitik-sinov.apk --write-asset-lock   # tests/assets.sha256 ni yangilaydi (CIʼda ishlamaydi)
git diff tests/assets.sha256                                  # oʻzgargan har bir faylni koʻrib chiqing
```

## Sinovlar

Ilovaning veb qismi (koʻruvchi va muharrir) brauzerda, ilovaning haqiqiy manzilida avtomatik sinaladi.
Android SDK ham, imzo kaliti ham kerak emas.

```bash
./setup-libs.sh && ./build.sh --assets        # faqat assets/ ni tayyorlaydi
pip install -r tests/requirements.txt         # namuna fayllarni yasash uchun
cd tests && npm install && npx playwright install chromium
python3 make_samples.py                       # zararli va oddiy namuna fayllar
npm test
```

| Fayl | Nimani tekshiradi |
|---|---|
| `tests/web/security.test.js` | Zararli fayl (docx, pptx, Word-HTML, html, svg, arxiv) kod ishga tushira olmasligi, ilovani boshqa sahifaga oʻtkaza olmasligi, muharrir qoralamasini almashtira olmasligi; CSP |
| `tests/web/zipdocs.test.js` | ZIP boʻlgan hujjatlar (docx, pptx, odt, vsdx, xps, xlsx, ods) va muharrir: eʼlon qilinganidan katta ochiladigan yoki juda katta qism kutubxonaga berilmaydi (necha bayt ochilgani sanaladi), sogʻlom hujjat oldingidek ochiladi, Ortga toʻxtatadi |
| `tests/web/regression.test.js` | Oddiy ishlash: arxivlar, PDF va parolli PDF, Word, PowerPoint, Excel tahrirlash va saqlash, JSON, muharrir, 5 til |
| `tests/web/find.test.js` | Hujjat ichida qidiruv: Word, PDF, matn, Excel; eski va yangi alifbo; hujjat oʻzgarmasligi |
| `tests/web/position.test.js` | Fayl yopilgan joyidan ochilishi: sahifa, joy, masshtab, Excel varagʻi |
| `tests/web/image.test.js` | Katta suratlar (kamera, 27 MP): ekranga mos nusxa, burilgan (EXIF) surat, kattalashtirganda aniq qism, yopish |
| `tests/web/heic.test.js` | HEIC: sahifa oʻqiy olmagan rasmni telefondan soʻrashi, asl oʻlcham va aniqlik, telefon ocholmasa yoki 45 soniyada javob bermasa karta, yopilganda toʻxtashi, kichik rasm; telefon oʻrnida soxta javob |
| `tests/web/rotate.test.js` | Rasm va PDF'ni ⋮ menyusidan 90° chapga burish, eslab qolish, qidiruv belgilari; Word'da ekranni yotqizish (menyudagi almashtirgich) |
| `tests/web/fullscreen.test.js` | Bir bosishda toʻliq ekran: panellar yashirinishi, matn joyida qolishi, ikki marta bosish/sudrash/havolalar ta'sir qilmasligi, Ortga |
| `tests/web/lang.test.js` | Til almashganda sahifa qayta yuklanmasligi, oʻzbekcha matn aynan tiklanishi, hujjat matni oʻzgarmasligi |
| `tests/web/text.test.js` | Matn va JSON: UTF-8, UTF-16 va Windows-1251, 4 MB dan katta faylning boshi, JSON ranglari va juda katta JSON |
| `tests/web/places.test.js` | Hujjat oʻrnida turadiganlar: arxiv roʻyxati klaviatura va TalkBack bilan, tartibi va tezligi; parol maydoni nima deb oʻqilishi; parolli Office fayli buzilgan deyilmasligi |
| `tests/web/zoom.test.js` | Kichraytirish fayl eni bilan cheklanishi, rezinadek tortilib qaytishi va titrash (PDF, Word, keng jadval, rasm); + − 0 tugmalari, masshtab foizi |
| `tests/web/oldzoom.test.js` | 128 dan oldingi WebView: `zoom` ichidagi narsaning joyi ekrandagidek aytilishi; joyga qaraydigan sinovlar shu hisob bilan yana bir marta yuradi (`npm run test:oldzoom`) |
| `tests/web/reading.test.js` | Word oʻqish rejimi: telefonda standart, tanlov va matn oʻlchami eslab qolinishi, 360 px da yon tomonga chiqmaslik (keng jadval oʻz qutisida suriladi, rasm, ustunlar, katta chekinish), oʻqiladigan shrift, kolontitullar, rejim/oʻlcham almashganda va qayta ochilganda matndagi joy, qidiruv ikki rejimda bir xil, toʻliq ekran, til, chimdish, ekran burilishi, Word-HTML .doc |
| `tests/web/errlog.test.js` | Xatolar jurnali: kutilmagan xatolar yozilishi, qayta yuklashda saqlanishi, 50 ta bilan cheklanishi va takrorlarni sanashi, fayl nomi / token / `content://` / hujjat matni tozalanishi; muharrir xatolari. «Diagnostika» oynasining oʻzi — `:feature:home` (`DiagnosticsTest`) va parity |
| `tests/web/restore.test.js` | Android ilovani fonda toʻxtatgandan keyin oxirgi hujjatga qaytish: sahifa ochiq hujjatni (faqat token) xabar qilishi, hujjat oʻqish joyida qayta ochilishi, arxiv ichidagi fayl, oʻqib boʻlmaydigan fayl, yangi fayl ustunligi, toʻliq ekran tiklanmasligi, muharrir |
| `tests/web/viewmenu.test.js` | Koʻrish oynasi: ⋮ menyusi (har format uchun qatorlar va ularning tartibi, har qator ishi, almashtirgichlar, Ortga / fon / Escape, toʻliq ekranga taʼsir qilmasligi), PDF sahifa belgisi va «Sahifaga oʻtish», masshtab foizi, qora fondagi rasm, «Fayl haqida» (manzilsiz), tungi oʻqish, tor ekranda tahrirlash tugmasi, til almashishi |
| `tests/web/follows.test.js` | Native bosh sahifa va Sozlamalarda tanlangani sahifaga yetishi: mavzu (birinchi chizishdan oldin ham, muharrir va litsenziyalarda ham), tungi oʻqish, ekranni oʻchirmaslik, roʻyxatdan olib tashlangan tanlangan |
| `tests/web/reference.test.js` | Etalon (`tests/parity/reference/`, ilovadan ketgan veb bosh sahifa): muzlatilganidek turgani, ochilishi va undan hech narsa ilovaga kirmagani |
| `tests/web/viewerbars.test.js` | `web/viewerbars.js` soxta native tomon bilan: har bir hujjat turining faktlari va har bir buyruq `tests/fixtures/viewer.tsv` dagidek, sahifa yuboradigan har bir kalit lugʻatda bor, eski hujjatga tegishli javob va buyruq hech narsa qilmaydi, `nativeViewer()` boʻlmasa sahifa avvalgidek |
| `tests/web/thumbs.test.js` | Bosh sahifa uchun rasmlar: tanlangan hujjat muqovasi (PDF, Word ikki rejimda, Excel, matn, RTF, slaydlar — birinçi sahifaning yuqorisi, tungi öqişda ham oq), soʻnggi fayllardagi surat (EXIF burilişi bilan), tanlanmagan hujjat va Telegram suratiga rasm yoʻqligi; Android bilan almaşuv (tasodifiy hex nom, faqat ≤80 KB JPEG/WebP), olib taşlaşda / roʻyxatdan çiqqanda / `bitik.thumbs` öçirilganda öçiriliş, 80 ta çegara, buzilgan indeks, oynani yopiş, uzun vazifa yoʻqligi, jurnalda fayl nomi yoʻqligi |
| `tests/web/favname.test.js` | Tanlangan faylga oʻz nomini berish: qoʻshishda soʻrash (faylning nomi tayyor turadi), keyin oʻzgartirish (⋮ menyusi), nom roʻyxatlarda va yuqori panelda; faylning oʻzi oʻzgarmasligi (bosh sahifadagisi — `:feature:home` va `behaviour`) |
| `tests/web/units.test.js` | Lugʻat (tarjimalar toʻliqligi, yangi alifbo), lotin ↔ kirill oʻgirish qoidalari, havolalarni tasniflash |
| `tests/web/i18n.test.js` | Kotlin tarjimalari veb bilan bir xil ekani: sahifaning oʻzi `tests/fixtures/i18n.tsv` ni hosil qiladi (har bir yozuv besh tilda, kirillga oʻgirish, sanalar, sonlar), `:core:i18n` sinovlari shu faylni kutadi. Lugʻat oʻzgarsa: `node tests/lib/i18n-fixture.js` |
| `tests/web/design.test.js` | Dizayn tizimi brauzer bilan: matn qatorining eni va balandligi, ingichka chiziqlar, soyalar, bosilgan holat rangi Composeʼda ham vebdagidek |
| `tests/web/icons.test.js` | Har bir ikonka va bayroq Composeʼda brauzerdagidek chizilishi (piksel boʻyicha), kichik oʻzgarish ham sezilishi |
| `tests/web/nativehome.test.js` | Sahifa native bosh sahifa ostida: hujjat ochildi va yopildi deb aytishi, hujjatsiz boʻsh turishi, «Qaytariş» ni topshirishi, xatolar jurnalining nusxasi |
| `tests/web/comments.test.js` | Izohlar olib tashlanganda boshqa hech narsa oʻzgarmasligi: har bir skript haqiqiy parser bilan oldin va keyin solishtiriladi (dastur ham, qator va ustunlar ham bir xil), uslublar va sahifalar brauzerda |
| `tests/web/leaving.test.js` | Hali ochilib ulgurmay yopilgan yoki almashtirilgan hujjat keyingisiga aralashmasligi: har bir fayl turida sahifa har bir kutish joyida toʻxtatiladi, boshqa hujjat ochiladi, keyin davom ettiriladi; ekran, nom, saqlanadigan matn, oʻqish joyi va muqova keyingi hujjatniki boʻlib qolishi |
| `tests/web/unsaved.test.js` | Jadvaldagi hali saqlanmagan oʻzgarishlar: boshqa fayl kelganda avval soʻraladi, fayl yozilayotganda qilingan oʻzgarish «saqlandi» deb hisoblanmaydi, telefon ham ekrandagi jadvalni ochiq hujjat deb biladi; katakka yozilib, OK bilan tasdiqlanmagan qiymat ham oʻzgarish (varaq almashganda ham), yarim yozilgan formula esa jadvalga tushmaydi: saqlash, Ortga va boshqa fayl oldidan soʻraladi, boshqa katak yoki varaq bosilsa tashlab yuboriladi; har bir saqlash oʻz javobini oladi, saqlash paytida kelgan yangi fayl eski istakka yutqazmaydi |
| `tests/web/store.test.js` | `web/store.js`: yangilanishdan keyingi birinchi ochilish, `localStorage` toʻlgan, rad etilgan yozuv, ikki sahifa va eskirgan sahifa, ombor kechiksa yoki koʻprik xato bersa sahifa ishlayveradi; til birinchi chizishdan toʻgʻri; qoralama va xatolar jurnali omborga yuborilmaydi |
| `tests/web/stored.test.js` | Roʻyxat oʻqilmasa yoki yoʻq boʻlsa: tanlanganlarning shaxsiy nusxalari oʻchirilmaydi, buzilgan matn yangi yozuv ostida yoʻqolmaydi (`….bad` kaliti), sahifa ochilaveradi va hujjat ochadi. Native yarmi: `FavCopiesTest`, `LibraryStoreTest` |
| `tests/web/data-parity.test.js` | Sahifa roʻyxatlarni qanday saralashi va tozalashi native ombor sinovlari kutgan javoblar bilan bir xil ekani (`core/data/src/test/resources/web-parity.json`) |
| `tests/web/rules.test.js` | Bosh sahifa qoidalari Kotlinʼda ham vebdagidek: sahifaning, faqat bosh sahifaga tegishlisida esa etalonning (`tests/parity/reference/`) funksiyalari `tests/fixtures/rules.tsv` ni hosil qiladi, `:core:rules` sinovlari shu faylni kutadi. Qoida oʻzgarsa: `node tests/lib/rules-fixture.js` |
| `tests/fixtures/viewer.tsv` | Sahifa va hujjat ustidagi native panellar bir-biriga nima deyishi: chegaralar, faktlar, buyruqlar, qadamma-qadam hikoyalar. Qoʻlda yoziladi; Kotlin tomonini `ViewerFixtureTest` (`:core:rules`) ushlaydi |
| `tests/web/diag.test.js` | Diagnostika matni Kotlinʼda ham vebdagidek: etalonning (`tests/parity/reference/`) funksiyalari `tests/fixtures/diag.tsv` ni hosil qiladi (oʻylab topilgan telefonlar va xatolar bilan), `:feature:home` sinovlari shu faylni kutadi. Matn oʻzgarsa: `node tests/lib/diag-fixture.js` |
| `gallery` dagi `behaviour/` | Native ekranlar bosilganda va oʻzgarganda nima qilishi, qurilmasiz: qoʻshilgan tanlangan koʻrinadigan joyda turishi, ketayotgan faylni bosib boʻlmasligi, oxirgi fayl ketgach salomlashuv chiqishi, bildirishnoma ekran almashganda qolishi. Rasmlar bilan birga ishlaydi (`:gallery:updateDebugScreenshotTestDefaultTestSuite`); xato boʻlsa, rasm chizilmaydi va vazifa yiqiladi |
| `tests/parity/` | Native komponent veb aslidek koʻrinishi (pastga qarang); `compare.test.js` — solishtirish vositasining oʻz sinovi |
| `tests/web/textsize.test.js` | Katta shrift mexanizmi: har bir interfeys matni telefon bergan oʻlchamda, 100 % da hech narsa oʻrnatilmaydi, hujjatlar (PDF, Word, Excel, slayd, matn) 100 va 200 % da aynan bir xil, 200 % da saqlangan .docx, .xlsx, .html va .txt 100 % dagi bilan bir xil; manbada mexanizmni chetlab oʻtuvchi oʻlcham boʻlsa — xato. Android jadvallari: `tests/fixtures/font-scale.json` |
| `tests/web/largetext-*.test.js` | Har bir ekran 85, 115–200 % da, 320 va 360 px da, besh tilda: matn kesilmagan, ustma-ust tushmagan, ekrandan chiqmagan, tugmalar kichraymagan (`shared` — dialog, toast va hujjat ustidagi tugmalar; `viewer` — hujjat ochiq paytdagi hamma narsa; `licences` — litsenziyalar va til menyusi; `editor` — muharrir). Bosh sahifa, Sozlamalar va Diagnostika — `gallery` da (`largetext/`). 100 % dagi CSS matni 3.11.0 niki bilan, tanlangan holatlardagi elementlar oʻlchami telefon zichligida solishtiriladi |
| `tests/web/archive-password.test.js` | Parolli arxivlar: RAR5, RAR4, ZIP, 7z; toʻgʻri va notoʻgʻri parol, aralash va buzilgan arxivlar, notoʻgʻri paroldan keyingi xabar, arxiv oʻqilayotganda orqaga qaytish, parolning hech qayerda qolmasligi; parolsiz .rar dagi, .zip va .7z dagi buzilgan yoki notoʻgʻri ochilgan fayl koʻrsatilmasligi; «solid» RAR4 va RAR5, 4 MB dan katta fayllar, libarchive toʻxtamay aylanadigan arxiv, bir xil nomli ikki fayl. Namunalar va ularning litsenziyasi: `tests/fixtures/rar/README.md` |
| `tests/web/rarunpack.test.js` | `web/rarunpack.js` brauzersiz: RAR ning oʻzi siqqan arxivlar, filtrlar, RAR4 ning 4 MB lik va RAR5 ning oʻzgaruvchan oynasi, «solid» arxivni istalgan fayldan davom ettirish, eʼlon qilingan hajmdan ortiq bayt chiqmasligi, buzilgan maʼlumotda xato bilan (osilib qolmasdan) tugashi |
| `tests/device/smoke.test.js` | Androidʼda (emulyatorda, pastga qarang): ishga tushish, boshqa ilovadan ochish (VIEW, SEND, MediaStore URI), Ortga chaqirgan ilovaga qaytishi, saqlanmagan jadval ustiga kelgan ikkinchi fayl, soʻnggi fayllar (Telegram vaqtinchalik fayli kirmasligi), HOME va qaytish, ekran burilishi, tizim ilovani fonda toʻxtatgandan keyin ochiq hujjatga qaytish (oʻz oynasida va boshqa ilova vazifasida), telefonning shrift oʻlchami va Sozlamalarda tanlangan yozuv kattaligi, koʻrsatib boʻlmaydigan faylda joʻnatgan ilovaga qaytish; crash/ANR yoʻqligi |
| `tests/device/native.test.js` | Native bosh sahifa: til oynasi, Sozlamalar, hujjat va qaytish, burish, jarayon oʻlimi, xotira soʻralganda muharrir, sahifa tayyor boʻlmasdan Back, sekin keladigan fayl, WebViewʼsiz telefon, TalkBack nimani eshitishi; 3.14 da eski bosh sahifani tanlagan odam nativeʼni koʻrishi, ochilishda xato bilan yopilsa keyingi bosishda yana ochilishi va jurnaldagi qator |
| `tests/device/viewer.test.js` | Ochiq hujjat ustidagi native panellar va oynalar: menyu, oynalar va Back tartibi, qidiruv va klaviatura, toʻliq ekran, burish, menyu ochiq paytda sahifa jarayoni oʻlishi, klaviatura tugmalari, TalkBack tartibi (panel → hujjat → belgi); boshqa ilovadan ochilgan jadvalda native menyu va savollar |
| `tests/device/places.test.js` | Hujjat oʻrnida turadigan narsalar, 4-bosqich almashtiradigan joylar: video pleyer (oʻzi boshlanishi, toʻxtatish, burish, fondan qaytish, `.ts`, oxiri yoʻq video, tugmalarning yoʻqolishi, TalkBack va klaviatura, boshqa ilova ovozni olishi, ilova toʻxtatilgandan keyin Back), ovoz va yonboshlab saqlangan rasm, arxiv (roʻyxat, papka, yoʻl, Back; ilova arxiv ichida toʻxtatilsa), PDF va arxiv paroli, ochilmaydigan fayl kartasi va tugmalari. Videolarni `tests/make_media.py` dasturning oʻzi yozadi: kodlovchi kerak emas |
| `tests/device/upgrade.test.js` | Foydalanuvchi maʼlumoti (emulyatorda): 3.12.5 dan, 3.13.0 dan, 3.14.0 dan (bosh sahifasi allaqachon native) va ombori yoʻq (3.11.0 dan oldingi) versiyadan toʻgʻridan-toʻgʻri native bosh sahifaga yangilash, tanlangan til va mavzu bilan, yozish paytida oʻldirish, oʻzbek kirill telefonda til (yangilanganda oʻzgarmaydi, yangi oʻrnatilganda kirillcha), Android zaxirasidan tiklash |
| `tests/device/oldest.test.js` | Eng eski Androidʼda (7.0, API 24 emulyatori) ilovaning Android qismi: oʻrnatilishi, sinflarning eski tizimda yuklanishi, launcherdan va boshqa ilovadan (VIEW, SEND) ishga tushishi, toʻgʻri vazifaga (task) tushishi, Ortga, ekran burilishi; pleyerda video (ijro, pauza, fondan qaytish); crash yoʻqligi. Sahifaning oʻzi bu yerda tekshirilmaydi (pastga qarang) |
| `tests/device/start-time.js` | Ochilish vaqti (pastga qarang): sovuq ishga tushish va qaytish — bosh sahifa yoki PDF toʻliq koʻringuncha, ilova va WebView xotirasi, APK hajmi; boʻsh va toʻla ilovada; bitta yoki ikki versiya navbatma-navbat |
| `tests/web/start-time.test.js` | Oʻsha oʻlchovning oʻz sinovi, telefonsiz: hisob-kitob, namunaviy roʻyxatlarning haqiqiy sahifaga tushishi, soxta telefonda (`fixtures/pretended-phone.sh`) toʻliq oʻlchov, haqiqiy telefonda ishlashdan bosh tortishi |

Namuna fayllardagi "hujum"lar zararsiz: ular faqat `window.PWNED` oʻzgaruvchisini oʻrnatishga urinadi, test esa
shu sodir boʻlsa yiqiladi. Boshqa buildni sinash uchun: `BITIK_ASSETS=/yoʻl/assets npm test`.

GitHub Actions (`.github/workflows/ci.yml`) har bir pull request va `main`ga pushda quyidagilarni bajaradi:
brauzer sinovlari; Android qismini Gradle bilan yigʻish (vaqtinchalik kalit bilan; natijasi reliz emas), paket tekshiruvi
(`tests/check_package.py`), tekshiruvning oʻz sinovlari (`tests/test_check_package.py`), lint, modullarning sinovlari va
dizayn tizimi rasmlari; native komponentlarni veb asli bilan solishtirish (`tests/parity`); shu APKʼni ikkita Android
emulyatorida sinash (API 35 va API 24) — u yerda native omborning oʻz sinovi ham ishlaydi
(`:core:data:connectedDebugAndroidTest`). Hammasi boʻlib beshta ish; API 35 dagisi yonma-yon ikki yarimda boradi, chunki bittasi
40 daqiqaga sigʻmay qoldi. Yarimlarda nima borligi — `ci.yml` da, `tests/device/ci.sh` ga nomma-nom beriladi.

### Native qism veb aslidek koʻrinadimi (`tests/parity/`)

Native ekran veb ekran oʻrniga qoʻyilganda foydalanuvchi farqni sezmasligi kerak. Buni koʻz bilan emas, oʻlchov bilan
tekshiramiz: `capture.js` haqiqiy veb ilovaning bir qismini (tugma, qator, karta) telefon zichligida suratga oladi va oʻlchaydi,
Compose varianti qurilmasiz chiziladi, `compare.js` ikkalasini ustma-ust qoʻyib baho beradi: PASS, REVIEW (odam qarashi kerak)
yoki FAIL. Har bir harf, ikonka, chegara, burchak radiusi, soya va rang alohida tekshiriladi; ikki ekran eni, yorugʻ va tungi
mavzu, matn uzunligi muhim joylarda besh til.

```bash
node tests/parity/run.js                # Compose varianti bor hamma qismlar; hisobot: tests/parity/out/report.html
node tests/parity/run.js recent-row     # faqat bittasi
```

Chegaralar, ularning qanday oʻlchangani va vosita nimani koʻra olmasligi — [tests/parity/README.md](tests/parity/README.md).
Bu rasmlar kompyuterda chizilgan: haqiqiy telefondagi koʻrinish, animatsiyalar va bosishga javob shu bilan tekshirilmaydi.

### Qurilmada sinov (`tests/device/`)

Brauzer sinovlari Android qismini ishlatmaydi: intentlar, Ortga va vazifalar (task) steki, fayl serveri
(`/__file/...`), `content://` ruxsatlari, ekran burilishi. Buni `tests/device/` tekshiradi: haqiqiy Android
tizimida (CIʼda API 35 emulyatori) ilovani kompyuterdan `adb` orqali boshqaradi — sinovlarning oʻzi Gradleʼsiz va instrumentation APKʼsiz ishlaydi.

Ilova Android 7.0 dan (API 24) boshlab ishlaydi, shuning uchun CI shu APKʼni API 24 emulyatorida ham sinaydi
(`tests/device/run.sh oldest`). U yerdagi WebView 2016-yilniki va emulyatorda yangilanmaydi (haqiqiy Android 7 telefonida
Play Marketʼdan yangisi keladi), u ilova sahifalarini ishga tushira olmaydi. Shuning uchun bu sinov faqat Android qismini
tekshiradi: paket oʻrnatiladi, sinflar eski tizimda yuklanadi, ekranlar ochiladi va toʻgʻri vazifaga tushadi, Ortga va
ekran burilishi ishlaydi, crash yoʻq. Native bosh sahifaga WebView kerak emas, u shu yerda ham koʻriladi: Ortga, menyu, oyna, shrift. Kompilyator, R8 yoki kutubxona oʻzgarganda eski tizimda aynan shu buzilishi mumkin.

- Ekranni ikkinchi kichik ilova oʻqiydi (`tests/device/reader/`, TalkBack oʻrnidagi xizmat): WebView sahifadagi matn va tugma nomlarini accessibility daraxtida beradi. U doim
  ulangan turadi; `uiautomator dump` har qarashda ulanib-uziladi, WebView esa shunda baʼzan sahifaning bir qisminigina aytadi. `uiautomator` API 24 da va ochilish vaqtini oʻlchashda qoldi.
  Qaysi oyna ochiqligi va vazifalar `dumpsys activity` dan olinadi. Har bir kutish — muddatli soʻrov, qatʼiy `sleep` yoʻq.
- Fayl ilovaga ikki yoʻl bilan beriladi: `tests/device/caller/` — faqat sinov uchun kichik ilova («boshqa ilova»:
  Telegram, fayl menejeri), namunani oʻz `content://` provayderidan oʻqish ruxsati bilan VIEW yoki SEND qilib yuboradi;
  yoki `adb push` + MediaStore URI + `am start --grant-read-uri-permission`.
- Har bir ssenariydan oldin ilova toʻxtatiladi va maʼlumotlari tozalanadi (`pm clear`), oxirida logcatʼda
  ilovaning crash yoki ANRʼi yoʻqligi tekshiriladi. Yiqilgan ssenariyning skrinshoti, ekran daraxti (XML),
  `dumpsys` va logcat `tests/device/out/failures/` ga yoziladi (CIʼda artefakt sifatida yuklanadi).
- Interfeys tili tizim tiliga ergashadi; kutilgan yozuvlar shu til uchun `web/i18n-dict.js` dan olinadi.

Oʻz kompyuterida (emulyator yoki sinov telefoni `adb devices` da koʻrinib tursin; JDK va Android SDK kerak):

```bash
./build.sh && python3 tests/make_samples.py
tests/device/run.sh                           # ANDROID_SERIAL=... bir nechta qurilma boʻlsa
tests/device/run.sh heic                      # HEIC suratlar; Androidʼda dekoder boʻlmasa, buni aytib oʻtkazib yuboradi (CI da bu xato)
tests/device/run.sh places                    # faqat emulyatorda: pleyer, arxiv, parol, karta (native, viewer ham shunday)
tests/device/run.sh upgrade                   # faqat emulyatorda; eski versiyalar yonida tursin: 3.12.5 `Bitik-old.apk`, 3.13.0 `Bitik-mid.apk`, 3.14.0 `Bitik-last.apk` nomi bilan
```

Testlar Bitikni oʻchirib qayta oʻrnatadi va maʼlumotlarini tozalaydi, shuning uchun haqiqiy telefonda faqat
`BITIK_DEVICE_WIPE=1` bilan ishlaydi. `BITIK_DEVICE_EVIDENCE=1` oʻtgan ssenariylar dalilini ham `out/passed/` ga yozadi.
Havolani boshqa ilovada ochishdan oldingi tasdiq oynasi hali faqat qoʻlda tekshiriladi.

#### Ochilish vaqti

```bash
node tests/device/start-time.js                                # shu yigʻma, qisqa oʻlchov (CI ham shuni bajaradi)
node tests/device/start-time.js --rounds 5 eski.apk yangi.apk  # ikki versiya navbatma-navbat, bitta emulyatorda
```

«Tayyor» — ekran oxirgi koʻrinishiga kelgan va boshqa oʻzgarmagan payt: qurilmaning oʻzida ekran ketma-ket suratga
olinadi, shuning uchun bu son veb va native bosh sahifa uchun bir narsani anglatadi va eski versiyada ham oʻlchanadi. Natija —
jadval (CIʼda ishning «Summary» sahifasida) va `tests/device/out/start-time.json`. Sonlar faqat bitta oʻlchov ichida
solishtiriladi: CI mashinalari har xil. Toʻla roʻyxat bilan yana oʻlchanadi: soʻnggi faylni bosh sahifa chiqishi bilan va 10 soniyadan
keyin bosib ochish, 10 soniyadan keyingi va fondagi xotira, dastlabki soniyalarda surilganda eng uzun kadr.
Ikki versiyani solishtirish uchun GitHubʼda «Start time of two versions» ish jarayoni qoʻlda ishga tushiriladi. Bu oʻlchov haqiqiy telefonda ishlamaydi (`BITIK_DEVICE_WIPE` ham yoqmaydi).

## Litsenziya

Apache 2.0. Uchinchi tomon kutubxonalari litsenziyalari `web/licenses.html` faylida.
