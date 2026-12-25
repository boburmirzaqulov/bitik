# Native ilovaga oʻtish rejasi

Bu hujjat Bitikni WebView ichidagi veb ilovadan native Kotlin + Jetpack Compose ilovaga oʻtkazish qarorlari va
bosqichlarini qayd etadi. Bosqich tugaganda yoki qaror oʻzgarganda shu fayl ham yangilanadi.

Asosiy shart bitta: **interfeys va undan foydalanish tartibi oʻzgarmaydi.**

## Hozirgi holat va sabab

Interfeysning deyarli hammasi — bosh sahifa, Sozlamalar, koʻrish oynasi, muharrir — bitta WebView ichidagi veb ilova
(`web/index.html`, `editor-src.html` va JS kutubxonalar: pdf.js, docx-preview, SheetJS, pptx-preview, mammoth,
libarchive.js, JSZip). Android qismi — uning atrofidagi yupqa qobiq; faqat video pleyer allaqachon native (`PlayerActivity`).

- Bosh sahifa ham WebView ichida: u veb sahifa yuklangandan keyingina koʻrinadi. Native ekran tezroq ochilishi kutiladi;
  bu 2-bosqichda oʻlchanadi (`tests/device/start-time.js`).
- Tanlanganlar, soʻnggi fayllar va oʻqish joylari WebViewʼning `localStorage` ida turadi, native omborda emas.
- Katta rasm, video va PDF uchun Androidʼning oʻz vositalari bor (4- va 5-bosqichlar).

## Toʻrtta qaror

### 1. Qismma-qism, birdaniga emas

Ilova boshidan qayta yozilmaydi: native ekranlar eski ekranlarni birma-bir almashtiradi (strangler usuli).
Har bir bosqich ishlaydigan reliz bilan tugaydi. Almashtirilgan eski ekran yana bitta versiya davomida ilovada
qoladi va muammo chiqsa, unga qaytish mumkin.

### 2. Office va muharrir veb dvigatelda qoladi

Word, Excel, PowerPoint va muharrir hozirgi veb dvigatelda ishlayveradi, lekin u alohida modulga ajratiladi va
ilova bilan tor va qatʼiy tiplangan koʻprik orqali bogʻlanadi. Uning atrofidagi hamma narsa — yuqori panel, menyular,
qidiruv, sahifa belgisi — native boʻladi. Sabablari:

- hujjat koʻrinishi allaqachon tekshirilgan (brauzer sinovlari, 200 dan ortiq);
- bepul va internet talab qilmaydi;
- Androidʼda Office hujjatlarini chizadigan mos bepul native kutubxona topilmadi: Apache POI faylni oʻqiydi, lekin
  matnni sahifalarga joylashtirmaydi;
- rejadagi iPhone ilovasi (Swift, alohida repozitoriy) shu dvigatelni WKWebViewʼda ishlatishi mumkin (sinalmagan);
  hujjat ikkala tizimda oʻxshash koʻrinishi kutiladi.

### 3. «Oʻzgarmaydi» degani oʻlchanadi

Bugungi veb ilovaning har bir qismi (tugma, qator, karta, panel) telefon zichligida suratga olinadi va oʻlchanadi: ikki xil
ekran eni, yorugʻ va tungi mavzu, matn uzunligi muhim joylarda besh til. Har bir native qism shu etalon bilan avtomatik
solishtiriladi (`tests/parity`, CIʼda alohida ish). Etalonlar repozitoriyda saqlanmaydi: ular har safar haqiqiy veb ilovadan
yangidan olinadi, shuning uchun eskirib qolmaydi. Farq chegaralari oʻlchab belgilangan va `tests/parity/README.md` da
yozilgan: masalan, matn qatori 0,65 pikseldan, quti chegarasi 1 pikseldan ortiq farq qilmasligi, tekis rang esa aynan bir xil boʻlishi kerak
(yarim shaffof joylarda bir pogʻona farqqa ruxsat bor).

### 4. Har bir tizimda oʻzining native interfeysi

