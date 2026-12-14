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

## Litsenziya

Apache 2.0. Uchinchi tomon kutubxonalari litsenziyalari `web/licenses.html` faylida.
