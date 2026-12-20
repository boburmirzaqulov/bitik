# Bitik

Androidʼda istalgan hujjatni ochadigan koʻruvchi va Wordʼga oʻxshash muharrir.
Interfeys oʻzbek tilining 2026-yilgi yangi lotin alifbosida (Ö, Ğ, Ş, Ç), shuningdek
oʻzbek kirill, qoraqalpoq, rus va ingliz tillarida.

**Ochadi:** Word (.docx, .doc, lex.uz Word-HTML), Excel (.xlsx, .xls, .csv), PowerPoint,
PDF, matn va JSON (chiroyli koʻrinishda), rasmlar, video va audio, .zip/.rar/.7z arxivlar
(ichidagi fayllar ilovaning oʻzida ochiladi), Visio, XPS va boshqa Office fayllari.

**Muharrir:** shrift, roʻyxat, jadval, rasm, sahifa hoshiyalari, .docx saqlash,
lotin ↔ kirill oʻgirish, eski ↔ yangi alifboga oʻtkazish.

## Tuzilishi

| Papka / fayl | Vazifasi |
|---|---|
| `web/index.html` | Koʻruvchi (WebView ichida ishlaydi) |
| `editor-src.html` | Muharrir |
| `web/i18n-dict.js`, `web/i18n-core.js` | Tarjimalar: manba til — oʻzbek lotin (yangi alifbo), kirill avtomatik hosil qilinadi |
| `src/uz/bitik/muharrir/` | Android qismi: WebView, fayl koʻprigi, video pleyer, tanlanganlar |
| `assets/fonts/` | Oflayn shriftlar (Golos Text, Tinos, Arimo, PT Serif, PT Sans — SIL OFL) |

## Yigʻish (Gradleʼsiz)

Kerak: JDK 17+, Node/npm, Android SDK (`platforms;android-36`, `build-tools;36.0.0`),
`$ANDROID_HOME/bundletool/bundletool-all.jar` (bundletool 1.18.1).

```bash
./setup-libs.sh      # kutubxonalarni libs/ ga yuklaydi
./build.sh           # Bitik.aab (Google Play) va Bitik-sinov.apk (sinov uchun)
```

`build.sh` imzolash uchun `keys/bitik-upload.jks` va `keys/parol.txt` dan foydalanadi.
Ular boʻlmasa, yangi kalit yaratiladi. `keys/` papkasi hech qachon repozitoriyga qoʻshilmaydi.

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
| `tests/security.test.js` | Zararli fayl (docx, pptx, Word-HTML, html, svg, arxiv) kod ishga tushira olmasligi, ilovani boshqa sahifaga oʻtkaza olmasligi, muharrir qoralamasini almashtira olmasligi; CSP |
| `tests/regression.test.js` | Oddiy ishlash: arxivlar, PDF va parolli PDF, Word, PowerPoint, Excel tahrirlash va saqlash, JSON, muharrir, 5 til |
| `tests/find.test.js` | Hujjat ichida qidiruv: Word, PDF, matn, Excel; eski va yangi alifbo; hujjat oʻzgarmasligi |
| `tests/position.test.js` | Fayl yopilgan joyidan ochilishi: sahifa, joy, masshtab, Excel varagʻi |
| `tests/image.test.js` | Katta suratlar (kamera, 27 MP): ekranga mos nusxa, burilgan (EXIF) surat, kattalashtirganda aniq qism, yopish |
| `tests/rotate.test.js` | Rasm va PDF'ni 90° burish, eslab qolish, qidiruv belgilari; Word'da ekranni yotqizish |
| `tests/fullscreen.test.js` | Bir bosishda toʻliq ekran: panellar yashirinishi, matn joyida qolishi, ikki marta bosish/sudrash/havolalar ta'sir qilmasligi, Ortga |
| `tests/lang.test.js` | Til almashganda sahifa qayta yuklanmasligi, oʻzbekcha matn aynan tiklanishi, roʻyxatlar va hujjat matni |
| `tests/zoom.test.js` | Kichraytirish fayl eni bilan cheklanishi, rezinadek tortilib qaytishi va titrash (PDF, Word, keng jadval, rasm) |
| `tests/home.test.js` | Bosh sahifa roʻyxatlari: tanlanganlar, soʻnggi fayllar, oʻchirish animatsiyasi |
| `tests/units.test.js` | Lugʻat (tarjimalar toʻliqligi, yangi alifbo), lotin ↔ kirill oʻgirish qoidalari, havolalarni tasniflash |

Namuna fayllardagi "hujum"lar zararsiz: ular faqat `window.PWNED` oʻzgaruvchisini oʻrnatishga urinadi, test esa
shu sodir boʻlsa yiqiladi. Boshqa buildni sinash uchun: `BITIK_ASSETS=/yoʻl/assets npm test`.

GitHub Actions (`.github/workflows/ci.yml`) har bir pull request va `main`ga pushda ikki ishni bajaradi:
brauzer sinovlari va Android qismining kompilyatsiyasi (vaqtinchalik kalit bilan; natijasi reliz emas).
Android qismining oʻzi (tasdiq oynasi, fayl koʻprigi) bu sinovlarda ishlatilmaydi: uni telefonda tekshirish kerak.

## Litsenziya

Apache 2.0. Uchinchi tomon kutubxonalari litsenziyalari `web/licenses.html` faylida.