iPhone ilovasi ham rejada. Loyiha egasining talabi: ilova Androidʼda ham, iPhoneʼda ham shu tizimning oʻz ilovasidek ishlashi kerak.
Shuning uchun:

- **Ekranlar umumiy emas.** Androidʼda Jetpack Compose, iPhoneʼda SwiftUI (Swift, alohida repozitoriy). Compose Multiplatform
  ishlatilmaydi: u iPhoneʼda ham ekranni oʻzi chizadi, surish, matn tanlash va tizim odatlari esa iPhoneʼniki boʻlmay qoladi.
- **Umumiy boʻladigani:** veb dvigatel (Office hujjatlari, muharrir, arxivlarni ochish) va lugʻat (`web/i18n-dict.js`).
- **Mantiq ekrandan ajratiladi.** 2-bosqichdan boshlab saralash, qidiruv, oʻqish joylari va shunga oʻxshash qoidalar Android sinflarisiz,
  oddiy Kotlinʼda yoziladi. Shunda ularni telefonsiz tez sinash mumkin, iPhone ilovasi esa shu qoidalar va sinovlarga tayanadi.

## Texnik tanlovlar

| Soha | Tanlov |
|---|---|
| Til va interfeys | Kotlin, Jetpack Compose; Activityʼlar hozirgidek qoladi (`MainActivity`, boshqa ilovadan ochilgan fayl uchun `OpenActivity`, `PlayerActivity`) |
| Holat | ViewModel + StateFlow, coroutines |
| Maʼlumotlar | Room — soʻnggi fayllar, tanlanganlar, oʻqish joylari va sozlamalar (bitta ombor; DataStore kerak boʻlmadi) |
| Office va muharrir | Hozirgi veb dvigatel, alohida modulda |
| Yigʻish | Gradle, R8, sha256 yigʻindisi bilan tekshiriladigan bogʻliqliklar |
| Xavfsizlik | Hozirgi shartlar oʻzgarmaydi («Oʻzgarmas xavfsizlik shartlari» boʻlimiga qarang) |

## Bosqichlar

Muddatlar bitta tajribali (senior) dasturchi uchun taxmin, sana emas. Jami 23 hafta, yaʼni zaxirasiz 5 oydan sal koʻp; amalda 6 oy atrofida.

| № | Bosqich | Nima qilinadi | Muddat | Holati |
|---|---|---|---|---|
| 0 | Poydevor | Gradle va Kotlin, ilovaning oʻzi oʻzgarmaydi; CI va imzolash yangi yigʻishda | 1 hafta | bajarildi |
| 1 | Dizayn tizimi va maʼlumotlar | Composeʼda ranglar, shriftlar, ikonkalar va komponentlar; tarjimalar bitta manbadan; native ombor (hozircha `localStorage` ning nusxasi); veb bilan solishtirish vositasi | 3 hafta | bajarildi (3.11.0; telefonda sinalgan) |
| 1a | Katta shrift | Ilovaning oʻz interfeysi telefon sozlamasidagi shrift oʻlchamiga ergashadi (80–200 %); hujjatning oʻzi ergashmaydi; hamma ekran 85, 130 va 200 % da tekshirilgan; 100 % da hech narsa oʻzgarmaydi | 1 hafta | bajarildi (3.12.0; telefonda sinalgan) |
| 2 | Bosh sahifa, Sozlamalar, Diagnostika | Tokcha, roʻyxat, qidiruv, nom berish oynasi; ochilish vaqti shu bosqichdan oldin va keyin oʻlchanadi | 4 hafta | boshlandi |
| 3 | Koʻrish oynasining panellari | Yuqori panel, ⋮ menyusi, qidiruv, toʻliq ekran, burish | 3 hafta | rejada |
| 4 | Rasm, matn, JSON, video, arxivlar | Katta rasmlar boʻlaklab chiziladi; video pleyer `VideoView` dan Media3ʼga oʻtadi; arxiv roʻyxati native, ochish hozirgi dvigatelda | 3 hafta | rejada |
| 5 | PDF | Jetpack PDF sinovi va qaror (pastga qarang) | 3 hafta | rejada |
| 6 | Office dvigatelini ajratish | Tor koʻprik; keraksiz boʻlib qolgan veb kod olib tashlanadi | 3 hafta | rejada |
| 7 | Yakunlash va 4.0.0 | Tezlik, TalkBack, planshetlar, Google Play | 2 hafta | rejada |

