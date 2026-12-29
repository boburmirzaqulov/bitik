# Loyihaning tuzilishi

Nima qayerda turadi, qaysi modul qaysisiga tayanishi mumkin va yangi fayl qayerga qoʻyiladi. Har bir faylning vazifasi:
[README](../README.md#tuzilishi). Native ilovaga oʻtish rejasi: [native-migration.md](native-migration.md).

## Nima qayerda

| Joy | Nima |
|---|---|
| `web/` | Veb qismning hamma manbasi: uchta sahifa (`index.html` — koʻruvchi, `editor-src.html` — muharrir, `licenses.html`), umumiy skriptlar, arxiv va rasm uchun alohida oqimlar (`…worker.js`, `rarunpack.js`), lugʻat (`i18n-dict.js`), shriftlar (`fonts/`) |
| `assets/`, `libs/` | Hosil qilinadi va yuklab olinadi, repozitoriyda yoʻq: `build.sh --assets` va `setup-libs.sh`. Bu yerda hech narsa qoʻlda oʻzgartirilmaydi |
| `tools/` | Yigʻish paytida ishlaydigan skriptlar: `blank_comments.py` izohlarni paketdan chiqaradi |
| `app/` | Ilovaning oʻzi: `Activity` lar, WebView va uning koʻprigi, fayllar, native ekranlarni telefon bilan ulash |
| `feature/home/` | Native ekranlar va ularning modeli. Har bir ekranning oʻz paketi bor: `uz.bitik.home` (bosh sahifa va hammasiga umumiy qism), `.settings` (Sozlamalar, Diagnostika), `.language` (birinchi ochilishdagi til oynasi) |
| `feature/viewer/` | Ochiq hujjat ustidagi panellar va oynalar (`uz.bitik.viewer`): yuqori panel va qidiruv, sahifa belgisi, bildirishnoma, menyu, oynalar. Hujjatning oʻzi sahifada (WebView). Qoidalari va holati `:core:rules` da (`viewer/`). Ilovaga `PhoneViewer` ulaydi. Video va ovoz pleyerining boshqaruvi ham shu yerda (`PlayerPanel`, qoidalari `player/` da), uni ilovaga `PhonePlayer` ulaydi |
| `core/design/` | Ranglar, shriftlar, ikonkalar va komponentlar (Compose) |
| `core/data/` | Native ombor (Room) |
| `core/rules/`, `core/i18n/` | Qoidalar va tarjimalar, oddiy Kotlin: Android kerak emas |
| `gallery/` | Ilovaga kirmaydi: Compose qismlarini rasmga oladi |
| `tests/` | Brauzer sinovlari (`tests/web/`), paket tekshiruvi (`check_package.py`), veb va Composeʼni solishtirish (`parity/`; ilovadan ketgan veb bosh sahifa u yerda etalon boʻlib turadi: `parity/reference/`), qurilma sinovlari va ularning ikkita yordamchi ilovasi (`device/`), kutilgan javoblar (`fixtures/`), umumiy yordamchilar (`lib/`). Kotlin sinovlari oʻz moduli ichida |

## Kim kimga tayanadi

```
:app ──► :feature:home ──► :core:design
  │            └─────────► :core:rules ──► :core:i18n
  ├────► :feature:viewer ► :core:design, :core:rules
  ├────► :core:data ─────► :core:rules
  └────► :core:i18n
:gallery ► :feature:home, :feature:viewer, :core:design, :core:i18n
```

- Oʻq faqat pastga qaraydi: `core` hech qachon `feature` ga ham, `app` ga ham tayanmaydi; bitta `feature` ikkinchisiga tayanmaydi, ularni
  `app` ulaydi. Yagona istisno sinovda: `:core:data` sinovlari `:feature:home` modelini haqiqiy ombor bilan tekshiradi.
- `:feature:home` omborni `compileOnly` bilan koʻradi (`LibraryHomeStore`): kutubxonani unga `app` beradi.
- `:app` da `PhoneHome`, `PhoneViewer` va `PhonePlayer` dan boshqa hech bir sinf Composeʼni nomlamaydi, aks holda Telegramdan ochilgan fayl ham uni yuklaydi (`StartTest`).
- `core/rules` va `core/i18n` ga Android sinfi kirmaydi.
- Moduldan tashqariga kerak boʻlmagan narsa `internal` yoki `private` boʻladi.

## Yangi fayl qayerga

| Nima | Qayerga |
|---|---|
| Yangi native ekran, bosh sahifadan ochiladi va uning modelidan foydalanadi | `feature/home`, oʻz paketi (`uz.bitik.home.<ekran>`): ekran va uning holati |
| Ochiq hujjat ustidagi panel yoki oyna | `feature/viewer`; nima koʻrinishi va nima buyurilishi — `core/rules`, `viewer/`, xabari `tests/fixtures/viewer.tsv` da |
| Pleyerning koʻrinishi yoki qarori | `feature/viewer` (`PlayerScreen`); qachon ijro etiladi, tugmalar qachon yoʻqoladi — `core/rules`, `player/`. Oʻynatuvchi (`MediaPlayer`) va rasm yuzasi `app` da, `PhoneEngine`, `Engine` interfeysi ortida; ovoz navbati va quloqchin `PhonePlayer` da |
| Oʻz modeli bor boshqa katta qism | yangi `feature/<nom>` moduli |
| Veb bilan solishtiriladigan qism: tugma, qator, oyna, ekranning toʻliq paneli | `core/design`, `components/`, har komponentga bitta fayl; juftligi `tests/parity/targets.js` da |
| Androidʼsiz hal boʻladigan qoida | `core/rules` |
| Saqlanadigan maʼlumot | `core/data`; jadval oʻzgarsa, yangi sxema va koʻchirish sinovi bilan |
| `Context`, `Uri`, `Intent` yoki WebView kerak boʻlgan kod | `app` |
| Veb skript | `web/`; yoniga `build.sh` va `tests/check_package.py` dagi qatori |
| Brauzer sinovi | `tests/web/<nom>.test.js`; nomi `tests/package.json` dagi `test` qatorida, aks holda u ishga tushmaydi (`units.test.js` unutilganini aytadi) |
| Matn | `web/i18n-dict.js`; `app` ning oʻz xabarlari (ulashish, WebView yoʻqligi) hozircha `I18n.java` da |
| Kutubxona, Gradle plagini, `compileSdk`, `minSdk` va `targetSdk` versiyasi | `gradle/libs.versions.toml`. Istisnolar yigʻish fayllarida: `buildToolsVersion` (`app`), Java versiyasi (har modulda), `:core:data` ning oʻz `compileSdk` i |

Kotlin fayli paketiga mos papkada, `src/main/kotlin` ostida turadi. `:app` dagi Java fayllar ham shu yerda, Kotlin fayllar yonida; oxirgisi
Kotlinʼga oʻtganda `app/build.gradle.kts` dagi `java.directories` qatori oʻchiriladi.

## Nomini oʻzgartirib boʻlmaydigan narsalar

Ularga foydalanuvchining telefoni yoki boshqa ilova bogʻlangan: ilova identifikatori, manifestdagi toʻrt sinf (`MainActivity`, `OpenActivity`,
`PlayerActivity`, `FavProvider`: ishga tushirish belgisi va boshqa ilovalarga berilgan ruxsatlar), `uz.bitik.data.BitikDatabase` va jadvallar, koʻprik
metodlari, paket ichidagi `assets/` nomlari, telefondagi sozlama va fayl nomlari.

Paket nomi kodda ham yozilgan. Paket koʻchirilsa, shu joylar qaraladi: `packageScope` (`app/build.gradle.kts`), `TRUE_LINES` va `MADE_BY_NAME`
(`tests/check_package.py`), `StartTest`, `Journal.ours`, `gallery` dagi rasmlar papkasi (u sinf nomidan yasaladi).

## Nega bunday emas

- **`app` ichida vazifa boʻyicha paketlar yoʻq.** Javaʼda «faqat shu modul» degan chegara yoʻq: fayllar boʻlinsa, 80 ga yaqin metod va maydon hammaga
  ochiq boʻlib qoladi. Kotlinʼga oʻtgach `internal` yetadi va boʻlish faqat `import` larni oʻzgartiradi. Shungacha guruhlar: veb
  sahifa (`WebHost`, `WebRoom`, `Bridge`, `PageQueue`, `TextSizes`), native ekranlar (`NativeHome`, `PhoneHome`, `HomeWatch`,
  `Front`, `WarmUp`, `PhoneFacts`), hujjat ustidagi native panellar (`NativeViewer`, `PhoneViewer`, `ViewerLook`, `InOrder`, `BarsRoom`),
  fayllar (`AppFiles`, `FavCopies`, `LookUp`, `SentFiles`; HEIC: `PhonePhotos`, `HeicDecoder`; sahifa soʻraydigan manzillar: `Route`), ombor (`StoreHost`, `Install`), umumiy (`Journal`, `I18n`, `Back33`).
- **Sozlamalar va til oynasi alohida modul emas.** Uchala ekranning modeli, ombori va telefon bilan aloqasi bitta (`HomeModel`, `HomeStore`,
  `HomeHost`). Modul koʻpaysa, sozlash ishi koʻpayadi, chegara esa paydo boʻlmaydi.
- **`core/data` boʻlinmagan.** U kichik, Room sxemasining papkasi esa sinfning toʻliq nomidan yasaladi.
- **`components/` ichida papkalar yoʻq.** Har komponent bitta fayl va nomi bilan topiladi.
- **Gradle uchun umumiy plagin (convention plugin) yoʻq.** Takrorlanadigani har modulda bir necha qator; alohida yigʻma esa oʻz sozlamasi va nazorat
  yigʻindilarini talab qiladi. Modullar koʻpaysa, qayta koʻriladi.
- **`index.html` boʻlinmagan.** Har yangi fayl paketni va CSPʼni oʻzgartiradi. Eski bosh sahifa ketgach u ancha qisqardi (3-bosqichda panellar ham ketadi), shundan keyin qayta koʻriladi.
- **`web/` ichida papkalar yoʻq.** Fayllar kam, ularning yoʻli esa yigʻish va sinovlarda koʻp joyda yozilgan.

## iOS

iOS ilovasi alohida repozitoriyda, Swiftʼda yoziladi ([native-migration.md](native-migration.md), 4-qaror) va `web/` ni shu yerdan oladi: lugʻat, shriftlar va sahifalar
mantiqining koʻp qismi Androidga bogʻliq emas. Oʻz koʻprigi esa kerak: sahifalar `window.BitikAndroid` ni chaqiradi, `errlog.js` va `build.sh` dagi CSP ga Androiddagi
manzil (`appassets.androidplatform.net`) yozilgan. Ekranlar har tizimda native boʻladi. `core/rules` va `core/i18n` oddiy Kotlin boʻlgani uchun ularni ulashish yoʻli ochiq
qoladi; bu qaror hali qabul qilinmagan.