### Maʼlumotlarni koʻchirish: ikki qadam

Tanlanganlar va oʻqish joylari — foydalanuvchining yoʻqotib boʻlmaydigan maʼlumoti, shuning uchun koʻchirish ikki qadamga boʻlingan.

1. **Kuzatuvchi ombor (1-bosqich, 3.11.0 dan).** Asosiy manba hamon sahifaning `localStorage` i. Sahifa ochilganda hamma
   yozuvni, keyin har bir oʻzgarishni native omborga yuboradi (`web/mirror.js`); ombor ularni saqlaydi, lekin hech bir ekran
   undan oʻqimaydi. Sozlamalar › Diagnostika ikkala tomondagi yozuvlar soni va nazorat yigʻindisini solishtirib, «Maʼlumotlar
   nusxasi mos» yoki farq borligini koʻrsatadi. Shu tariqa ombor haqiqiy telefonlarda, haqiqiy maʼlumot bilan sinaladi, xato
   boʻlsa ham foydalanuvchi hech narsa yoʻqotmaydi. Muharrir qoralamasi va xatolar jurnali omborga yuborilmaydi.
   Ombor fayli (`databases/bitik.db`) Androidʼning zaxira nusxasiga va telefondan telefonga koʻchirishga kiradi — xuddi
   `localStorage` ning oʻzi kabi: unda yangi turdagi maʼlumot yoʻq, bor maʼlumotning (fayl nomlari, manzillar, tanlanganlarga
   berilgan nomlar, oʻqish joylari) ikkinchi nusxasi bor. Muqova rasmlari avvalgidek zaxiraga kirmaydi.
2. **Manba almashadi (2-bosqich, birinchi native ekran bilan).** Asosiy manba — native ombor; hali veb boʻlgan ekranlar
   (Office koʻrish oynasi ham) maʼlumotni koʻprik orqali oladi. Yozuvlar ikkala omborga ham yoziladi; bu shu maʼlumotni
   koʻrsatadigan oxirgi veb ekran almashtirilgan relizdan keyin yana bitta reliz davom etadi. `localStorage` dagi eski nusxa
   undan keyin yana ikki reliz saqlanadi va faqat shundan soʻng oʻchiriladi.

Ikkinchi qadamdan oldin hal qilinishi shart: ombor fayli buzilgan holatda nima boʻlishi (hozir u shunchaki qaytadan
toʻldiriladi, chunki manba sahifada); 1 MB dan katta yozuv (hozir u koʻprikdan oʻtmaydi va nusxada boʻlmaydi); tanlangan
tilning qayerda saqlanishi (Android tomondagi `lang` sozlamasi har ishga tushishda qayta yoziladi, uni «tanlov» deb oʻqib boʻlmaydi).

### 1a-bosqich: katta shrift (3.12.0)

3.11.0 gacha ilova matnni 100 % ga qotirar edi: telefon sozlamasida shriftni kattalashtirgan odam Bitikda buni koʻrmasdi.
Endi:

- **Interfeys ergashadi, hujjat ergashmaydi.** Yozuvlar, tugmalar, menyu, dialoglar telefon sozlamasiga qarab kattalashadi
  yoki kichrayadi (80 % dan 200 % gacha). PDF, Word, Excel sahifasi va boshqa hujjatlarning ichi oʻz oʻlchamida qoladi
  (chimdish va + − bilan kattalashadi); Word oʻqish rejimining oʻz A− / A+ sozlamasi ham.
- **Oʻlchamlar — Androidʼning oʻziniki.** Sahifa har bir matn oʻlchamini telefonning oʻzidan soʻraydi (`TextSizes.kt`,
  `web/textsize.js`): Android 7–13 da oddiy koʻpaytma, 14 da qurilmaga qarab, 15 va undan keyingisida mayda matn koʻproq,
  yirik sarlavha kamroq kattalashadigan jadval. Native komponentlar ham telefondan soʻraydi, shuning uchun veb ekran va
  uning oʻrniga keladigan native qism har qanday sozlamada bir xil oʻlchamda chiqadi.
- **Shrift oʻzgarsa, ochiq hujjat yopilmaydi.** Sahifa qayta yuklanmaydi, oʻqilayotgan joy saqlanadi.
- **100 % da koʻrinish 3.11.0 niki, quyidagi tuzatishlardan tashqari.** Buni ikki sinov ushlab turadi: 100 % da amal qiladigan
  CSS 3.11.0 matni bilan qator-qator solishtiriladi, tanlangan holatlardagi elementlarning oʻrni va oʻlchami esa telefon
  zichliklarida (2,625 va 3) tekshiriladi. Ataylab oʻzgargan joylar: uzun nomli faylning amallar oynasi va uzun soʻzli
  bildirishnoma endi ekrandan chiqmaydi; Diagnostika oynasi suriladi va unda shrift oʻlchami qatori bor; litsenziyalar
  sahifasining sarlavhalari tarjima qilingan; HTML sifatida saqlangan `.doc` ichidagi `note`, `btn` kabi klass nomlari
  ilovaning koʻrinishini olmaydi.
- **Joylashuv qoidalari bitta.** Matn sigʻmaganda nima qayerga tushishi (roʻyxat qatoridagi vaqt, sozlama qiymati, dialog
  tugmalari, «Fayl oçiş» tugmasi va hokazo) veb va native uchun bitta roʻyxatda yozilgan: [large-text.md](large-text.md).
- **Diagnostika** ishlatilayotgan shrift oʻlchamini koʻrsatadi.

Loyiha egasining telefonida sinalgan; emulyatorda Android 15 va Android 7 da ssenariylar oʻtadi. Hali sinalmagani: boshqa
ishlab chiqaruvchilarning oʻz shrift sozlamalari, TalkBack. Native komponentlar veb bilan 100, 130 va 200 % shriftda, 2,625, 3 va
3,25 zichlikda, katta shrift shu zichliklarning har birida ham solishtirilgan: 772 juftlik, REVIEW ham, FAIL ham yoʻq
(`node tests/parity/run.js --large-text --phone`). Yetti juftlik solishtirilmaydi: qoraqalpoqcha «ǵ» ilova shriftida yoʻq. Bittasi
sababi yozilib qabul qilingan (`tests/parity/accepted.json`): 394 dp, 130 % da bildirishnomadagi tagchizigʻining bitta piksel ustuni.
Komponentlar hali ilovaga kirmagan.

### 5-bosqich: PDF boʻyicha qaror

Jetpack PDF (`androidx.pdf`) 2026-yil avgustda 1.0.0-beta01 ga yetdi. Uning oʻqish va chizish qismi Android 9 (API 28) gacha
qoʻllab-quvvatlanadi, ayrim imkoniyatlari esa yangiroq tizimni talab qiladi; Bitik Android 7 (API 24) dan boshlab ishlaydi.
Compose bilan ishlatish uchun compileSdk 37 kerak (hozir 36).

Sinov uch xil faylda (parolli, 200 MB li va skanerlangan PDF) hamda API 28 va API 35 emulyatorlarida oʻtkaziladi. Oʻtish sharti:
hozirgi imkoniyatlarning hammasi (qidiruv, burish, sahifaga oʻtish, tungi oʻqish, oʻqish joyi, muqova) ishlaydi, ochilish vaqti va
xotira sarfi hozirgidan yomon emas. 3 hafta sinov va qarorni qamraydi; native PDF ekranining muddati qarordan keyin alohida baholanadi.

- Sinovdan oʻtsa: API 28+ da Jetpack PDF, undan eski telefonlarda hozirgi dvigatel (pdf.js). Ikki yoʻl ham sinovlarda qoladi.
- Oʻtmasa: PDF hamma telefonda hozirgi dvigatelda qoladi, qaror keyinroq qayta koʻriladi.

## 0-bosqich qarorlari

Yigʻish qoʻlda yozilgan skriptdan Gradleʼga oʻtdi, Kotlin ulandi (birinchi Kotlin sinfi — `OpenActivity.kt`), ilovaning ishlashi
oʻzgarmadi. Veb qismi joyida qoldi; uni avvalgidek `build.sh --assets` yigʻadi, Gradle esa shu skriptni chaqiradi.

| Nima | Versiya | Izoh |
|---|---|---|
| Gradle | 9.6.1 | Wrapper orqali; Gradle arxivining sha256 yigʻindisi `gradle-wrapper.properties` da |
| Android Gradle plugin | 9.5.3 | Kotlinʼni oʻzi kompilyatsiya qiladi, alohida Kotlin plugini ulanmagan |
| Kotlin | 2.5.0 | Plugin bilan keladigan kompilyator eskiroq, shuning uchun yangisi `build.gradle.kts` da ulangan (versiya — `gradle/libs.versions.toml` da) |
| JDK | 25 | Gradle, kompilyator, R8 va lint JDK 25 da ishlaydi (`gradle/gradle-daemon-jvm.properties` va toolchain; CI ham shunda). Kodning til darajasi Java 17: Android vositalari hujjatida koʻrsatilgan eng yuqori daraja shu |
| compileSdk / targetSdk | 36 | |
| minSdk | 24 | Android 7: qoʻllab-quvvatlanadigan telefonlar doirasi oʻzgarmadi |

- **Versiya bitta joyda.** `version.properties` ni `build.sh` ham, Gradle ham oʻqiydi: veb qismidagi va paketdagi
  versiya bir-biridan farq qilmaydi.
- **R8 kodni birlashtirmaydi va nomlarni oʻzgartirmaydi.** U ishlatilmaydigan kodni olib tashlaydi va metod ichidagi kodni
  soddalashtiradi (oʻzgarmas qiymatlarni oldindan hisoblaydi, `private` aʼzolarni ochiq qiladi), lekin metodlarni bir-biriga
  qoʻshmaydi: sinf, metod va fayl nomlari hamda qator raqamlari joyida qoladi. `-dontobfuscate`: manba kodi ochiq, nomlarni yashirish hech narsani
  himoya qilmaydi, «Diagnostika» jurnali esa haqiqiy sinf nomlari bilan foydali. `-dontoptimize`: optimizatsiya qator
  raqamlari va fayl nomlarini oʻzgartiradi, xato izini mapping faylisiz oʻqib boʻlmay qoladi. Compose tezligi R8
  optimizatsiyasiga bogʻliq, shuning uchun Compose qoʻshilganda bu qaror qayta koʻriladi.
- **JS koʻprigi saqlanadi.** Sahifa `@JavascriptInterface` metodlarini nomi bilan chaqiradi; `app/proguard-rules.pro`
  ularni olib tashlash va nomini oʻzgartirishni taqiqlaydi.
- **Bogʻliqliklar tekshiriladi.** `gradle/verification-metadata.xml` dagi sha256 ga mos kelmagan faylni Gradle rad etadi.
  Maven Central bitta manzildan keladigan soʻrovlar sonini cheklaydi (CIʼda «429 Too Many Requests» yigʻishni toʻxtatgan),
  shuning uchun avval uning Googleʼdagi nusxasi soʻraladi; qaysi biri javob bersa ham, fayl shu sha256 ga mos kelishi shart.
  Veb kutubxonalar ham `setup-libs.sh` da sha256 bilan qotirilgan, paketdagi har bir fayl esa `tests/assets.sha256` bilan solishtiriladi.
  Yangilash tartibi — [README.md](../README.md) ning «Bogʻliqliklarni yangilash» boʻlimida.

## 1-bosqich qarorlari

Foydalanuvchi koʻradigan hech narsa oʻzgarmadi (Diagnostikadagi bitta yangi qatordan tashqari). Ilovaga hozircha faqat
`:core:data` ulangan; Compose va komponentlar ilova paketiga 2-bosqichda, birinchi native ekran bilan kiradi.

| Modul | Vazifasi | Veb bilan nima bogʻlab turadi |
|---|---|---|
| `:core:i18n` | Lugʻat, lotin → kirill oʻgirish, sanalar. Oddiy Kotlin, Android kerak emas | Lugʻat yigʻish vaqtida `web/i18n-dict.js` dan hosil boʻladi; sahifa hosil qilgan `tests/fixtures/i18n.tsv` dagi har bir javobni Kotlin ham aynan shunday berishi shart |
| `:core:design` | Ranglar, shriftlar, oʻlchamlar, soyalar, ikonkalar, komponentlar (Compose, Materialʼsiz) | `CssDriftTest` va `IconDriftTest`: CSSʼdagi qiymat yoki SVG oʻzgarsa, sinov yiqiladi; koʻrinish — `tests/parity` |
| `:core:data` | Room ombori va veb nusxasini qabul qiluvchi qism | `tests/mirror.test.js`, `tests/data-parity.test.js`, emulyatorda `PhoneDatabaseTest` va qurilma ssenariysi (ilova oʻldirilgandan keyin ham nusxa mos) |
| `:gallery` | Rasmlar chiziladigan modul, ilovaga kirmaydi | — |

- **Compose foundation, Materialʼsiz.** Bitikning koʻrinishi Material emas; Material komponentlarini qayta boʻyashdan koʻra
  oʻzimiznikini yozish aniqroq va paketni kichikroq qiladi. Versiyalar: Compose BOM 2026.12.00, Room 2.8.5 (KSP bilan).
  Compose modullari compileSdk 37.1 ni talab qiladi; ilovaning targetSdk va minSdk qiymatlari oʻzgarmadi.
- **Brauzer telefondagidek sozlanadi.** Solishtirishda Chromium telefon zichligida (`--force-device-scale-factor`) va shrift
  «hinting»isiz (`--font-render-hinting=none`) ishga tushiriladi: Android harflarni piksel toʻriga tortmaydi, headless Chromium
  esa tortadi va qator 3–4 pikselga farq qilib qoladi (CIʼda shunday boʻlgan).
- **Komponentlardagi tuzatishlarning sababi yozilgan.** Brauzer uzunliklarni avval qoʻshib, keyin yaxlitlaydi, Compose esa
  har birini alohida yaxlitlaydi; qator balandligini Compose butun pikselgacha oshiradi. Har bir shunday tuzatish kodda izoh bilan turadi.
- **2-bosqichda toʻgʻrilanadigan maʼlum farq.** Bildirishnoma (toast) matnida qator uzilishi boʻlsa (boshqa ilovadan kelgan fayl
  nomida uchrashi mumkin), veb uni boʻshliq qilib koʻrsatadi, native komponent esa yangi qatordan boshlaydi.
- **Tekshirilmagani.** Rasmlar kompyuterda chizilgan. Haqiqiy telefondagi koʻrinish, bosishga javob, animatsiyalar, klaviatura
  va TalkBack 2-bosqichda, komponentlar birinchi marta ekranga chiqqanda sinaladi.

### Loyiha egasi hal qiladigan savollar

Veb ilovadagi quyidagi holatlar native tomonga aynan koʻchirildi (shart — «oʻzgarmaydi»). Tuzatish kerak boʻlsa, bu alohida,
koʻrinadigan oʻzgarish boʻladi:

- Oʻzbekiston bayrogʻida 12 ta oʻrniga 11 ta yulduz chizilgan.
- Qoraqalpoq tilidagi ǵ va ń harflari ilova shriftida (Golos Text) yoʻq: ular telefonning oʻz shrifti bilan chiziladi.
- Tungi mavzuda fayl turi belgisi (masalan, och yashil ustidagi oq «XLSX») past kontrastli; qidiruvni tozalash tugmasining
  bosilgani koʻrinmaydi; menyudagi oʻchiq almashtirgichning dumalogʻi fonga qoʻshilib ketadi.
- Besh harfli tur belgisi («XHTML») 36 dp kvadratga sigʻmay, oʻng chetida kesiladi.
- Rus tilida fayli topilmagan tanlanganning ostidagi yozuv qoʻshni muqova tomonga 7 dp chiqib turadi.
- Bildirishnoma (toast) ekran enining yarmidan oshmaydi, CSSʼda esa kengroq boʻlishiga ruxsat berilgan.
- Tugmaning oʻchirilgan (disabled) koʻrinishi vebda yoʻq: u yoqilgandek koʻrinadi.

## Bosqich qachon tugagan hisoblanadi

- brauzer sinovlari oʻtgan (`npm test`);
- qurilma sinovlari emulyatorda oʻtgan (`tests/device/`);
- paket tekshiruvi oʻtgan (`tests/check_package.py`);
- veb bilan solishtirish oʻtgan (`node tests/parity/run.js`): har bir native qism PASS, yoki REVIEW boʻlsa — sababi yozib qabul qilingan;
- eng eski Android (API 24 emulyatori) sinovlari oʻtgan (`tests/device/run.sh oldest`): ilova oʻrnatiladi, ishga tushadi va boshqa
  ilovadan fayl qabul qiladi (veb sahifalar u yerdagi eski WebViewʼda ishlamaydi; native ekranlar esa shu yerda sinaladi);
- loyiha egasi buildni haqiqiy telefonda sinab koʻrgan;
- reliz izohida foydalanuvchi nimani sezishi va nimani sezmasligi yozilgan.

## Xavflar

| Xavf | Chora yoki izoh |
|---|---|
| Koʻchirishda tanlanganlar yoʻqolishi | Ikkala omborga yozish va eski omborning zaxira nusxasi (1-bosqich) |
| Jetpack PDF yetarli boʻlmasligi | 5-bosqichdagi sinov; hozirgi PDF dvigateli olib tashlanmaydi |
| APK hajmi oshishi | 3.11.0 da 6,5 MB (Room va coroutines qoʻshildi, +0,2 MB). Compose ilovaga 2-bosqichda kiradi: yana taxminan 2–3 MB kutiladi (oʻlchanmagan). Bu paket tekshiruvidagi 8 MB chegaradan oshishi mumkin: chegara faqat koʻrib chiqilgan qaror bilan koʻtariladi |
| Ekran aynan bir xil chiqmasligi | Qotib turgan koʻrinish oʻlchanadi va chegaralar ichida bir xil (`tests/parity`). Oʻlchanmaydigani: surish inersiyasi, animatsiyalar, bosishga javob, haqiqiy telefonning zichligi — bular har bir ekran almashtirilganda qurilmada qoʻlda solishtiriladi |
| Kompyuterdagi rasm telefondagidan farq qilishi | Etalon ham, native rasm ham kompyuterda chiziladi (Chromium va Android Studio renderi). Birinchi native ekran chiqqanda telefondagi skrinshot bilan bir marta solishtiriladi va farq boʻlsa chegaralar qayta koʻriladi |
| Kutubxonalar manifestga ruxsat yoki komponent qoʻshishi (masalan, AndroidX core, Media3) | `tests/check_package.py` buni ushlaydi; ortiqcha yozuv `tools:node="remove"` bilan olib tashlanadi, zarur komponent esa koʻrib chiqilgach tekshiruv roʻyxatiga qoʻshiladi. «Ruxsat yoʻq» sharti oʻzgarmaydi |

## Oʻzgarmas xavfsizlik shartlari

Har bir bosqich quyidagilarni saqlashi shart:

- ilova hech qanday ruxsat soʻramaydi, INTERNET ham yoʻq;
- imzo kaliti (`keys/`) hech qachon repozitoriyga qoʻshilmaydi;
- repozitoriyda .apk va .aab fayllar boʻlmaydi;
- xatolar jurnalida fayl nomi, manzili, hujjat matni va tanlangan faylga berilgan nom boʻlmaydi;
- kichik rasmlar (muqovalar) faqat tanlanganlar va suratlar uchun yasaladi va zaxira nusxaga (backup) kirmaydigan
  papkada turadi;
- boshqa ilovadan ochilgan fayl WebViewʼga tasodifiy token bilan va `sandbox` CSP ostida beriladi.
