# Native ilovaga oʻtish rejasi

Bu hujjat Bitikni WebView ichidagi veb ilovadan native Kotlin + Jetpack Compose ilovaga oʻtkazish qarorlari va
bosqichlarini qayd etadi. Bosqich tugaganda yoki qaror oʻzgarganda shu fayl ham yangilanadi.

Asosiy shart bitta: **interfeys va undan foydalanish tartibi oʻzgarmaydi.**

## Hozirgi holat va sabab

Interfeysning deyarli hammasi — bosh sahifa, Sozlamalar, koʻrish oynasi, muharrir — bitta WebView ichidagi veb ilova
(`web/index.html`, `web/editor-src.html` va JS kutubxonalar: pdf.js, docx-preview, SheetJS, pptx-preview, mammoth,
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
| Holat | oddiy sinf (`HomeModel`) + StateFlow, coroutines |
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
| 2 | Bosh sahifa, Sozlamalar, Diagnostika | Tokcha, roʻyxat, qidiruv, nom berish oynasi; ochilish vaqti shu bosqichdan oldin va keyin oʻlchanadi | 4 hafta | bajarildi (3.14.0; telefonda ishlayapti) |
| 2a | 3.14.1: sinovdan chiqqan ishlar | «Yozuv kattaligi» Sozlamalarda; ikki hujjat aralashmaydi (3.3a shu yerda chiqdi); saqlanmagan jadval ustidan boshqa fayl ochilsa va formula oxirigacha yozilmagan boʻlsa, avval soʻraladi | rejadan tashqari | chiqdi (3.14.1) |
| 3 | Koʻrish oynasining panellari | Yuqori panel, ⋮ menyusi, qidiruv, toʻliq ekran, burish | 3 hafta | chiqdi (3.15.0, «3-bosqich qarorlari»): `all` da ochiq hujjat ustidagi hamma panel native; CI yashil, egasining telefonida jurnal toza |
| 4 | Rasm, matn, JSON, video, arxivlar | Xato va media kartalari native; HEIC ochiladi, juda katta rasm oʻlchovdan keyin; video pleyer `VideoView` dan oʻz boshqaruvimizga oʻtadi (Media3 emas: «4-bosqich qarorlari»); arxiv roʻyxati native, ochish hozirgi dvigatelda | 3 hafta | boshlandi («4-bosqich qarorlari») |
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

Ikkinchi qadamdan oldin hal qilinishi kerak boʻlgan savollar — buzilgan ombor, 1 MB dan katta yozuv, til tanlovi — va almashish tartibi
«2-bosqich qarorlari» boʻlimida.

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
- **Oʻlchamni Bitikning oʻzida ham tanlash mumkin** (3.14.1 dan): Sozlamalar › «Yozuv kattaligi». Baʼzi telefonlar oʻz ekranlarini
  ilovalarga aytganidan koʻproq kattalashtiradi. Tanlanmaguncha hammasi telefondagidek. Tafsiloti: [large-text.md](large-text.md#the-users-own-choice).

Loyiha egasining telefonida sinalgan; emulyatorda Android 15 va Android 7 da ssenariylar oʻtadi. Hali sinalmagani: boshqa
ishlab chiqaruvchilarning oʻz shrift sozlamalari, TalkBack. Native komponentlar veb bilan 100, 130 va 200 % shriftda, 2,625, 3 va
3,25 zichlikda, katta shrift shu zichliklarning har birida ham solishtirilgan: 772 juftlik, REVIEW ham, FAIL ham yoʻq
(`node tests/parity/run.js --large-text --phone`). Yetti juftlik solishtirilmaydi: qoraqalpoqcha «ǵ» ilova shriftida yoʻq. Bittasi
sababi yozilib qabul qilingan (`tests/parity/accepted.json`): 394 dp, 130 % da bildirishnomadagi tagchizigʻining bitta piksel ustuni.
Ilovada ular hali koʻrinmaydi: 2.9 gacha bosh sahifa veb boʻlib turadi.

### 5-bosqich: PDF boʻyicha qaror

Jetpack PDF (`androidx.pdf`) 2026-yil avgustda 1.0.0-beta01 ga yetdi. Uning oʻqish va chizish qismi Android 9 (API 28) gacha
qoʻllab-quvvatlanadi, ayrim imkoniyatlari esa yangiroq tizimni talab qiladi; Bitik Android 7 (API 24) dan boshlab ishlaydi.
Compose bilan ishlatish uchun compileSdk 37 kerak (hozir 37.1).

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
| compileSdk / targetSdk | 37.1 / 36 | 2.4 gacha ikkalasi ham 36 edi. Compose yangi Android bilan kompilyatsiya qilishni talab qiladi; ilova oʻzini qanday tutishini esa targetSdk belgilaydi |
| minSdk | 24 | Android 7: qoʻllab-quvvatlanadigan telefonlar doirasi oʻzgarmadi |

- **Versiya bitta joyda.** `version.properties` ni `build.sh` ham, Gradle ham oʻqiydi: veb qismidagi va paketdagi
  versiya bir-biridan farq qilmaydi.
- **R8 oʻz kodimizga tegmaydi.** `-dontobfuscate`: manba kodi ochiq, nomlarni yashirish hech narsani himoya qilmaydi, «Diagnostika» jurnali
  esa haqiqiy sinf nomlari bilan foydali. Optimallashtirish qator raqamlari va fayl nomlarini oʻzgartiradi, xato izini mapping faylisiz oʻqib
  boʻlmay qoladi; shuning uchun 2.4 gacha u umuman oʻchiq edi (`-dontoptimize`), Compose bilan esa faqat kutubxonalar va chizadigan kodga
  yoqildi («2-bosqich qarorlari», APK hajmi).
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
| `:core:data` | Room ombori va veb nusxasini qabul qiluvchi qism | `tests/web/store.test.js`, `tests/web/data-parity.test.js`, emulyatorda `PhoneDatabaseTest` va qurilma ssenariylari (`upgrade.test.js`) |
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

## 2-bosqich qarorlari

Bosh sahifa, Sozlamalar va Diagnostika native boʻladi, maʼlumotning asosiy manbai — native ombor. Quyida qarorlar va sabablari
(`fayl:qator` — 3.12.4 dagi joylar). Telefonsiz tekshirib boʻlmagan narsalar oxirida alohida yozilgan.

### Ombor: buzilish, katta yozuv, til

**Bitta xotiradagi holat, uning ostida ikki fayl.** Ilovaning hamma oynasi bitta jarayonda ishlaydi, shuning uchun `:core:data` hamma yozuvni
bir marta oʻqib, xotirada tutadi. Ekranlar uni `StateFlow` orqali koʻradi, koʻprik esa kutmasdan javob oladi. Har bir oʻzgarish avval
xotiraga, keyin bitta fon oqimida diskka yoziladi (`LibraryStore.kt`, fayllar `StoreFiles.kt`, birlashtirish `Records.kt`, sahifalar bilan gaplashuvi `PageStore.kt`, ilovada `StoreHost.kt`; 3.13.0 dan beri manba shu):

1. `databases/bitik.db` — asosiy fayl. Har bir oʻzgarish bitta tranzaksiya: yozuvning oʻzi va shu kalitning tartib raqami bilan nazorat yigʻindisi.
2. `files/` dagi zaxira nusxa — oʻsha maʼlumot, oʻsha raqamlar va yigʻindilar bilan. Omborga yozilgach, 2 soniya ichida va ilova fonga
   oʻtganda yangilanadi: yangi fayl toʻliq yozilib (`fsync`), keyin eskisining nomini oladi.

**Raqam har bir kalitniki, butun omborniki emas.** Disk toʻlganda katta yozuv (tanlanganlar) oʻtmay, keyingi kichigi (oʻqish joyi) oʻtishi
mumkin (sinovda shunday boʻldi): umumiy raqam bilan eski tanlanganlar «yangi» koʻrinar edi. Har bir kalit boʻyicha yigʻindisi toʻgʻri va
raqami katta nusxa olinadi. Raqam teng, matn har xil boʻlsa, ikki nusxa birlashtiriladi.

Uchinchi nusxa — sahifaning `localStorage` i, u ham har bir kalitning raqamini biladi. U ishonchsizroq: WebView kerak va u diskka kech
yoziladi. Kompyuterdagi Chromiumʼda oʻlchandi: ketma-ket ikkinchi oʻzgarish 45 soniyadan keyin ham diskda yoʻq edi, 75 soniyada bor edi.

Ombor ochilganda tartib shunday: avval eski versiya belgisi (`lastSnapshot` boshqa boʻlsa — koʻchirish qaytadan), keyin yigʻindilar.

| Nima boʻldi | Qanday bilinadi | Nima qilinadi |
|---|---|---|
| Ombor buzilgan | `SQLITE_CORRUPT`, `SQLITE_NOTADB`; `onCorruption` **oʻchirmaydi** | `-wal` va `-shm` bilan birga chetga olinadi; oʻqiladigan yozuvlari va zaxira nusxadan yangisi yoziladi |
| Disk toʻla, oʻqish-yozish yoki ochish xatosi, band | Boshqa SQLite xatolari | **Bu buzilish emas**: fayl joyida qoladi, ilova xotiradan (ochilmagan boʻlsa, zaxira nusxadan) ishlaydi va yozishni takrorlaydi |
| Bitta kalit jimgina buzilgan | Yigʻindi mos emas | Zaxira nusxadagi kalit, unga ombordagi oʻqiladigan yozuvlardan yetishmayotganlari qoʻshiladi |
| Ombor yoʻq yoki boʻsh, zaxira bor | Omborda «manba» belgisi yoʻq | Zaxira nusxa |
| Yozish oʻrtasida oʻldirildi | Tranzaksiya yo toʻliq bor, yo yoʻq; zaxirada eski yoki yangi butun fayl | Raqami kattasi |
| Zaxira nusxa buzilgan | Oʻz yigʻindisi | Ombordan qayta yoziladi |
| `localStorage` dagi raqam ombornikidan katta | Sahifa ochilganda yuboradi | Ustidan yozilmaydi, birlashtiriladi |
| Ikkala fayl ham yoʻq | Ikkalasi ham oʻqilmadi | `localStorage`, birinchi koʻchirishdagi yoʻl bilan |

- **Yigʻindi shart.** Tajriba: ombor nusxasida 400 marta bittadan bit oʻzgartirildi; 203 holatda notoʻgʻri matn xatosiz oʻqildi, `quick_check`
  ulardan faqat bittasini, `integrity_check` 14 tasini topdi. Nol bilan toʻlgan yoki kesilgan sahifalarni SQLite oʻzi sezdi.
- **Room hozir buzilgan faylni oʻchiradi** (`BitikDatabase.kt`; 2.8.5 kodida tekshirildi): `LibraryStore` uni oʻz ishlovchisi bilan ochadi (`keepDamaged`).
  Chetga olingan fayl yangisi yozilib, qayta oʻqilguncha **va zaxira nusxa ham yozilguncha** manba boʻlib qoladi (yozilgani tok oʻchsa hali yoʻqolishi
  mumkin), keyin oʻchiriladi: u hech kimga kerak emas, unda esa fayl nomlari bor. U bitta, `no_backup` da turadi. U Roomʼsiz, oddiy SQL bilan
  oʻqiladi (`PlainFile`), har bir kalit alohida: yigʻindisi toʻgʻri kalit toʻliq hisobga oʻtadi, notoʻgʻrisi faqat yetishmagan yozuvlarni beradi,
  oʻqilmagani zaxira nusxadan keladi. Biror kaliti oʻqilmagan va zaxira nusxada ham yoʻq boʻlsa, fayl bir oy saqlanadi (`bitik.db.aside.kept`, bitta, oxirgisi): unda fayl nomlari bor.
- **Ombor ochilmagan paytda yozilgan zaxira nusxa buni oʻzi aytadi** (birinchi qatori): keyingi safar undagi katta raqam omborning koʻrilmagan
  oxirgi yozuvini bosib ketmaydi, ikkalasi birlashtiriladi.
- **Biror kalitning butun nusxasi qolmasa**, oʻqilgani koʻrsatiladi, lekin belgi olib tashlanadi va sahifadan yana soʻraladi.
- **`user_version` yoki jadval tavsifi buzilsa**, SQLite buni buzilish demaydi (500 tasodifiy bitdan bittasida), Room esa faylni rad etadi. Xatoning
  turiga qarab hal qilinmaydi: Room butun faylda ham xuddi shunday xato beradi (masalan, asosiy oqimda oʻqilsa). Faylning oʻziga Roomʼsiz qaraladi
  (`StoreFiles.isForeign`): `user_version`, Roomʼning belgisi, ustun nomlari. Biri notoʻgʻri boʻlsagina chetga olinadi, yozuvlari butun boʻlgani uchun hammasi undan
  olinadi. `user_version` i biznikidan katta fayl yangiroq ilovaniki boʻlishi mumkin: u ham bir oy saqlanadi.
  Qolgan teshik: hali biror marta yozilmagan kalitning jadvali buzilgan boʻlsa, ombor ochilaveradi, faqat shu kalitni yozish oʻtmaydi: u zaxira nusxada turadi, tozalash esa oʻtkazilmaydi.
- **Keyingi versiya qoʻshgan kalit yoʻqolgan emas, boʻsh**: bir paytlar hamma kaliti bor boʻlgan omborda (`whole` belgisi) uning na matni, na raqami bor.
  Aks holda yangi sozlama qoʻshilgan har bir reliz hammani qaytadan koʻchirishga yuborar edi.
- **Zaxira nusxadagi matnning buzilgan nusxasi hech narsa bermaydi**: yigʻindisi bir xil boʻlsa, u oʻsha matn, undagi «yangi» yozuv esa hech qachon boʻlmagan.
- **Nomaʼlum «boʻsh» degani emas.** Hech bir nusxa oʻqilmasa, «Birinçi faylni oçing» koʻrsatilmaydi va hech narsa oʻchirilmaydi.
- **Tanlanganlarning shaxsiy nusxasi ombordan soʻramasdan oʻchirilmaydi.** `favRemove` roʻyxat bilan bitta qulf ostida tekshiradi: biror tanlangan
  unga ishora qilsa, rad etadi (bosh sahifada «Qaytariş» bosilgan, eski sahifaning taymeri esa hali ishlayotgan boʻlishi mumkin). Olib tashlangani hali diskka yozilmagan boʻlsa ham rad etadi: ilova shu payt oʻldirilsa, tanlangan faylsiz qaytib chiqar edi. Tozalash
  (`FavCopies.kt`: bir haftadan eski ortiqcha nusxa bir oyga `no_backup/fav.old` ga olinadi) tuzatish, koʻchirish yoki yozish xatosi boʻlgan
  ishga tushishda umuman oʻtkazilmaydi.
- **Buzilgan roʻyxatdan ikki narsa qoladi**, koʻchirish ikkalasidan ham yetishmayotgan yozuvlarni oladi: `localStorage` da uning matni
  (`<kalit>.bad`, 512 ming belgigacha), omborda oxirgi butun nusxasi (`web_value` dagi `<kalit>#kept`, uni 3.12 yozgan). Tiklangach ikkalasi
  oʻchiriladi; ungacha ular nomlagan shaxsiy nusxalar joyida qoladi. Uchinchi kalit — `bitik.fav.gone`: olib tashlangan,
  lekin nusxasi hali oʻchirilmagan tanlanganlarning papka raqamlari. U ham koʻchiriladi, aks holda nusxa bir oy chetda turadi; ombor uni
  toʻplam deb biladi: koʻchirishda ikkala tomonniki qoʻshiladi, keyin faqat farq qoʻllanadi.
- **Sahifadagi tushunib boʻlmagan matn ham yoʻqolmaydi**: koʻchirishda u yoki uning `.bad` nusxasi (uzunrogʻi) `web_value` da `<kalit>#unread` nomi bilan bir oy turadi.
- **Tozalashni native tomonning oʻzi hal qiladi**: har jarayonda bir marta, birinchi javobdan 3 soniya keyin; roʻyxatni sahifadan emas, ombordan soʻraydi.

**1 MB dan katta yozuv.** Chegara texnik emas, oʻzimizniki: shu koʻprikdan `favSaveBlob` 50 MB li faylni oʻtkazadi. Unga yetish uchun mingdan
ortiq tanlangan kerak, lekin boshqa ilova bergan juda uzun fayl nomi ham (`register`, `AppFiles.java`) soʻnggi fayllar roʻyxatini butunlay
nusxadan tushirib qoldirar edi (3.12.4 dagi `mirror.js:38`). Qaror: kalit `localStorage` sigʻdiradigan hajmgacha (5 million belgi) qabul qilinadi va qatorlarga
boʻlinadi (sinovda 4900 ta tanlangan, 3,5 million belgi, aynan qaytdi); fayl nomi koʻchirishda ham, yangi yozuvda ham oxirgi 1000 belgigacha
qisqaradi, kengaytma qoladi (`limitedName`); oʻqish joyi va kichik rasm kaliti ham (`nom|hajm`) xuddi shunday qisqaradi, aks holda koʻchishda joy
yoʻqolar edi. Sozlama 1000 belgidan uzun boʻlolmaydi. Sahifa ochilishda bundan uzun matn bersa, undan hech narsa olinmaydi va u oʻz `localStorage` i bilan ishlayveradi. Shunda ham qatorga sigʻmagan matn faqat zaxira nusxada turadi.

**Til.** Tanlov ombordagi `bitik.lang` da turadi; yozuv yoʻq boʻlsa — telefon tili. Androidʼning `lang` sozlamasi tanlov emas (sahifa uni har
ochilganda qayta yozar edi): u Java tomondagi yozuvlar uchun hosila boʻlib qoladi va uni endi native tomon yozadi. Tilni bitta
joy — `Lang.pick` — aniqlaydi va sahifaga tayyor aytadi, shunda native ekran va hujjat oynasi har xil tilda chiqmaydi. Telefon tilini hozircha sahifa
aytadi (`navigator.language`): 3.12.4 ham shunga qarar edi, foydalanuvchi koʻrgan til oʻzgarmasin. Bu farq amalda bor: WebView
sahifaga yozuv turini aytmaydi (Chromium faqat til va davlatni beradi), oʻzbek kirill telefonda sahifa `uz-UZ` eshitadi va ilova hamma versiyada
lotincha ochiladi; `Locale.getDefault()` esa u yerda inglizcha, chunki ilovaning Android resurslarida oʻzbekcha yoʻq. Ikki tomon koʻrgani jurnal qatorida turadi.

### Manba qanday almashadi

**Nusxaga koʻr-koʻrona ishonilmaydi.** 3.12.4 dagi ombor toʻgʻriligini oʻzi bilmaydi: xatolar soni faqat xotirada (`MirrorStore.kt:33`), uzun
kalit unda yoʻq, 3.11.0 dan eski versiyadan yangilaganda esa ombor umuman yoʻq. Shuning uchun **yangilanishdan keyingi birinchi ochilishda
sahifa bir marta kutiladi**: `web/store.js` hamma yozuvni bitta chaqiruvda beradi, ombor uni birlashtirib, bitta
tranzaksiyada qabul qiladi va «manba» belgisini qoʻyadi, birlashgan qiymatlar esa oʻsha chaqiruvning javobi boʻlib qaytadi. Hammasi bitta qulf
ostida: ikki oynaning sahifasi baravar ochilsa ham, ikkinchisi tayyor omborni oladi.

- **Belgi faqat sahifa gapirgandan keyin qoʻyiladi.** `localStorage` oʻqilmasa, sahifa «boʻsh» emas, «oʻqilmadi» deydi va belgi qoʻyilmaydi. WebView papkasi
  yoʻq boʻlsa (yangi oʻrnatilgan), kutilmaydi, lekin belgi ham qoʻyilmaydi: papka nomi hamma telefonda bir xil ekani isbotlanmagan.
- **Bosh sahifa veb ekan, teskarisi: sahifa omborni kutadi, koʻpi bilan 3 soniya va faqat bir marta** (`PageStore`). Rejada 10 soniya edi; oʻzgardi, chunki sahifada
  koʻrsatadigan narsa bor — yangilanishgacha manba boʻlgan `localStorage` ning oʻzi, 10 soniya boʻsh ekran esa undan yomon. Kechiksa, sahifa shu bilan ochiladi, yozganlari farq
  boʻlib boradi, ish navbati bilan tugaydi va sahifaga xabar beriladi. Bir marta kechikkan telefonda keyingi ochilishlar 0,3 soniya kutadi, ombor oʻz vaqtida javob bergunicha.
  Kutish paytida ekranda har bir sovuq ochilishdagi narsa turadi: oynaning foni va panellar. Skript `<head>` da, birinchi chizishdan oldin kutadi, shuning uchun boʻsh
  yoki eski roʻyxat bir lahza ham chizilmaydi. Omborni oʻqish esa WebView yaratilishidan oldin boshlanadi (`StoreHost.start`).
- **3.14.0 da native bosh sahifa sahifani kutganda** (oldingi relizlarni oʻtkazib yuborganlar): koʻpi bilan 10 soniya, bir marta; sarlavha va tugmalar koʻrinadi, roʻyxatlar oʻrni
  boʻsh turadi. Sahifa kelmasa, roʻyxatlar ombordagi nusxadan chiqadi, keyingi ochilishlar kutmaydi, koʻchirish sahifa gapirganda oʻtadi.
- Belgi qoʻyilguncha bosh sahifada qilingan ish (olib tashlangan va qayta nomlangan yozuvlar) alohida saqlanadi va birlashtirishdan keyin ham kuchda
  qoladi; bu vaqtda shaxsiy nusxa oʻchirilmaydi.

**Birlashtirish qoidalari** `:core:rules` da (`Merge.kt`), tasodifiy ketma-ketliklar bilan sinalgan:

| Qachon | Qoida |
|---|---|
| Koʻchirishda, ikki nusxa (`migrate`) | Har bir yozuv alohida: bir tomonda bori qoladi, ikkalasida bori — yangisi. Nom, sozlama va tartib oxirgi yozuvi yangiroq tomondan, teng boʻlsa — sahifadan; nomsizdan nomlisi ustun. Eng yomoni — endigina olib tashlangani qaytib chiqadi |
| Keyin, har bir yozishda, uch matn (`withChange`) | Sahifa oʻqigan eski matnini ham yuboradi, faqat **farq** qoʻllanadi. Olib tashlangani olib tashlanganicha qoladi, nomi oʻzgargani uni qaytarmaydi; faqat qayta ochilgan yoki qayta tanlangani (vaqti boshqa) qaytadi. Eski matn oʻqilmasa, faqat qoʻshilganlar olinadi |
| Ikkalasida | Bir kundan ortiq kelajakdagi vaqt eng eski hisoblanadi: bir marta notoʻgʻri yurgan soat yillab yutib turmaydi. Roʻyxat 40 yoki 150 da kesilgani olib tashlash emas. Bir xil oʻzgarish ikkinchi marta hech narsani oʻzgartirmaydi |

**Almashgandan keyin yoʻnalish teskari: sahifa ombor javobidan oʻqiydi.** `store.js` ochilishda qiymatlarni oladi va shu kalitlar uchun `getItem` ga oʻzi javob
beradi; koʻrish oynasi va muharrir kodi oʻzgarmaydi. `localStorage` ga ham yozadi, lekin undan hech kim oʻqimaydi. Unga yozib, undan oʻqish
yetarli emas: muharrir qoralamasi joyni toʻldirganda sahifa 3 ta tanlangandan 1 tasini koʻrdi (sinovda), `getItem` bilan — uchalasini.

- Ombor hali tayyor boʻlmasa, javob shuni aytadi: sahifa `localStorage` bilan ishlaydi, yozuvlari farq boʻlib boradi. Kechikkan ish tugagach sahifaga yana bir marta aytiladi:
  u tugamasdan soʻrab, javobsiz qolgan boʻlishi mumkin. Ombor tayyor boʻlgandan keyin bunday xabar yoʻq, aks holda juda sekin telefon toʻxtovsiz soʻrar edi.
- Sahifaga faqat butun yozuvlar beriladi (`uri` si bor obyektlar roʻyxati). Manzili yoʻq yozuvni ochib boʻlmaydi: u koʻchirishda olinmaydi. Oʻqilmaydigan yangi matn rad etiladi. Yangi maydon qoʻshiladi, eskisi oʻzgarmaydi.
- Native oʻzgarish haqidagi xabarda faqat **kalit** boradi, qiymatni sahifa oʻzi soʻraydi: navbatda turib qolgan eski qiymat yangisining ustidan yozilmaydi.
  Sahifa ichida u `storage` hodisasi boʻladi (`index.html`, `theme.js`, `thumbs.js` uni eshitadi); til uchun `I18N.setLang` kerak.
- **`localStorage` ga avval matn, keyin raqam yoziladi, raqam faqat matn sigʻsa.** Raqam yonida matnning yigʻindisi turadi (`bitik.store`): matnga mos kelmagan raqam hisobga olinmaydi, yaʼni ikkalasi bitta yozuvdek. Eski matn yonida yangi raqam tursa,
  olib tashlanganlar qaytib chiqadi (sinovda ikkitasi qaytdi); `localStorage` toʻlganda aynan shunday boʻladi.
- **`change()` ning `null` javobi «rad etildi» degani**, «olib tashlandi» emas: sahifa oʻz matnini saqlab qoladi.
- **Ombor asosiy oqimda oʻqilmaydi** (Room rad etadi): `change`, `mayPrune`, `removeCopy` va birinchi koʻrsatish ishchi oqim omborni oʻqib boʻlguncha kutadi (2.9 da ham).
  Aks holda bir lahza eski roʻyxat koʻrinadi va shu ochilishda tozalash oʻtmaydi.
- **`register()` nomni oʻzi qisqartiradi** (`limitedName`). Roʻyxat qisqa nomni, oʻqish joyi uzunini eslab qolsa, bosh sahifa qaysi betda toʻxtaganini
  aytolmaydi; yuz minglab belgili nom esa joylar matnini omborga sigʻdirmaydi va tozalash har ochilishda toʻxtaydi.
- **Ombor hali tayyor boʻlmaganda yozilgan matn ham eski raqami bilan yangi yigʻindi oladi** (`pass`, `store.js`): jarayon ombor oʻqilguncha oʻldirilsa, keyingi
  ochilish sahifa koʻproq bilishini koʻradi va birlashtiradi. Raqamsiz matn raqamsiz qoladi.
- **Fayllar ishi (Diagnostika, nusxalarni tozalash) alohida oqimda** (`bitik-files`): shu payt ochilgan sahifa uni kutmaydi, aks holda eski roʻyxat bilan qolar edi.
- Sovuq jarayonda birinchi oʻzgarish kodni yuklagani uchun sekin (bu yerda 50 ms), sahifa esa uni kutadi: birinchi ochilishdan keyin ombor oʻsha kodni bir marta
  bekorga yurgizib qoʻyadi (`rehearse`).
- `licenses.html` da ham `store.js` `theme.js` dan oldin turadi: usiz u eski mavzuni Android sozlamasiga qaytarib yozar edi.
- Ikki omborga yozish reja boʻyicha: shu maʼlumotni koʻrsatadigan oxirgi veb ekran almashtirilgan relizdan keyin yana bitta reliz. Keyin faqat shu kalitlar
  oʻchiriladi: qoralama va xatolar jurnali ham `localStorage` da.

**Zaxiradan tiklash.** Ombor, zaxira nusxa va `localStorage` Android zaxirasiga birga kiradi; kichik rasmlar kirmaydi (`no_backup`), sahifa ularning roʻyxatini boʻshatadi va hujjat ochilganda qayta chizadi. Belgi bor boʻlsa — ombor manba, 3.12.4 da olingan
zaxirada belgi yoʻq — birinchi ochilishdagi yoʻl. **Eski versiyaga qaytish**: Android maʼlumotni saqlab eskisini oʻrnatishga yoʻl qoʻymaydi. Shunda
ham ombor sxemasi 1-versiyada qoladi (yangi faktlar `mirror_info` ga sigʻadi), eski versiya oʻzgartirgan `lastSnapshot` esa birinchi boʻlib tekshiriladi.

### Bitta oynada bosh sahifa va WebView

`MainActivity` qoladi (`singleTask`, manifestdagi tartib oʻzgarmaydi), lekin `ComponentActivity` dan meros oladi: Compose shuni talab qiladi. Uning ildizida
WebView va ustida `ComposeView`; chetki boʻshliqlarni ikkalasi hozirgi bitta joydan oladi. `OpenActivity` da native bosh sahifa yoʻq: u
hozirgidek darhol hujjatni ochadi.

| Holat | Qaror |
|---|---|
| Belgidan ochilish | Bosh sahifa birinchi chiqadi. WebView undan keyin, ilova boʻsh turganda yaratiladi, hujjat hozirgidan sekin ochilmasligi uchun. Xotirasi kam telefonda (`isLowRamDevice`) — faqat kerak boʻlganda |
| Fonga oʻtganda | Tizim xotira soʻraganda (`TRIM_MEMORY_BACKGROUND`) WebView faqat sahifaning oʻzi «bosh sahifa kerak» degan va undan keyin hech narsa boshlanmagan boʻlsa yoʻq qilinadi. `shown` boʻshligi yetarli belgi emas: u muharrirda, litsenziyalarda va tokensiz faylda ham boʻsh. Muharrir ochiq, fayl ochilayotgan, tiklanayotgan, tanlanayotgan, saqlanayotgan yoki tanlanganlarga qoʻshilayotgan boʻlsa — hech qachon |
| Fayl ochish | Manzil native tomonda, fon oqimida tekshiriladi va token oladi. WebView ga faqat `WebHost` tegadi, navbat ham uning ichida: WebView hali yoʻq yoki sahifa tayyor boʻlmasa, fayl kutadi va «Oçilmoqda…» koʻrinadi, Back ham yiqitmaydi |
| Hujjat yopilganda | Sahifa oʻz bosh sahifasini emas, «bosh sahifa kerak» deb aytadi. Umumiy qoida: hujjatsiz `index.html` = native bosh sahifa. Muharrirdan qaytish ham shunga tushadi |
| Back | Bitta egasi bor: `MainActivity.handleBack` (pastda). Native: oyna → til menyusi → qidiruv → Sozlamalar → ilova fonga |
| Burish, tungi rejim, shrift | Oyna qayta yaratilmaydi. Android 7 shrift oʻzgarganini aytmasligi mumkin, shuning uchun `syncText` tekshiradigan joylarda Composeʼga ham yangi sozlama beriladi |
| Jarayon oʻldirilgan | Hujjat ochiq boʻlgan boʻlsa — bosh sahifa koʻrinmasdan hujjat tiklanadi (hozirgi `ST_URI`, qayta-qayta yiqilishdan himoya bilan). Aks holda bosh sahifaning boshi: qidiruv va Sozlamalar hozir ham tiklanmaydi |
| Fayl tanlash oynasi | Hozirgi `REQ_OPEN` yoʻli; hujjat yopilganda oʻsha papkaga qaytish ham qoladi |
| Arxiv | Oddiy hujjat kabi ochiladi, ichida yurish sahifada qoladi |
| Chizuvchi jarayon oʻlganda | Oyna qayta yaratilmaydi, WebView almashtiriladi. Eski sahifaga kechikkan javob yangisiga tushmaydi: javob oʻz WebViewʼiga bogʻlanadi, raqamida esa sahifaning tasodifiy belgisi bor (hozir har bir sahifada `cb1`, `cb2`…). Hujjat ochiq boʻlmagan boʻlsa, «oçib bölmadi» yozuvi chiqmaydi (hozir chiqadi) |
| Bildirishnoma | Hujjatda tanlangan olib tashlanib, 5 soniya ichida bosh sahifaga qaytilsa, «Qaytariş» native bildirishnomaga oʻtadi; sahifaning taymeri nusxani oʻchira olmaydi (`favRemove`, yuqorida) |
| Litsenziyalar, maxfiylik havolasi | Litsenziyalar veb sahifa boʻlib qoladi va Back Sozlamalarga qaytaradi; havola hozirgi tasdiqlash oynasini ochadi |
| Kichik rasmlar | Rasmni hozirgidek sahifa chizadi. Kimning rasmi turishi mumkinligini (tanlanganlar va soʻnggi suratlar) endi native tomon ham tekshiradi: roʻyxatdan chiqarilganda sahifa boʻlmasligi mumkin |

**WebView oyna tirik turganda almashtirilsa** (2.4 va 2.9; hozir oyna qayta yaratiladi, shuning uchun bu shart emas), bitta «sahifa yoʻq boʻldi» joyi eski sahifadan
qolganini tozalaydi: `pickCallback`, `restoring`, `restoringEditor` va diskdagi `busy` belgisi, `shown`, `onEditor`, `textTold`, `textAsked`; javobsiz `ask` lar `null` oladi.
`Bridge.setOpenDoc` va `textSizes` esa soʻragan sahifa hozirgisi ekanini tekshiradi: eski sahifaning kechikkan chaqiruvi yangisining holatini buzmasin.

**Qaysi biri oldinda** — bitta joyda, `Front.kt` da hal qilinadi (`HOME`, `OPENING`, `PAGE`). Unda Android yoʻq, shuning uchun sahifa kech javob bergan, oʻlgan yoki
ikki marta gapirgan tartiblar oddiy sinovda koʻriladi (`FrontTest`, 3000 ta tasodifiy ketma-ketlik ham). Qoida: sahifada soʻralgan narsa turgan boʻlsa — u, aks holda native bosh sahifa.
- WebView native bosh sahifaning ostida `VISIBLE` turadi, bosh sahifa uni toʻliq yopadi; barmoq, klaviatura va ekran oʻquvchi unga yetmaydi (`WebRoom`). Avval
  `INVISIBLE` edi: bunday WebView hech narsani oldindan chizmaydi.
- Orqadagi sahifa birinchi hujjatga oldindan tayyorlanadi (`bitikWarmUp`): veb bosh sahifa oʻz-oʻzidan shriftlarni yuklab, biror narsa chizib qoʻyar edi, native ostidagi
  sahifa esa boʻsh va birinchi PDF ~1 soniya kech ochilardi. Sahifa tayyor boʻlgach, bosh sahifaga oxirgi tegishdan 1 soniya oʻtgan boʻlsa (`WarmUp.kt`), bir marta boʻsh varaq chiziladi, roʻyxatlarda PDF boʻlsa, pdf.js va bitta
  ishchi oqim tayyor turadi (har hujjatga yangisi). Foydalanuvchi fayli oʻqilmaydi. Xotirasi kam telefonda va Android
  xotira yetishmayotganini aytganidan keyin bu qilinmaydi, tayyor ishchi oqim ham yopiladi (`TRIM_MEMORY_BACKGROUND` bunga kirmaydi: u ilovadan chiqilganda doim keladi).
- Hujjat soʻralganda native sahifa WebView chizib boʻlgach olinadi (`postVisualStateCallback`, koʻpi bilan 700 ms): orada boʻsh kadr yoʻq. 400 ms dan uzoq ochilsa, «Oçilmoqda…» chiqadi.
- Sahifaning oʻz bosh sahifasi yoʻq, u faqat `documentIsShown()` va `homeIsWanted(…)` deydi. Kechikib ochilgan hujjatni `bitikHome()` yopadi;
  sahifani olib qoʻyish mumkinligini uning oʻzi aytadi (`bitikIdle()`).

**Back ning egasi bitta.** Android 13 dan `OnBackInvokedDispatcher` dagi `Back33`, undan oldin `onBackPressed()`; ikkalasi ham `handleBack` ga boradi, native sahifa oʻz javobini
`NativeHome.back()` orqali beradi. `ComponentActivity` ning oʻz dispetcheriga (`BackHandler`, `OnBackPressedCallback`) **hech kim yozilmaydi**: Android 7–12 da uni hech kim soʻramaydi,
13 dan esa u bizniki bilan yonma-yon turadi va qaysi biri oldin yozilgani natijani hal qiladi. `StartTest.nobodyElseTakesBack` buni bizning sinflarda ushlaydi. Compose ning
oynalari (dialog, menyu) alohida oyna: Back avval ularga boradi.

**Yoqish.** Native bosh sahifa hammada yoqilgan va endi yagona («Eski bosh sahifaga qaytish»).

Foydalanuvchi uchun boshqa hech narsa oʻzgarmaydi: tartib, yozuvlar, bosib turish, qidiruv, saralash, vazifalar roʻyxatidagi koʻrinish.

### Eski bosh sahifaga qaytish

**Bu endi yoʻq**: 3.14 da veb bosh sahifa yana bir versiya paketda turgan edi, keyin olib tashlandi («3-bosqich qarorlari», «Eski bosh sahifa qachon ketadi»). Tarix uchun: Diagnostikadagi
«Eski boş sahifa» tugmasi uni qaytarardi (`home.old`), native bosh sahifa ochilishda xato bilan yopilsa, ilova uning oʻzi eskisiga oʻtardi (`home.failed`). Ikkala bosh sahifa bitta ombordan oʻqirdi,
shuning uchun qaytganda ham, eskisi ketganda ham maʼlumot joyida qoladi. Bu belgilar oʻchirib tashlanadi (`HomeWatch.forgetTheOldOne`): eskisini tanlagan odam ham nativeʼni koʻradi.

Hozir native bosh sahifa ishlamasa:

- **Ochilayotganda ilova xato bilan yopilsa** (birinchi 10 soniya, undan biror narsa ochilguncha yoki ilovadan chiqilguncha), jurnalda `the native home page failed as it came up` qatori qoladi (`HomeWatch.kt`).
  Boshqa hech narsa qilinmaydi: ilova oʻzini qayta ochmaydi, belgini keyingi bosish yana shu bosh sahifani oʻsha roʻyxatlar bilan ochadi. Xato har safar takrorlansa, ilovaga ikonkasidan kirib boʻlmaydi, Diagnostikaga ham.
  Boshqa ilovadan ochilgan fayl esa ishlayveradi: `OpenActivity` da bosh sahifa yoʻq.
- **Yaratilayotganda xato ushlansa** (`PhoneHome.open`), sababi jurnalga yoziladi, xabar chiqadi va ekran yopiladi.
- **WebView yoʻq boʻlsa** (Android uni yangilayotganda yoki oʻchirib qoʻyilganda) bosh sahifa turaveradi, fayl bosilganda sababi aytiladi, keyingi bosishda yana urinib koʻriladi.
  Boshqa ilovadan kelgan faylda sababi aytiladi va oʻsha ilovaga qaytiladi.

### Modullar

| Modul | Nima | Sinov |
|---|---|---|
| `:core:rules` (oddiy Kotlin) | Fayl turlari, roʻyxat tartibi va kunlar, qidiruv, «betda qolgansiz» qatori, hajm, nomlar, chegaralar (40, 150, 80), qaysi rasm turishi mumkin, birlashtirish qoidalari | Sahifaning oʻzi hosil qilgan `tests/fixtures/rules.tsv` (`tests/web/rules.test.js` sahifani, `FixtureTest` Kotlinʼni ushlaydi); birlashtirish — tasodifiy ketma-ketliklar bilan |
| `:core:data` | Xotiradagi holat, ombor, zaxira nusxa, tuzatish, koʻchirish | JVMʼda haqiqiy SQLite; Androidʼning oʻz SQLiteʼi — emulyatorda (`PhoneDatabaseTest`, API 24 va 35) |
| `:feature:home` (yangi, Compose) | `HomeScreen`, `SettingsScreen`, `DiagnosticsDialog`; `HomeModel` bitta `StateFlow<AppState>` beradi (ikkala ekran va bildirishnoma), ekranlar undan boshqa narsani bilmaydi. Bildirishnoma ikkala ekranning ustida (`AppToasts`); roʻyxatlar qaysi qidiruv uchun tuzilganini oʻzi aytadi (`HomeLists.query`); yangi roʻyxat holatga `HomeState.with` orqali kiradi; ikki marta bosishni kim toʻxtatishi `HomeEvent` da yozilgan | Birlik sinovlari; bosilgandagi javob — `gallery` ning `behaviour` qismi; butun ekran `tests/parity` da |
| `:app` | `MainActivity` (qaysi ekran koʻrinadi), `WebHost`, `Bridge`, `AppFiles` (fayl tokenlari) — bitta 1400 qatorli sinfdan ajratildi | Qurilma ssenariylari |

**Diagnostika.** Sahifaning xatolar jurnali `localStorage` da, sahifasiz uni oʻqib boʻlmaydi: `errlog.js` har yozganda nusxasini native tomonga
beradi, u hajmini cheklab va qaytadan tozalab (`Journal.scrub`) saqlaydi. «Maʼlumotlar nusxasi mos» qatori endi ombor bilan zaxira nusxani solishtiradi (yozuvi oʻzgarmadi).

**`HomeModel`** Androidning `ViewModel` idan yasalmagan: oyna burilganda qayta yaratilmaydi, jarayon oʻlsa bosh sahifa boshidan ochiladi, demak saqlaydigan narsa yoʻq.
Qoidalari Android sinflariga bogʻlanmagan, iOS da ham shu mantiq kerak boʻladi.
- Ekranda doim ombordagi holat turadi: amal omborga boradi, natija ombordan qaytadi. Ombor rad etsa, vebdagi soʻzlar chiqadi; faylni roʻyxatdan
  olib tashlash va sozlamalar uchun vebda ham soʻz yoʻq — yozuv yoki tugma joyida qoladi.
- `HomeHost` ni `:app` dagi `PhoneHome` amalga oshiradi (`MainActivity` uni `NativeHome` interfeysi orqali biladi: Compose faqat bosh sahifa yaratilganda yuklanadi). Bir bosishdan keyin ikki soniya yoki `inFront()` gacha boshqa bosish qabul qilinmaydi. Fayl 20 soniyada ochilmasa, kutish toʻxtaydi va xabar chiqadi.
- Sahifa gapirmasidan oldin native tomonda tanlangan sozlama saqlanadi: sahifa keyin eskisini aytsa ham (`BeforeTheMove.settings`), masalan oʻchirilgan rasmlar oʻchiq qoladi.
- Kichik rasmlar: faqat koʻrinib turganlari oʻqiladi, koʻzdan ketganlaridan 7 MB gacha xotirada qoladi.
- **Til oynasi** (`LanguageScreen`, egasining qarori) — yangi foydalanuvchi koʻradigan birinchi narsa: besh til, telefonniki tanlab qoʻyilgan, bitta tugma. Tugma bosilmaguncha har
  ochilganda chiqadi, keyin hech qachon; Back ilovadan chiqaradi va hech narsani tanlamaydi. Faqat native bosh sahifa oldida chiqadi: boshqa ilovadan ochilgan hujjat
  uni kutmaydi. Ombor oʻqilmasa yoki javobni olmasa, oyna yoʻl toʻsmaydi, keyingi ochilishda yana soʻraladi.
- **Kim yangi** (`Install.kt`): bu qoida bor versiya telefonda birinchi ishga tushganda Bitikdan hech qanday iz boʻlmasa. Ombor va sahifadan oldin, bir marta hal qilinadi va yozib
  qoʻyiladi. Izlar: WebView papkasi, ombor, sozlamalar fayli, shaxsiy nusxalar — bittasi boʻlsa ham yangi emas; bilib boʻlmasa ham yangi emas. Yangi oʻrnatilgan ilova oʻzbek
  kirill telefonda kirillcha ochiladi (`Lang.phone`), yangilanganda esa til oʻzgarmaydi (lotincha). Belgi zaxiraga tushadi, shuning uchun tiklanganda til oʻzgarmaydi;
  «til hali soʻralmagan» belgisi (`no_backup/ask.language`) tushmaydi, tiklangan ilova oynani koʻrsatmaydi. Belgida oʻrnatilgan versiya raqami turadi: yangilangandan keyin
  oyna chiqmaydi, oldin javob berilmagan boʻlsa ham. Javob til diskka yozilgandan keyingina belgilanadi.
- Yangi oʻrnatilgan ilovada (`HomeStart.isNew`) sahifa kutilmaydi. Manba hali aniq boʻlmasa va roʻyxat boʻsh boʻlsa, salomlashuv oʻrniga boʻsh joy turadi.

**2.9 da ulangan ishlar.** Hammasi ulandi (`PhoneHome.kt`, `MainActivity`). Roʻyxat qoladi: bittasi keyin buzilsa, hech narsa ogohlantirmaydi:

| Ish | Unutilsa |
|---|---|
| `inFront()` — `onResume` boʻlmaydigan joylarda ham: «Ilovadan çiqasizmi?» ga «yoʻq», hujjat yoki litsenziyalar yopilgani, parol bekor qilingani | Kunlar va mavjud boʻlmagan fayllar yangilanmaydi, ikki soniyagacha bosish qabul qilinmaydi |
| `open()` hujjat yopilishi mumkin boʻlgunicha javob beradi va doim tugaydi; bekor qilinsa, keyin hech narsa ochmaydi | Bosishlar 20 soniyagacha oʻlik; fayl foydalanuvchi boshqa ish boshlaganda ochiladi |
| Til tanlangach `I18n.setLang` chaqiriladi: hozir buni faqat sahifaning yoʻli (`StoreHost.set`) qiladi | Ilovaning oʻz oynalari eski tilda qoladi |
| Mavzu tanlangach Androidning `theme` sozlamasi yoziladi va panellar boʻyaladi: oʻzgarish tashqaridan kelsa, `theme.js` `tellNative()` ni chaqirmaydi | Keyingi ochilish eski ranglarda boshlanadi |
| `onDestroy` da `scope` bekor qilinadi (`locale` `configChanges` da yoʻq: telefon tili oʻzgarsa, yangi activity yaraladi) | Bitta ombor ustida ikkita model |
| `work` — haqiqatan bitta oqim | Oʻzgarishlar tartibi buziladi |
| `lang`, `theme` va `pageWasLate` eslab qolinadi | Boshqa til bir lahza koʻrinadi; har ochilishda 10 soniya kutish |
| Ombor manba boʻlmaguncha birinchi ochilishda sahifa kam xotirali telefonda ham yaratiladi (`isLowRamDevice`) | Koʻchirish hech qachon boʻlmaydi, nusxalar oʻchirilmaydi, salomlashuv chiqmaydi |
| `isNew` = `StoreHost.install(…)?.isFirstStart`: `Install` WebView va ombordan oldin hal qiladi | Fayli bor odamga salomlashuv yoki 10 soniya boʻsh sahifa |
| Til oynasi: `HomeStart.asksLanguage` = `install.asks`; `HomeStart.lang` va `HomeHost.phoneLanguage()` `StoreHost.phoneLanguage` dan; `HomeHost.languageIsChosen()` = `install.answered()` | Oyna chiqmaydi, har safar chiqadi yoki boshqa tilni tanlab turadi |
| `AppState.language` bor paytda ikkala ekran oʻrniga `LanguageScreen` chiziladi (`AppToasts` ichida); boshqa ilovadan kelgan hujjat uning ustida ochiladi; `back()` `false` desa, ilovadan chiqiladi | Oynasiz boʻsh sahifa; hujjat oynani kutib qoladi |
| Sana, vaqt, mintaqa va til oʻzgarganda `phoneChanged()` | Kechagi fayllar «Bugun» ostida |
| `removedInDocument`: `left` hech kim oʻzgartirmaydigan soatdan (`elapsedRealtime`), sahifaning oʻz bildirishnomasi yashiriladi | Muddati uzun yoki ikkita «Qaytariş» |
| `deleteCopy` — `StoreHost.removeCopy` orqali; ilovadan chiqilganda `flush()` | Ekran oqimida disk ishi; oxirgi soniyalar yoʻqoladi |
| Bitta `HomePlace` sahifa olib qoʻyilganda ham saqlanadi | Hujjatdan qaytganda sahifa boshiga sakraydi |

**Bogʻliqliklar.** Bitta yangi qator: `androidx.activity` — Compose uni baribir olib keladi, biz versiyasini aniq yozamiz (`ComponentActivity`). Navigatsiya, DI va rasm yuklash kutubxonalari kerak emas: uchta ekran va 80 KB gacha fayllar.

`:app` ga Compose kompilyatori ulanmagan: `ComposeView` ni toʻldiradigan funksiya `:feature:home` da (`HomeView`). Kompilyator ulansa, `:app` ning har bir
sinfiga Compose nomi yoziladi va «Compose kerak boʻlguncha yuklanmaydi» degan sinov (`StartTest`) maʼnosini yoʻqotadi.

**Manifest.** Kutubxonalar qoʻshgan hamma narsa `tools:node="remove"` bilan olib tashlandi, paketda bitta ham yangi komponent yoki ruxsat yoʻq:
`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, tashqariga ochiq `ProfileInstallReceiver`, `androidx.window` yozuvlari, `appComponentFactory` va
`InitializationProvider`. Oxirgisi dastlab profil oʻrnatish uchun qoldirilmoqchi edi; u har bir ochilishda birinchi ekrandan oldin ishlaydi, Compose esa hali
koʻrinmaydi. Play profilni oʻzi oʻrnatadi (`assets/dexopt/`, 1 KB; Compose bilan 4 KB). Fayldan oʻrnatilgan ilovada native bosh sahifaning birinchi
ochilishlari sekin chiqsa, provayder 2.10 da oʻlchab koʻriladi.
Olib tashlangan narsa kerak boʻlib qolsa, `check_package.py` («code found by name») toʻxtatadi: ruxsatni soʻraydigan `ContextCompat.registerReceiver`
(Android 7–12 da xato beradi) yoki `Path` boʻylab yurish (`libandroidx.graphics.path.so`) dex faylida paydo boʻlsa, yigʻish oʻtmaydi.

**APK hajmi.** Tashlab yuboriladigan nusxada haqiqiy komponentlar va ombor bilan oʻlchandi (chegara 8 000 000 bayt):

| Yigʻish | Bayt |
|---|---|
| 3.12.4 | 6 574 573 |
| Compose, R8 hozirgidek (`-dontoptimize`) | 8 938 161 |
| R8 hamma kodni optimallashtiradi | 7 746 227 |
| R8 faqat kutubxonalar, `:core:design` va `:core:i18n` ni | **7 845 299** |

Oxirgisi olindi (`packageScope`): `uz.bitik.muharrir`, `uz.bitik.data` va `uz.bitik.rules` dagi qator raqamlari jurnalda haqiqiy boʻlib qoladi, toʻliq
optimallashtirishda esa ular yoʻqoladi (`-keep` qoidasi ham ularni saqlamaydi: sinab koʻrildi). `check_package.py` raqamlarni manba bilan solishtiradi.

**Jurnaldagi qatorni oʻqish.** `home`, `design`, `i18n` va kutubxonalarning qatorlarida fayl nomi oʻrnida `r8-map-id-…` turadi, raqam ham manbaniki emas. Ularni faqat oʻsha
relizning xaritasi ochadi, u `.aab` ichida. **Shuning uchun har bir chiqarilgan `.aab` saqlanadi** (repozitoriyda emas): yoʻqolsa, oʻsha versiyaning bunday xatosi oʻqilmaydi.

```bash
unzip -p Bitik.aab BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map > xarita.txt
grep pg_map_id xarita.txt                                   # jurnaldagi r8-map-id- dan keyingi son bilan bir xil boʻlishi shart
"$ANDROID_HOME"/cmdline-tools/latest/bin/retrace xarita.txt qatorlar.txt          # jurnaldan koʻchirilgan «at …» qatorlari
```

2.4 da haqiqiy ilovada oʻlchandi:

| Yigʻish | Bayt |
|---|---|
| 3.13.0, Composeʼsiz | 6 627 820 |
| 2.4: native ekranlar ulanmagan, R8 ularni Compose bilan birga olib tashlaydi | **6 652 712** |
| Bosh sahifa va Sozlamalar ulangan (sinov uchun, 2.9 dan keyingi holatga yaqin) | 8 050 091 |
| shu, `libandroidx.graphics.path.so` (36 KB) va AndroidX matnlarining 80 ta ortiqcha tili (60 KB) siz | **7 922 770** |

2.9 da, hammasi haqiqatan ulangach:

| Yigʻish | Bayt |
|---|---|
| Ikkala bosh sahifa, til oynasi bilan | 7 922 842 |
| shu, oʻz sinflarimizdagi Kotlin metadatasisiz (`NoKotlinMetadata`, `app/build.gradle.kts`: uni faqat boshqa kompilyator oʻqiydi) | **7 902 132** |
| 2.10: eskisiga qaytish bilan | **7 910 324** |

Zaxira 90 KB. Veb bosh sahifaning kodi keyin paketdan chiqdi (3-bosqich, «Paket hajmi»).

### Ish tartibi

Har bir qadam ishlaydigan ilova qoldiradi va alohida koʻrib chiqiladi.

| № | Qadam | Nimadan keyin | Nima ushlab turadi |
|---|---|---|---|
| 2.1 | Oʻlchov: ochilish vaqti va xotira CIʼda (`tests/device/start-time.js`); 3.12.4 ustiga yangilash sinovi (ikkalasi bitta vaqtinchalik kalit bilan yigʻiladi); `favPrune` tuzatiladi | — | Brauzer va qurilma sinovlari |
| 2.2 | `:core:rules` (tayyor) | — | Sahifa bilan umumiy javoblar, birlashtirishning tasodifiy sinovlari |
| 2.3 | Ombor manba boʻla oladi (tayyor, `LibraryStore`): xotiradagi holat, har bir kalitning raqami va yigʻindisi, zaxira nusxa, tuzatish, koʻchirish, `favRemove` tekshiruvi (`removeCopy`) | 2.2 | Har bir yozish bosqichida uzilish; buzilgan bitlar; disk toʻla: katta yozuv oʻtmay, kichigi oʻtgan; ombor vaqtincha ochilmagan; uchala faylni chetga olish; begona jadval va versiya; API 24 va 35 |
| 2.5a | `MainActivity` dan `WebHost` (WebView va sahifa navbati, `PageQueue`), `Bridge` va `AppFiles` (fayl tokenlari) ajratildi (tayyor); javob faqat soʻragan sahifaga boradi; koʻrinish va kutubxonalar oʻzgarmadi | 2.1 | Hamma mavjud sinov, `PageQueueTest`; qurilmada: sahifa tayyor boʻlmasdan Back, bosh sahifada va faylda |
| 2.5 | `store.js`: manba almashadi, bosh sahifa hali veb, Compose va R8 oʻzgarishi hali yoʻq (tayyor, qurilma ssenariylari CIʼda birinchi marta oʻtadi) → **3.13.0** | 2.3, 2.5a | `mirror.test.js` oʻrniga `store.test.js`: `localStorage` toʻla (matn sigʻmasa raqam ham yozilmaydi), rad etilgan yozuv, 1200 belgili nom, ikki sahifa baravar ochilgan, eskirgan sahifa birini olib tashlaydi, native boshqasini qayta nomlaydi. Uzun nom va soat oldinga-orqaga — Kotlin tomonda (`LibraryStoreTest`, `:core:rules`), qoidalar oʻsha yerda. Qurilmada (`upgrade.test.js`): 3.12.4 dan va omborsiz (3.11.0 dan eski) maʼlumot bilan yangilash, yozish paytida oʻldirish, `uz-Cyrl`, `bmgr` |
| 2.4 | `ComponentActivity`, Compose (`:app` ham `compileSdk` 37.1 ga oʻtadi), R8 va manifest; koʻrinish oʻzgarmaydi (tayyor) | 2.5 | Hamma mavjud sinov, `check_package.py` («code found by name»), `StartTest`: `:app` da hech narsa Composeʼni nomlamaydi |
| 2.6 | Bosh sahifa ekrani, nom berish va amallar oynasi (sinov holati bilan) — tayyor: `:feature:home` | 2.2 | Butun ekran parity, `LargeTextCheck` |
| 2.7 | Sozlamalar, til menyusi, Diagnostika — tayyor: `:feature:home`; jurnal nusxasi 2.5 da | 2.2, jurnal uchun 2.5 | Shu; Diagnostika matni — `tests/fixtures/diag.tsv` |
| 2.8 | `HomeModel` va amallar: ochish, qoʻshish, nom, olib tashlash va qaytarish, tekshirish, rasmlar; yangi foydalanuvchiga til oynasi — tayyor: `:feature:home` | 2.3, 2.6 | Birlik sinovlari, model haqiqiy ombor ustida (`LibraryHomeStoreTest`); oynaning rasmlari va `LanguageBehaves` (vebda bunday oyna yoʻq) |
| 2.9 | Hammasi `MainActivity` da birlashadi, «sahifa yoʻq boʻldi» joyi bilan; standart holatda oʻchirilgan edi (tayyor) | 2.4, 2.7, 2.8 | `FrontTest`, `StartTest`, `tests/web/nativehome.test.js`; emulyatorda `native.test.js` (API 35): til oynasi, Sozlamalar, hujjat, burish, jarayon oʻlimi, chizuvchi jarayon oʻlimi, hujjatda olib tashlab bosh sahifada qaytarish, muharrirda matn bilan fonga oʻtish, sahifa tayyor boʻlmasdan fayl va Back; `oldest.test.js` (API 24): Back, menyu, oyna, shrift |
| 2.10 | Native bosh sahifa yoqildi, eskisiga qaytish; jarayon oʻlimi, API 24 da native ekranlar (tayyor, qurilma ssenariylari CIʼda oʻtadi) | 2.9 | `HomeLookTest`; `native.test.js`: eskisiga va qaytadan yangisiga, eskisidan boshlagan odamdan til soʻralmasligi, ochilishda yopilish (`am crash`), sekin javob beradigan ilova fayli; `upgrade.test.js`: 3.12.5 dan, 3.13.0 dan (manba allaqachon ombor) va omborsiz (3.11.0 dan eski) maʼlumotdan toʻgʻridan-toʻgʻri nativeʼga, tanlangan til va mavzu bilan; `smoke.test.js` va `oldest.test.js`: endi native bosh sahifa bilan, eskisi uchun alohida ssenariylar |
| 2.11 | Oʻlchovlar solishtiriladi, telefonda sinov → **3.14.0** | 2.10 | Quyidagi sonlar |

Parallel: 2.1, 2.2; keyin 2.3, 2.5a, 2.6; keyin 2.5, 2.7, 2.8; 2.4 — 3.13.0 dan keyin. `MainActivity` ga tegadigan qadamlar (2.1, 2.5a, 2.5, 2.4, 2.9)
ketma-ket. Manba va koʻrinish ataylab ikki relizga boʻlingan: maʼlumotga oid xato bosh sahifa oʻzgarmasdan turib bilinadi. Shu sababli 3.13.0 da
R8 ham Roomʼni optimallashtirmaydi.

**Oʻlchanadi:** 40 soʻnggi fayl va 10 tanlangan bilan 10 ta sovuq ochilishning medianasi (bosh sahifa toʻliq chizilguncha), bosh sahifadan bitta
PDFʼni ochish vaqti, bosh sahifada va fonda xotira (ilova va WebView jarayoni birga), APK hajmi. Shart: bosh sahifa oldingidan tez, hujjat ochish
sekinlashmagan. WebView qachon yaratilishi shu sonlarga qarab oʻzgarishi mumkin. Ochilish vaqti Diagnostikada ham koʻrinadi (faqat son):
egasining telefonidagi natija shundan olinadi.

CI emulyatorida (API 35, 2026-12-26), 3.13.0 va shu holat, mediana. Toʻliq uch oʻlchov (`start-time.yml`) hali oldinda:

| Oʻlchov (roʻyxatlar toʻla) | 3.13.0 | Native bosh sahifa |
|---|---|---|
| Bosh sahifa tayyor | 4,9 s | **2,6 s** |
| PDF, bosh sahifa chiqishi bilan bosilsa: ishga tushirishdan | 7,3 s | **6,0 s** |
| shu, bosishdan | **2,0 s** | 2,8 s |
| PDF, 10 soniyadan keyin bosilsa, bosishdan (orqadagi sahifa tayyorlanmasa 2,7 s) | 1,8 s | **1,6 s** |
| Bosh sahifa darrov surilsa, eng uzun kadr | 1,7 s | **0,35 s** |
| shu, birinchi kadrgacha | **0,06 s** | 0,42 s |
| Xotira, bosh sahifada 10 soniyadan keyin (ilova va WebView) | **115 MB** | 125 MB |
| Xotira, fonda, Android soʻraganidan keyin | 113 MB | **76 MB** |

Bosh sahifa 2 soniyadan koʻproq oldin chiqadi, shuning uchun darrov bosgan odam orqadagi sahifa hali yuklanayotganda bosadi: bosgandan keyin koʻproq kutadi, hujjatni esa
baribir oldinroq koʻradi. Tinch turganda protsessor oldingidek: ilova bir daqiqada 20–40 ms ishlaydi.

### Hali isbotlanmagani

| Nima | Qayerda bilinadi |
|---|---|
| Ochilish vaqti va xotiradagi foyda; WebView yaratilishi bosh sahifani qotirib qoʻymasligi | 2.1 va 2.11, CI emulyatori va telefon |
| Android SQLiteʼida buzilgan faylning chetga olinishi va disk toʻlgandagi xatolar shu nomlar bilan kelishi | 2.3, `PhoneDatabaseTest`, API 24 va 35 |
| Telefondagi WebView `localStorage` ni qachon diskka yozishi (fonga oʻtgandan keyin yozilgani mavjud qurilma sinovidan koʻrinadi) | 2.5, oldingi planda oʻldirish ssenariysi |
| Oʻzbek kirill telefonda sahifa va `Lang.pick` bir xil tilni topishi | 2.5, API 35 da `uz-Cyrl`: yangilangan va yangi oʻrnatilgan ilova |
| Android zaxirasidan tiklangach ombor, zaxira nusxa va `localStorage` birga qaytishi | 2.5, emulyatorda `bmgr` bilan (yangi ssenariy) |
| Android 7 emulyatorida koʻchirish (sahifalar u yerda ishlamaydi, `store.js` esa, `getItem` ga javob berishi bilan birga, ishlashi shart; `getItem` DevTools orqali soʻraladi, u boʻlmasa sinov «NOT CHECKED» deydi) | 2.5, `oldest.test.js` |
| WebView papkasi hamma ishlab chiqaruvchida bir xil nomda ekani | Bilib boʻlmaydi: shuning uchun qaror unga tayanmaydi, papka faqat kutmaslik uchun qaraladi |
| WebView yoʻq qilinganda muharrir va boshlangan ishlar yoʻqolmasligi | 2.9, `native.test.js`, API 35 da xotira soʻralgan ssenariy (`am send-trim-memory`) |
| Native bosh sahifa va WebView almashganda miltillash yoʻqligi, klaviatura va chetki boʻshliqlar, haqiqiy telefonda | 2.10 va 2.11, telefon (emulyator sinovlari ekranda nima borligini koʻradi, orada nima chaqnaganini emas) |
| WebView yoʻq telefonda bosh sahifa ishlab turishi, faylni bosganda shuni aytishi, WebView qaytgach ochilishi | 2.11, `native.test.js`, API 35 (`pm disable-user`) |
| Dialog va menyuning haqiqiy oynasi: qorongʻilashishi, oʻlchami, chetki boʻshliqlari, klaviatura (rasmlarda ular ekranning ichida chiziladi); TalkBack ovoz bilan (nomlar emulyator sinovlarida koʻrinadi) | 2.11, telefon |

### Loyiha egasi hal qiladigan savollar (2-bosqich)

1. Ikki reliz: avval 3.13.0 (faqat maʼlumot, koʻrinish oʻzgarmaydi), keyin 3.14.0 (native bosh sahifa). Tavsiya: ha.
2. «Eski boş sahifa» tugmasi Diagnostikada turadi va bir versiyadan keyin olib tashlanadi. Tavsiya: ha. (Olib tashlandi.)
3. APK 8 MB dan oshsa, chegarani 8,5 MB ga koʻtarish. Tavsiya: faqat haqiqiy yigʻish oshsa.

## 3-bosqich qarorlari

Bosqich boshida (2026-12-26) kod boʻyicha tuzildi; ilova kodi hali oʻzgarmagan. Asosiy qoida: **hujjat sahifada qoladi, panellar native**.
Sahifa hujjat haqidagi faktlarni aytadi, native tomon ularni koʻrsatadi va nima bosilganini qaytaradi. Koʻrinish va tartib oʻzgarmaydi.

### Hozir nima bor

Hammasining holati sahifada (`web/index.html`): `cur` (ochiq hujjat), `menuEl`, `dlgEl`, `FIND`, `full`, `ZM`. Native tomonda faqat tizim panellari
(`immersive`, `barTop`, `barBottom`), burilgan ekran, tizimning fayl va ulashish oynalari hamda `shown` (nimani tiklash) bor.

| Qism | Qaysi hujjatda | Native juftligi | Qaror |
|---|---|---|---|
| Yuqori panel: Back, tur, nom, faktlar qatori, ⋮ | hammasida | `ViewerTopBar`, parity bor | native, 3.6 |
| Tahrirlash tugmasi («Tahrirlaş», jadvalda «Saqlaş») | docx, doc, rtf, odt, matn (JSON emas), html, jadval, csv | shu, `ViewerEdit` | native, 3.6 |
| Surat ustidagi ikki tugma, qora fon | rasm; ochilmasa oddiy panelga qaytadi | `ViewerPhotoBar`, parityʼda faqat tugmasi | native, 3.6 |
| ⋮ menyusi | hammasida, qatorlari quyida | `MenuSheet`, `MenuRow`, `MenuMotion` | native, 3.6 |
| Qidiruv paneli: maydon, «3 / 17», oldingi, keyingi, yopish | pdf, Word turlari, slaydlar, jadval, matn, html kodi, visio, xps, arxiv | `FindBar`, parity bor (`SearchField` — bosh sahifaniki, boshqa) | native, 3.6 |
| Sahifa belgisi «7 / 12» | pdf | `PagePill` | native, 3.6 |
| «Sahifaga ötiş», «Fayl haqida» | pdf; hammasida | `PageDialog`, `FactsDialog`, parity bor | native, 3.6 |
| Nom berish (qoʻshish, qayta nomlash) | hammasida | `NameDialog` | native, 3.6 |
| Bildirishnomalar, toʻliq ekranning birinchi izohi ham | hammasida | `BitikToast`, `ToastHost`; arxiv xabarlari uchun `wide`, parity bor | native, 3.6 |
| Savollar. «Saqlanmagan», uch tugmali: yopishda, tahrirni tugatishda, ustidan boshqa fayl ochilganda. «Formula oxirigaça yozilmagan», **ikki tugmali** (3.14.1 dan) | jadval, csv | `QuestionDialog`, parity bor | native, 3.6: sahifada qolsa, native panel uning ustida yorqin va bosiladigan boʻlib turardi |
| Pastki panel: Çiroyli / Asl, Qatorni öraş, Nusxa; Sahifa / Kod | matn, JSON; html | `TextFoot`, `HtmlFoot`, parity bor | native, 3.7 |
| Varaqlar qatori | ikki va undan koʻp varaqli jadval | `SheetTabs`, parity bor | native, 3.7 |
| Öqiş / Sahifa va Aa | docx; doc da (Word saqlagan HTML ham) faqat Aa | `ReaderPill`, parity bor | native, 3.7 |
| Zoom foizi | sahifa zoomʼi bor hamma hujjat, rasm | yoʻq | **sahifada qoladi**, 5-bosqichgacha |
| Jadval tahriri: ustidagi izoh qatori va katak qatori | jadval, csv | yoʻq | **sahifada qoladi**, 6-bosqich |
| «Oçilmoqda…», parol soʻrovi, ochib boʻlmagan fayl kartasi, media kartasi, arxiv roʻyxati va yoʻli | hujjatning oʻrnida turadi | yoʻq | **sahifada qoladi**, 4-bosqich |
| Tashqi havola savoli, ulashish, boshqa ilova, saqlash joyi | hammasida | allaqachon Androidniki | oʻzgarmaydi |

Sahifada qoladiganlarning sababi bitta: ular barmoq yoki hujjat bilan bitta kadrda oʻzgaradi (zoom foizi chimchilashning har kadrida, katak qatori
tanlangan katak bilan), yoki hujjatning oʻrnida turadi. Ularni koʻchirish foydalanuvchiga hech narsa bermaydi, xabarni esa koʻpaytiradi. Parol ham shunday: u bugun oyna emas, hujjat oʻrnidagi karta,
yonida menyu (ulashish, boshqa ilova) ishlab turadi; 4-bosqichda ochish ekrani bilan birga koʻchadi.

Oʻzgarmaydigan mayda tartiblar: jadvalni tahrirlash boshlanganda toʻliq ekran oʻchadi; ochilmagan docx da ham «Tahrirlaş» qoladi; telefon papkasidan tanlangan fayl yopilsa, oʻsha papkaga qaytiladi.

**Menyu qatorlari**, tartibi hamma joyda bir xil. Oxirgi ustun bosilganda ishni kim qilishini aytadi:

| Qator | Qachon | Kim bajaradi |
|---|---|---|
| Hujjatdan qidiriş | qidiriladigan matn bor (yuqorida) | native panel, sahifa qidiradi |
| Sahifaga ötiş, qiymati «7 / 12» | pdf | native oyna, sahifa oʻtadi |
| Çapga buriş (menyu ochiq qoladi) | pdf, rasm | sahifa |
| Ekranni yotqiziş (kalit) | docx | native; shu `d` bilan tugaydi, arxivga qaytganda ham |
| Tungi öqiş (kalit) | tungi mavzuda, oq sahifali hujjatda (pdf, Word turlari) | native sozlamani yozadi, sahifa bugungidek ombordan eshitadi |
| Tanlanganlarga qöşiş / olib taşlaş; Nomini özgartiriş | tokeni yoki `blob` i bor fayl; tanlangan boʻlsa | native oyna, roʻyxatni sahifa yozadi |
| Ulaşiş, Boşqa ilovada oçiş | native tomon shu `d` bilan saqlagan fayl boʻlsa (arxiv ichidagi faylda yoʻq) | native, oʻsha fayl bilan |
| Qurilmaga saqlaş | arxivdan chiqarilgan fayl | sahifa (baytlar unda) |
| Tahrirlaş, Jadvalni tahrirlaş | tahrirlanadigan turlar | sahifa |
| Fayl haqida | doim | native oyna, faktlar sahifadan |

Tanlanganlarni bu bosqichda ham sahifa yozadi: arxivdagi faylning baytlari va muqova chizadigan `thumbs.js` unda.

**`MainActivity` va `OpenActivity` farqi** hozir uchta: `OpenActivity` da hujjat yopilsa, ekran yopiladi (`finishView`); koʻrsatadigan fayl boʻlmasa, sababi aytiladi va
ekran yopiladi; «Qaytariş» bosh sahifaga oʻtmaydi. Panellar va menyu bir xil. Bu bosqichda panellar faqat `MainActivity` da native (pastda).

### Kim hal qiladi

| Native tomon | Sahifa |
|---|---|
| Panel, menyu, oyna, bildirishnoma koʻrinishi va ochiq-yopiqligi | Qaysi hujjat ochiq, u nimani qila oladi |
| Qidiruv ochiqmi, soʻz nima | Topish, sanash, belgilash, oʻsha joyga olib borish |
| Toʻliq ekran, yotqizilgan ekran, tizim panellari | Boʻsh joyga tegish shu ekanini bilish (ikki marta tegish, surish, havola emas) |
| Back tartibi, hujjatgacha | Arxiv papkasidan chiqish, hujjatni yopish |
| Qator bosilganda qaysi ish | Burish, zoom, oʻqish joyi, varaq, oʻqish koʻrinishi, saqlash |

Holat uch joyda, birinchisida Android ham, Compose ham yoʻq:

- `:core:rules`, `viewer/` — **oddiy Kotlin**, tayyor (3.2): `Facts.kt` (faktlar, chegaralari bilan), `Command.kt` (sahifaga buyruqlar), `Viewer.kt` (holat: xabar yoki bosish kiradi, yangi holat va buyruq chiqadi), `Json.kt` (oʻz oʻquvchisi:
  Androidniki juda chuqur matnda stekni toʻldiradi). `Front` kabi, vaqt ham tashqaridan beriladi. Sahifa va iOS bilan kelishuv — `tests/fixtures/viewer.tsv`: chegaralar, `id` lar, har hujjat turining faktlari, har buyruqning matni va qadamma-qadam
  hikoyalar; sahifa quruvchisiga keragi shu faylning boshida.
- `:feature:viewer` (yangi modul) — ekran: `ViewerTop` (panel, qidiruv), `ViewerBottom` (belgi, bildirishnoma, oynalar). Holatni chizadi va bosilganini toʻgʻridan-toʻgʻri `Viewer` ga aytadi; `:feature:home` ga bogʻlanmaydi. `ViewerPanels`
  ularni `:app` ga ikkita `View` qilib beradi (`parts` da faqat pastkisi), balandliklarini `BarRoom` aytadi. Menyuning har bir qatori `stay`: aks holda `MenuSheet` menyuni oldinroq yopib, holatda bosiladigan qator qolmasdi; qachon yopilishini `Viewer` hal qiladi.
- `:app`, `PhoneViewer.kt` — koʻprik, `PageQueue`, `share`, `openWith`, ekranni burish. `NativeHome` kabi `NativeViewer` interfeysi orqasida; `StartTest` dagi roʻyxatga shu bitta sinf qoʻshiladi.

### Xabarlar

Hujjatga tegishli har birida `d` bor (`Long`): sahifa har ochgan hujjatiga beradigan, faqat oʻsadigan son. Arxivdan qaytish ham yangi `d`. Sanoq soatning millisekundidan boshlanadi: sahifa qayta yuklansa ham oʻsadi
(`isCurrent` WebView larni ajratadi, bitta WebView ichidagi ikki yuklanishni emas). Hujjatga emas, sahifaga tegishli ikki buyruqda `d` tekshirilmaydi: `room` va `undo`.

**Sahifadan** (`Bridge`, har biri `check_package.py` da bitta qator):

| Usul | Shakli | Qachon |
|---|---|---|
| `viewerFacts(d, json)` | pastda; **hammasi, har safar toʻliq** | Yangi `d` ning birinchisi darrov, `documentIsShown` dan oldin, kadr kutmasdan (ilova koʻrinmay turganda kadr kelmaydi); keyingilari oʻzgarganda, bir kadrda koʻpi bilan bir marta |
| `viewerPage(d, no, moving)` | son, son, mantiqiy | Sahifa raqami almashganda; `moving` — belgi koʻrinsin. Qaytarilgan joy sahifalar soni maʼlum boʻlmasdan oldin ham kelishi mumkin: raqam saqlanadi, son kelganda chegaralanadi |
| `viewerFound(d, seq, state, at, all)` | `state`: `busy`, `done`, `more` (100 000 dan koʻp) | Qidiruv javobi («skanerlangan, matn yöq» — oddiy bildirishnoma); `seq` — savolning soni. Bitta `seq` ga bir necha javob keladi: varaq yoki «Asl» almashsa, sahifa oʻzi qayta qidiradi; oxirgisi toʻgʻri |
| `viewerTap(d)` | son | Hujjatning boʻsh joyiga bir marta tegilganda |
| `viewerKey(d, key)` | `find`, `escape`, `menu`, `page` | Klaviatura sahifada turganda Ctrl+F, Escape; `OpenActivity` da vebning ⋮ tugmasi va belgisi |
| `viewerSay(no, key, vars, action, ms, wide)` | oʻz raqami, lugʻat kaliti, `{nom: qiymat}`, `""` yoki `"undo"`, son, mantiqiy | Sahifaning **har bir** bildirishnomasi, hujjat ochiq boʻlmaganda ham. `d` si yoʻq: yangi hujjat uni yopmaydi; hujjat yopilsa yoki sahifa yangidan boshlansa tugaydi, `all` da hujjat yoʻq paytda kelgani esa koʻrsatilmaydi: aks holda keyingi hujjat ustida chiqardi (qolgan «Qaytariş» ni bosh sahifa oladi, aks holda ikkita boʻlardi). `wide` — butun kenglikda (arxiv xatolari) |

`viewerFacts` ichida:

| Maydon | Shakli |
|---|---|
| `look` | `"bar"` yoki `"photo"` |
| `token` | shu ekranga berilgan faylning tokeni, boʻlmasa `""` (pastda) |
| `full` | sahifa hozir toʻliq ekrandami: arxiv ichida fayldan faylga oʻtganda saqlanadi, tahrir boshlanganda oʻzi oʻchadi |
| `tag`, `fam`, `name`, `title` | matnlar: tur yozuvi, rang oilasi, fayl nomi, tanlanganga berilgan nom |
| `meta` | `[[lugʻat kaliti, {n}]…]`; hamma tilda bir xil boʻlagi (`PDF`, `UTF-8`, `4000 × 3000`) — oddiy matn. Lugʻatda yoʻq kalit tashlanadi |
| `edit` | `""`, `"open"`, `"cells"`, `"save"` |
| `rows`, `on` | menyuga ruxsat etilgan qatorlar (`find`, `rot`, `land`, `night`, `fav`, `name`, `save`) va yoqilganlari (`night`, `fav`). Qolganini native tomon oʻzi biladi: `page` — `pages` dan, `edit` — `edit` dan, `share` va `with` — saqlangan fayldan, `info` doim bor |
| `pages` | sahifalar soni, boʻlmasa 0 |
| `foot` | `null`, `{seg: [[id, yoqilgan]…]}` yoki `{tabs: [nom…], at}` |
| `read` | `null` yoki `{mode, size, modes, busy, preview}`; `preview` — barmoqlar chimchilayotgandagi, hali qoʻllanmagan oʻlcham, boʻlmasa 0 |
| `ask` | `null` yoki `{no, q, of}`; `no` — savolning raqami. `q: "unsaved"`, `of`: `"close"`, `"edit"` yoki `"open"` (saqlanmagan jadval ustidan boshqa fayl ochilmoqda: javobgacha ochiq hujjat — jadval, `d` ham oʻsha). `q: "formula"`, `of: ""`: katakda formula oxirigacha yozilmagan. Kutilayotgan saqlash tugasa yoki `bitikHome()` ishlasa (Back sahifadan tezroq boʻlganda), sahifa savolni oʻzi qaytarib oladi |

`documentIsShown`, `homeIsWanted`, `setBars` hozirgidek qoladi. `setOpenDoc` ham: u tiklash uchun va, 3.14.1 dan, `OpenActivity` ga joʻnatilgan fayllarning qaysi biri koʻrinib turganini aytadi (`SentFiles`). Menyudagi ishlar unga qaramaydi.

**Sahifaga** bitta funksiya: `window.bitikViewer(d, what, value)`; `d` hozirgi hujjat boʻlmasa, hech narsa qilmaydi va `false` qaytaradi (`room` va `undo` dan tashqari).

| `what` | `value` | Nima qiladi |
|---|---|---|
| `room` | `{top, find, foot, read}`, CSS pikselida | Panellar egallaydigan joy (pastda). Sahifaniki, `d` siz: har bir sahifa tayyor boʻlganda (chizuvchi jarayon oʻlimidan keyin ham) va balandlik oʻzgarganda. `read` — katta shriftda oʻqish tugmalarining 56 px dan ortigʻi: hujjat oxiriga shuncha joy qoʻshiladi |
| `full` | `true` / `false` | Joyni yigʻadi yoki qaytaradi, oʻqilayotgan joyni saqlab |
| `find`, `step`, `findEnd` | `{seq, text}`; `1` yoki `-1`; — | `find` boʻsh qatorni ochadi (`text` boʻsh boʻlsa ham) va qidiradi; `step` yuradi; `findEnd` belgilarni oladi va qatorni yopadi. Soʻz keyingi hujjat uchun native tomonda qoladi, bugungidek |
| `night` | `true` / `false` | «Tungi öqiş», faqat roʻyxatlar hali native omborga koʻchmagan boʻlsa (`moved` yoʻq: ombor javob bermagan yoki ochilmaydi). Unda sozlamani sahifa saqlaydi va ombordagi oʻzgarish unga aytilmaydi, shuning uchun menyudagi tugma hech narsa qilmasdi. `parts` da ham bor |
| `page` | son | Oʻtadi |
| `row` | `rot`, `save`, `edit`, `unfav`; `parts` da `find` ham | Menyu qatori yoki tahrirlash tugmasi |
| `name` | `{as: "add" / "rename", text}` | Nom berish oynasining javobi. `rename` da yozuv allaqachon olib tashlangan boʻlsa (boshqa ekranda), hech narsa qoʻshilmaydi |
| `foot`, `tab`, `read` | id; son; `{mode}` yoki `{step}` | Pastki panel va oʻqish koʻrinishi |
| `zoom` | `1`, `-1`, `0` | Klaviatura panelda turganda + − 0 |
| `answer` | `{no, value}`; «saqlanmagan» ga `save`, `drop`, `keep`; formulaga `edit`, `drop`, `keep` | Savolning javobi, oʻsha savolning raqami bilan; savolda yoʻq javob yuborilmaydi. Back, tashqariga tegish va «Bekor qiliş» — `keep`. `edit` («Tahrirlaş») — `keep`, lekin katak klaviaturani qaytarib oladi. Formulaga `drop` dan keyin «saqlanmagan» savoli kelishi mumkin, keyingi raqam bilan |
| `undo` | bildirishnoma raqami | «Qaytariş»; ochiq hujjat almashgan boʻlsa ham ishlaydi |
| `leave` | — | Paneldagi «Orqaga»: arxivda papkadan chiqadi yoki hujjatni yopadi |
| `facts` | — | «Fayl haqida»: `[[yozuv, qiymat]…]` qaytaradi, tayyor matn. Til almashsa, qayta soʻraladi |

Qoidalar:

- **Toʻliq holat, farq emas.** Yoʻqolgan yoki takrorlangan xabar zarar qilmaydi; native tomonda faqat oxirgisi navbatda turadi, shuning uchun sahifa koʻp gapirsa ham ekran oqimi toʻlmaydi. Matnni koʻprikning oʻz oqimi oʻqiydi (`ViewerFacts.read`, `saidOf`), ekran oqimiga tayyor faktlar keladi.
- **Fayl panel bilan birga keladi.** `token` faktlar ichida. Native tomon shu faktlarni qabul qilayotganda token aynan shu ekranga berilganini tekshiradi va faylni `d` bilan birga saqlaydi. Alohida xabar boʻlsa,
  hujjat almashayotganda panelda A turib, «Ulaşiş» B ni joʻnatishi mumkin edi. Begona yoki boʻsh tokenda ulashish qatorlari chiqmaydi.
- **Har savolning raqami bor.** Javob oʻsha raqam bilan qaytadi va javob berilgan raqam qayta koʻrsatilmaydi: javob yoʻlda turganda kelgan eski faktlar oynani qayta ochmaydi, ikkinchi savol esa birinchisiga oʻxshagani uchun yoʻqolmaydi. Tugma ham oʻzi chizilgan savolning raqamini aytadi (`answer(no, …)`): barmoq bosib turganda savol almashsa, javob yangisiga oʻtmaydi.
- **Sahifa raqami son boʻladi.** Bugun burish (`setRot`) va PDF qidiruvi (`first`) uni `#pgLbl` yozuvidan oʻqiydi; belgi native boʻlgach, ular sonni oʻqiydi.
- **Menyu tayyor holatdan ochiladi**, sahifadan soʻralmaydi: katta hujjat joylashtirilayotganda ham ⋮ darrov ochiladi. Faqat «Fayl haqida» soʻraydi; 1 soniyada javob kelmasa, nom, tur va faktlar qatori bilan ochiladi.
- **Matn emas, kalit.** Sahifa faktlar qatori va bildirishnomani lugʻat kaliti va qiymatlari bilan beradi, native `Words.t` bilan yozadi; til almashsa, soʻramasdan qayta yozadi. Lugʻatda yoʻq bildirishnoma koʻrsatilmaydi,
  jurnalga faqat kod yoziladi (har sahifada bir marta). Sahifa yuboradigan har bir kalit lugʻatda borligini 3.3b ning sinovi tekshiradi; tayyor gap yuborilmaydi: `«{s}» saqlandi` va qiymati.
  Erkin matn faqat: fayl nomi, tanlanganga berilgan nom, varaq nomi, kodlash va oʻlcham.
- **Matn tanlash** haqida xabar yoʻq: uni WebView va Androidning oʻz paneli boshqaradi, native panelga kerak emas.

**Kechikkan va oʻlgan sahifa.** Uch toʻsiq:
1. Xabar kelgan sahifa hozirgisi emas (`isCurrent`) — tashlanadi; ekran oqimiga yetgandan keyin yana tekshiriladi.
2. `d` koʻrsatilayotgandan kichik — tashlanadi. Katta boʻlsa — yangi hujjat: menyu, oyna, qidiruv yopiladi, yotqizilgan ekran qaytadi, sahifa belgisi yangidan boshlanadi. Toʻliq ekran `full` da nima boʻlsa, shu.
3. `Front` `PAGE` da emas — holat saqlanadi, koʻrsatilmaydi. `closed()` holatni boʻshatadi va oxirgi `d` ni eslab qoladi: yopilgan hujjatning kechikkan faktlari tashlanadi.
   **3.6 uchun ikki shart.** `closed()` faqat `homeIsWanted` dan chaqiriladi, ochilish paytida Back bosilganda emas: `bitikHome()` saqlanmagan jadvalni oʻsha `d` bilan qoldiradi, `closed()` dan keyin uning
   keyingi savoli (`of: "open"`) tashlanib, yangi fayl hech qachon ochilmasdi. Faktlar uchun bitta «faqat oxirgisi» joyi boʻlsa, 6-hujjatning faktlari 5-ga atalgan `closed()` dan oʻzib ketib, u bilan yopilishi
   mumkin: faktlar va `closed()` oʻz tartibida qoladi, faqat ketma-ket kelgan faktlar bir-birining oʻrnini oladi.
   `pageGone()` va boshqa sahifa boshlanishi (`pageStarted`) uni ham unutadi: yangi sahifaning sanogʻi kichikroq boʻlishi mumkin (soat orqaga surilgan boʻlsa).

**3.6 da unutilmasin** (3.5 ning reviewʼidan):
- `StartTest`: `uz/bitik/viewer/` `drawn` roʻyxatiga ham, `nobodyElseTakesBack` ga ham qoʻshiladi: aks holda yangi modulni ikkala sinov ham koʻrmaydi.
- `app/build.gradle.kts` dagi `packageScope` ga `"uz.bitik.viewer.**"` qoʻshiladi. Unutilsa, R8 modulni optimallashtirmaydi va buni aytmaydi: paket kattaroq chiqadi, xolos.
- Qurilmada koʻriladi: qidiruv ⋮ dan ochilganda klaviatura chiqadi, yopilganda ketadi; toʻliq ekranda oyna ochilganda tizim panellari chiqib qolmaydi.
- **Vebdan ataylab farq:** toʻliq ekranda Ctrl+F bosilsa, avval toʻliq ekran yopiladi (`full` `false`), keyin qidiruv ochiladi. Vebda qidiruv koʻrinmaydigan joyda ochiladi.

**Bu toʻsiqlar sahifaning oʻzi ikki hujjatni aralashtirsa yordam bermaydi**, 3.14.0 da ham aralashtirardi: sekin oʻqilayotgan fayldan qaytib, darrov PDF ochilsa, birinchi faylning koʻrsatuvchisi 2,5 soniya ichida
davom etib, PDF oʻrniga oʻz matnini chizardi; faktlar qatori ham uniki boʻlardi (html, xlsx, rtf, txt, doc, json da takrorlandi). Sababi: `VIEW.*` `await` dan keyin umumiy `cur` ni olardi. Yangi xabarlarda bu
notoʻgʻri faktlar yangi `d` bilan kelardi. 3.14.1 da tuzatildi (3.3a): har bir koʻrsatuvchi oʻz `me` sini ushlaydi, har bir kutishdan keyin `here(me, …)` hujjat hali ochiqligini tekshiradi (`leaving.test.js`). 3.3b dagi yangi kod ham shu qoidada: faktlar `me` dan olinadi, `cur` dan emas.

`ViewerTest` buni `FrontTest` kabi tasodifiy ketma-ketliklar bilan ushlaydi: eski hujjatning nomi, oynasi yoki buyrugʻi yangisiga hech qachon tegmasin.

### Joylashuv

**WebView hozirgi joyida va oʻlchamida qoladi, native panellar uning ustida turadi, sahifa ular ostida boʻsh joy qoldiradi.** WebView panelning tagidan boshlansa, toʻliq ekranda
uning oʻlchami native tomonda oʻzgarardi: sahifa buni keyinroq biladi, shu orada matn panel balandligicha (57 dp) sakrab turadi. Hozir esa `setFull` joyni yigʻadi va surilishni bitta
qadamda tuzatadi. Shu kod qoladi: yuqori panel, qidiruv va pastki panel oʻrnida bir xil balandlikdagi boʻsh qatorlar turadi. Balandlikni vebning oʻz CSSʼi beradi (parity uni native
panel bilan solishtiradi), native panel oʻlchangach `room` aniqlaydi: faqat farq bir pikseldan katta boʻlsa, aks holda har ochilishda matn sezilar-sezilmas surilardi.

| Holat | Nima boʻladi |
|---|---|
| Ochilish | Panel sahifa bilan birga chiqadi (`whenDrawn`), oldin emas; nom birinchi xabarda keladi |
| Qidiruv ochilishi | Bugungidek: panel qoʻshiladi, hujjat pastga suriladi. Yopilganda qaytadi |
| Toʻliq ekran | Tegish → `viewerTap` → native ruxsat beradi (qidiruv, menyu va oyna ochiq emas: sahifa ikkinchi tegishni 320 ms kutadi va native oynani koʻrmaydi; jadvalda sahifa bugungidek tegishni umuman aytmaydi) → `full` → sahifa javob berganda panellar va tizim panellari birga ketadi. Panel **ketayotganda** sahifaning yangi rasmi tayyor boʻlgach olinadi (`whenDrawn`), **qaytayotganda** darrov qoʻyiladi: ikkala yoʻlda ham ostidagi boʻsh qator koʻrinmaydi. Farq bitta kadr. Tizim panellarini (`setImmersive`) `all` da faqat native tomon boshqaradi, `parts` da bugungidek sahifa. Ular ketganda WebView bugun ham kattalashadi, bu oʻzgarmaydi |
| Klaviatura | Chegaralar hozirgi bitta joydan (`setupEdgeToEdge`): WebView va pastki native qism birga koʻtariladi. Qidiruv maydonida turganda oʻqish tugmalari yashirin (`ViewerState.isTyping`). Shu payt pastki paneldagi tugma bosilsa, klaviatura ketadi: vebda ham fokus bilan birga ketardi |
| Aa paneli | Chimchilaganda sahifa `read.preview` beradi, panel ochilib oʻlchamni koʻrsatadi. Panel tashqarisiga qoʻyilgan har qanday barmoq uni yopadi: `dispatchTouchEvent` da, `viewerTap` ni kutmasdan (`BarRoom.fingerAt`). Panelning oʻziga va «Aa» ga qoʻyilgani yopmaydi: «Aa» ning bosilishi uni oʻzi yopadi |
| Pastki panel | `foot` har hujjatda 0 dan boshlanadi: matn va jadval panelining balandligi har xil, eskisi yangi hujjatni surib yuborardi. Oʻqish tugmalari va sahifa belgisi panel ustida; bildirishnoma, vebdagidek, ekran chetidan 24 dp balandda, panel ustini yopadi. 40 tadan koʻp varaqda faqat yaqin turgan yorliqlar yaratiladi (1000 varaq: birinchi kadr 82 → 15–20 ms, kompyuterda) |
| Surat | Boʻsh joy yoʻq, ikki tugma surat ustida; tizim panellari qora (`setBars`) |
| Yotqizilgan ekran | Panel WebView bilan bir xil chegarada, kesikdan (cutout) tashqarida |
| Katta shrift | Balandlik oʻzgarsa, `room` qayta aytiladi. Shrift oʻzgarganda Composeʼga ham `syncText` aytadi (Android 7). Panellar oʻlchamni telefondan emas, `TextSetting.used` dan oladi: Sozlamalarda «Yozuv kattaligi» tanlangan boʻlishi mumkin (3.14.1 dan). `OpenActivity` da bosh sahifaning modeli yoʻq, u yerda ham qiymatni `syncText` beradi |
| Zoom foizi, jadval qatorlari | Sahifada, ekrandagi oʻrni oʻzgarmaydi |

**Bosh sahifa ostida.** Panellar sahifa bilan birga yaratiladi va bosh sahifa ularni yopib turganda oʻlchanib, chiziladi: aks holda birinchi kadr kechikadi. Shu paytda ular `WebRoom` kabi yopiq: barmoq, klaviatura fokusi
va ekran oʻquvchi oʻtmaydi. Ikkala panel shunday xonada turadi, sahifa bilan birga ochiladi.

Ikkita `ComposeView`: yuqorida panel va qidiruv, pastda belgi, pastki panel va bildirishnoma. Bittasi butun ekranni yopsa, ekran oʻquvchi panel va belgini ketma-ket oʻqirdi; ikkita boʻlganda tartib
bugungidek: **panel → hujjat → belgi**, Tab bilan ham. Bu tartib oʻzi chiqmaydi: Android ustma-ust turganlardan avval hujjatni oʻqiydi. `setAccessibilityTraversalBefore/After` ham yordam bermadi (Compose va WebView oʻz roʻyxatini
oʻzi yozadi), tartibni **umumiy ota koʻrinish** aytadi: uning `addChildrenForAccessibility` i avval `super` ni chaqiradi, keyin faqat tartibini oʻzgartiradi: har bir yozuv qaysi bevosita bolaniki ekaniga qarab. Oʻzi terib chiqsa (sinovdagi `OrderRoom` kabi), yopilgan yoki
«muhim emas» deb belgilangan koʻrinish tushib qolardi yoki ortiqcha chiqardi. Bosh sahifa oldinda turganda ham, ota va bola ikkala tomondan soʻralganda ham sinaladi. Panellarning boʻsh joyiga tegish WebView ga oʻtadi. Menyu va oynalar — Composeʼning oʻz oynalari.

### Sinov nimani koʻrsatdi (3.0)

CI emulyatori (API 35, WebView 124), hech qachon qoʻshilmaydigan `claude/probe-viewer-trial` tarmogʻi, 2026-12-26. Tayyor `ViewerTopBar` va `PagePill` ikkita `ComposeView` da WebView ustiga qoʻyildi.

| Savol | Javob |
|---|---|
| Boʻsh joydan boshlangan tegish, surish, ikki barmoq | Sahifaga toʻliq oʻtadi: toʻliq ekran almashdi, matn surildi, ikkala barmoq yoki bittasi boʻsh joyda boʻlsa ham kattalashdi |
| Bir barmoq belgida, ikkinchisi sahifada | Kattalashmaydi (zoom 1 da qoldi), sahifa bitta barmoq bilan suriladi, belgi esa bosilgan hisoblanadi. Belgi kichik, buni qabul qilamiz; lekin ikkinchi barmoq tushsa, bosish bekor boʻlsin (3.6d) |
| Ekran oʻquvchi | Oʻz holicha: hujjat → panel → belgi, notoʻgʻri. `setAccessibilityTraversalBefore/After` ikki usulda ham hech narsani oʻzgartirmadi. Ota koʻrinishning `addChildrenForAccessibility` i bilan: **panel → hujjat → belgi** |
| Tab | Sahifa → panelning ikki tugmasi → belgi → yana sahifa; ortiqcha toʻxtash yoʻq. 3.7 da tartib toʻgʻrilandi: panel → sahifa → belgi (`BarsRoom.addFocusables`) |
| Native maydon, klaviatura va sahifadagi belgilar | Belgilar qoladi: PDF da ham, Word da ham (502 ta); keyingisiga oʻtish va yozishda davom etish ishlaydi, klaviatura yopilmaydi |
| Panel va sahifa bitta kadrdami | Ochilishda — ha, 8 martadan 8 tasida panelsiz sahifa koʻrinmadi. Toʻliq ekranda farq koʻpi bilan bitta rasm; «Joylashuv» dagi tartib bilan 10 martadan 10 tasida boʻsh qator koʻrinmadi |
| Bosh sahifadan ochish | Sekinlashmadi, **tezlashdi** (pastda) |

| PDF tayyor boʻlguncha, bosilgandan; mediana (oʻrta yarmi), har biri 20 marta | Vebning paneli | Native panellar |
|---|---|---|
| Bosh sahifa chiqishi bilan bosilsa, 1-oʻlchov | 3,20 s (2,96–3,49) | **2,42 s** (2,24–2,78) |
| Oʻsha, 2-oʻlchov | 4,21 s (3,78–4,53) | **2,94 s** (2,61–3,15) |
| 10 soniyadan keyin bosilsa, 1-oʻlchov | 1,85 s (1,79–1,94) | **1,09 s** (1,02–1,19) |
| Oʻsha, 2-oʻlchov | 2,17 s (2,04–2,33) | **1,27 s** (1,23–1,33) |

Sababi qisman aniqlandi. Vebning paneli va belgisi yashirilsa, native panel boʻlmasa ham PDF ning birinchi sahifasi 0,38–0,59 soniyada chiziladi, ular koʻrinib tursa 0,81–1,07 da; native panellar bilan 0,44–0,64 (har biri 6 marta).
Demak vaqtni sahifaning oʻz paneli yoki belgisi oladi; aynan nimasi ekani topilmadi. Bu bugungi ilovada ham bor, telefonda qancha ekani oʻlchanmagan.

### Boshqa ilovadan kelgan fayl (`OpenActivity`)

**Hamma panel, qidiruv ham, vebniki boʻlib qoladi; menyu, oynalar va bildirishnoma native, koʻrinishi birinchi kerak boʻlganda yaratiladi.** Telegramdan ochilgan fayl sekinlashmasligi shart,
Compose esa hujjatdan oldin u yerda vaqt oladi. Bitta sinov paketi toʻrt xil ochildi (CI emulyatori, API 35, sovuq ochilish, PDF tayyor boʻlguncha; mediana va oʻrta yarmi, har biri 24 marta; 2026-12-26):

| Yuqori panel | Fayldan oʻrnatilgandek | `speed-profile` bilan kompilyatsiya qilingan |
|---|---|---|
| Hozirgidek, veb | **4,15 s** (3,97–4,23) | **5,59 s** (5,08–5,79) |
| Compose, WebView dan oldin | 4,80 s (4,59–4,99), **+0,66** | 5,99 s (5,75–6,50), **+0,40** |
| Compose, WebView yaratilgandan keyin | 4,94 s (4,58–5,19), **+0,79** | 6,34 s (5,92–6,58), **+0,76** |
| Oddiy `View` lar | 4,36 s (4,23–4,62), +0,21 | 5,56 s (5,26–6,03), −0,03 |

Ustunlar ikki xil mashinada oʻlchangan, bir-biri bilan solishtirilmaydi. Xotira farqi 4 MB gacha. Sinovda veb panel ham ostida qolgan edi, shuning uchun son biroz oshirilgan boʻlishi mumkin; yoʻnalish ikkala oʻlchovda bir xil.

Panelni WebView yaratilgandan keyinga surish yordam bermadi. Hujjat **chizilgandan keyinga** surish esa — ha (ikkinchi sinov, oʻsha kuni, boshqa mashina; panel vebniki, native menyu qachon yaratiladi):

| Native qismlar | PDF tayyor, 24 martadan | ⋮ bosilgandan menyu toʻxtaguncha, 12 martadan |
|---|---|---|
| Yoʻq, hozirgidek | **5,91 s** (5,60–6,16) | **1,28 s** (1,17–1,43) |
| Hujjat chizilgandan keyin, ilova boʻsh qolganda | 5,60 s (5,32–5,86) | 1,11 s (1,01–1,27) |
| Birinchi bosilganda | 5,82 s (5,62–6,02) | 1,00 s (0,98–1,19) |

Farqlar shovqin atrofida: tezlashdi deyilmaydi, **sekinlashmadi** deyiladi. Qismlar 14–102 ms da yaratiladi, xotira farqi 5 MB gacha.

- **Tavsiya: birinchi bosilganda yaratish.** Hujjatni ochib, oʻqib, yopadigan odam Compose uchun hech narsa toʻlamaydi.
- `nativeViewer()` uch javobdan birini beradi: yoʻq, `parts` (`OpenActivity`), `all` (`MainActivity`). `parts` da ⋮ va belgi bosilganini sahifa aytadi (`viewerKey`: `menu`, `page`); oynani sahifa ochtirishi mumkin, lekin qatorni faqat odam bosadi. Toʻliq ekran
  ham shu yoʻldan yuradi (`viewerTap` → `full`): sahifa native oynani koʻrmaydi. Bu ekranda `Front` yoʻq, uchinchi toʻsiq oʻrnini `isCurrent` va `d` bosadi.
- **Qidiruv `parts` da vebniki.** U oyna emas, panel va hujjat orasidagi qator: native tomon veb panel qayerda tugashini bilmaydi, ekran oʻquvchi uni panel va hujjat orasida oʻqimasdi, Back esa ikki egaga boʻlinardi. Native menyudagi qator `row` `find` ni yuboradi, sahifa oʻzinikini ochadi.
  `room`, `find`, `step`, `findEnd` va `viewerFound` faqat `all` da.
- **Shartlar.** `Viewer` holati sahifa boshlanganidan yashaydi, Composeʼsiz; faqat koʻrinishlar kechroq yaratiladi. Sahifaning har bir `toast()` i `viewerSay` ga boradi. Ochilish paytidagi bildirishnoma (chala arxiv, `sayCut`) hujjat chizilguncha kutadi, uni sahifa ushlab turadi: Compose ochilishni sekinlashtirmasin. Ikki holatda kutmaydi: «Qaytariş» li bildirishnoma (u qaytaradigan nusxa tegishdan bir necha soniya keyin oʻchadi) va native oynadagi tegishning javobi (koʻrinishlar allaqachon bor). `NativeViewer.back()` bu ekranda faqat oynalarni yopadi.
  Veb ⋮ da `aria-expanded` boʻlmaydi: menyu sahifaniki emas.
- **Nima ikki nusxada qoladi**: yuqori panel, belgi, pastki qatorlar, oʻqish tugmalari va qidiruv paneli: ularning koʻrinishini parity ushlaydi, tartibini ikkala ekrandagi bitta ssenariylar toʻplami. Menyu, oynalar va bildirishnoma bitta boʻladi. Ularning vebdagisi bitta versiya zaxira boʻlib turadi
  (pastda, «Native panellar ishlamasa»), keyin ketadi (eski bosh sahifa buning sharti edi, u ketdi). Muharrir oʻzinikini saqlaydi. Hammasini vebda qoldirish har oʻzgarishni 6-bosqichgacha ikki marta yozish degani, Telegramdan ochilgan fayl esa native ishning hech birini koʻrmasdi.
- **Hali oʻlchanmagan**: bu sinovda faqat menyu bor edi. Oynalar va bildirishnoma qoʻshilganda 3.6 da xuddi shunday oʻlchanadi; sekinlashtirsa, oʻsha qism vebda qoladi.
- **Oddiy `View` lar** ikkala ekranda bitta toʻplam berardi, lekin tayyor Compose qismlari tashlanardi: olinmaydi.
- 6-bosqichda veb qism kichrayganda yuqori panel ham qayta oʻlchanadi.

### Back, oʻlim, muharrir

- **Back.** Egasi bitta: `handleBack`. Tartib oʻzgarmaydi: oyna → menyu → qidiruv → toʻliq ekran → arxiv papkasi → hujjat. Birinchi ikkitasi Composeʼning oʻz oynalari; keyingi ikkitasini
  `NativeViewer.back()` yopadi; qolgani sahifadan soʻraladi (`bitikBack`). Tizimning Back i ham, sahifadan kelgan Escape ham shu yoʻldan yuradi. Paneldagi «Orqaga» bugungidek toʻgʻridan-toʻgʻri papka yoki hujjatni yopadi.
- **Jarayon oʻlimi.** Hujjat bugungidek tiklanadi. Menyu, oyna, qidiruv va toʻliq ekran tiklanmaydi (hozir ham).
- **Chizuvchi jarayon oʻlimi.** `pageGone()` da holat boʻshaydi, ochiq oyna yopiladi; keyin hozirgi yoʻl (`MainActivity.rendererGone`).
- **Muharrir va litsenziyalar.** Oʻz panellari qoladi (6-bosqich): `index.html` dan boshqa sahifa boshlanganda native panellar olinadi, qaytganda sahifaning birinchi xabari bilan keladi.
- **Native panellar qachon bor.** Sahifa `nativeViewer()` dan soʻraydi: toʻliq holda faqat `MainActivity` da.
- **Native panellar ishlamasa.** `PhoneViewer` yaratilmasa yoki panellar yaratilishidan birinchi kadri chizilguncha ilova yiqilsa, shu versiyada vebning oʻz panellari ishlaydi. Muddat shu ikki nuqta orasida: hujjatning xatosi panelnikiga
  hisoblanmasin. WebView ning oʻz xatosi ham hisoblanmaydi (`HomeWatch` dagi kabi). Belgi alohida faylda (`ViewerLook`); Diagnostikada bitta qator qoladi. Tugma yoʻq: koʻrinish bir xil, tanlaydigan narsa yoʻq.

**Xavfli kirish.** Hujjat nomi, varaq nomi va faktlar begona matn:

- **Chegarani avval sahifa qoʻyadi, keyin native tomon yana:** nom va berilgan nom 300, varaq nomi 100 belgi, varaqlar 1000 ta, faktlar qatorida 12 boʻlak, «Fayl haqida» da 40 qator, qiymati 300 belgi. Oshgani qirqiladi, rad etilmaydi. Butun
  xabarning chegarasi (1 000 000 belgi) shu boʻlaklar yigʻindisidan katta: oddiy katta jadval unga hech qachon yetmaydi. Sonlar chegaralanadi, notanish `id` tashlanadi.
- **Oʻqib boʻlmagan xabar eski panelni qoldirmaydi.** `d` JSON ning ichida emas, alohida argument: matn kesilgan yoki buzilgan boʻlsa ham maʼlum. `d` yangi, matn oʻqilmasa, holat boʻshaydi: faqat «Orqaga» qoladi, eski nom, menyu va fayl yangi hujjat ustida turmaydi. `d` oʻsha boʻlsa, oxirgi yaxshi faktlar qoladi. Jurnalga faqat kod yoziladi, har hujjatga bir marta.
- Koʻrsatiladigan nomdan boshqaruvchi va yozuv yoʻnalishini almashtiradigan belgilar (U+202A–202E, U+2066–2069, U+200E, U+200F, U+061C) olib tashlanadi: dastur fayli PDF boʻlib koʻrinmasin. Qoida bitta: `shownName` (`:core:rules`). Bosh sahifada ham xuddi shunday, native va veb birga (3.3b bilan, chunki ikkalasini `rules.tsv` solishtiradi): bitta fayl ikki joyda ikki xil koʻrinmasin. Bu bugungidan ataylab farq qiladi; faylning oʻz nomi oʻzgarmaydi.
- **Sahifa native tomonga faqat shu ekranga allaqachon berilgan faylni koʻrsata oladi:** notanish token bilan hech narsa ochilmaydi va joʻnatilmaydi, sahifa menyu qatorini bosolmaydi (`OpenActivity` da menyuni ochtira oladi, xolos). Buzilgan sahifa shu ekranda avval ochilgan
  boshqa faylni koʻrsatishi mumkin, bu bugun ham shunday (`Bridge.share`).
- Buyruqdagi har bir matn `JSONObject.quote` dan oʻtadi. Parol bu xabarlarga umuman kirmaydi: 4-bosqichgacha sahifada qoladi.

### Eski bosh sahifa qachon ketadi

**Ketdi**: loyiha egasi «olib tashla» dedi. 3.14.0 dagi vaʼda bir versiya edi.

- Ketdi: `web/index.html` dagi bosh sahifa, Sozlamalar, Diagnostika va ularning CSSʼi; `HomeLook`, `Bridge.newHome`, `hasNewHome`, `nativeHome`; ikkala tugma va faqat ularga kerak soʻzlar; `languageIsNotAsked`.
- Qoldi: sahifadagi roʻyxatlar, tanlanganlarni yozish, `store.js`, `thumbs.js`: koʻrish oynasi ham ishlatadi. Hujjatsiz `index.html` — boʻsh sahifa, uning ustida doim native bosh sahifa turadi.
- **`OpenActivity` da koʻrsatadigan fayl boʻlmasa** (manzilsiz soʻrov, ilovaning oʻz papkasidagi yoʻl) sababi aytiladi va joʻnatgan ilovaga qaytiladi. Manzil bor, lekin oʻqilmasa, avvalgidek hujjat oynasi sababini aytadi.
- **Etalon.** Bosh sahifa, Sozlamalar va Diagnostikaning parity rasmlari, `rules.tsv` va `diag.tsv` ning shu ekranlarga tegishli qismi va faqat ularda boʻlgan CSS qiymatlari `tests/parity/reference/` dagi muzlatilgan
  sahifadan olinadi (paketga kirmaydi). Koʻrinishni ataylab oʻzgartirish tartibi: [tests/parity/README.md](../tests/parity/README.md), «The reference».
- Xatodan keyin eskisiga oʻtish ham yoʻqoldi: hozir nima boʻlishi — «Eski bosh sahifaga qaytish» da.

### Paket hajmi (3-bosqich)

Chegara 8 000 000, 3.14.1 da 7 922 612: **77 388 bayt** qoladi (3.14.0 da 85 580 edi). Tashlab yuboriladigan yigʻishlarda oʻlchandi (imzosiz paket, asosi 7 901 180):

| Nima | Bayt |
|---|---|
| Faqat `ViewerTopBar` ulansa (Compose allaqachon ichida) | +4 136 |
| Bor hamma qism (panellar, menyu, belgi, oyna) va yetishmayotganlarning qoralamasi | +32 020 |
| Bosqich oxirida, parity darajasidagi qismlar, holat va koʻprik bilan (**taxmin**) | +75 000…95 000 |
| Vebdagi izohlarni paketdan olib tashlash (3.1 da oʻlchandi: APK 7 914 420 → 7 861 172) | −53 248 |
| Eski bosh sahifa ketdi, veb qismi (oʻlchandi: 54 527 bayt matn, zlib bilan siqilgani) | −13 624 |
| **Hammasi birga, imzolangan paket (oʻlchandi)** | **7 971 830**: chegaragacha 28 170 |

Demak zaxira yetmasligi mumkin, eski bosh sahifaning ketishi esa uni toʻldirmaydi (kodining dex dagi ulushi alohida oʻlchanmadi). **Shuning uchun birinchi qadam — izohlar (3.1, bajarildi)**: `web/` dagi izohlar endi paketga tushmaydi. Yigʻishda `tools/blank_comments.py` ularning har bir belgisini
boʻsh joyga almashtiradi: qator ham, ustun ham oʻzgarmaydi (jurnal ikkalasini yozadi). Bosqich oxiridagi paket chegaraga sigʻdi, u koʻtarilmadi. Keyingi bosqich uchun joy oz: egasi kerak boʻlsa koʻtarishga ruxsat bergan.

### Bosqich qadamlari

Raqamlar — ish tartibi.

| № | Qadam | Nimadan keyin | Parallel | Nima ushlab turadi |
|---|---|---|---|---|
| 3.0 | Qurilmada sinab koʻrish: ikkita `ComposeView` WebView ustida, tashlab yuboriladigan tarmoqda (tayyor) | — | hammasi | natijasi «Sinov nimani koʻrsatdi» da |
| 3.1 | Izohlar paketdan chiqadi (`build.sh`, `tools/blank_comments.py`, CSP xeshlaridan oldin; tayyor) | — | hammasi | Ikkala matn haqiqiy JS tahlilchisi bilan oʻqiladi va daraxti bir xil; qator va ustunlar oʻrnida; `check_package.py` shu qadamni oʻzi ham bajaradi; begona fayllarga tegilmaydi |
| 3.2 | `:core:rules`, `viewer/`: xabarlar, chegaralar, holat; yozuv yoʻnalishi belgilari (tayyor) | — | 3.1, 3.4 | `ViewerTest`, tasodifiy ketma-ketliklar; `viewer.tsv` |
| 3.3 | Sahifa: a) ikki hujjat aralashmaydi (tayyor, 3.14.1 da chiqdi); b) (tayyor) `web/viewerbars.js`: faktlar, buyruqlar, boʻsh joy (`viewer.tsv` ning boshida nima kerakligi yozilgan); bosh sahifadagi nomlardan yozuv yoʻnalishi belgilari olinadi; `nativeViewer()` boʻlmasa hech narsa oʻzgarmaydi | a: —; b: a va shu hujjatdagi xabarlar | 3.2, 3.4 | a: har bir hujjat turi uchun brauzer sinovi; b: hozirgi brauzer sinovlari oʻzgarishsiz, yangisi soxta native tomon bilan; sahifa `viewer.tsv` dagi buyruqlarni bajaradi va faktlari shu shaklda; panel ketganda matn joyi |
| 3.4 | Yetishmayotgan qismlar `core/design` da: a) qidiruv paneli; b) «Sahifaga ötiş» va «Fayl haqida»; c) pastki panel va varaqlar; d) oʻqish tugmalari; e) savol, uch yoki ikki tugmali, va keng bildirishnoma (hammasi tayyor) | — | bir-biri bilan ham, har biri oʻz faylida | `tests/parity`: 85, 130, 200 % va besh til |
| 3.5 | `:feature:viewer`: yuqori va pastki qism, oynalar, soʻzlar (yozildi, review qilindi; `behaviour` oʻtdi, butun ekran parity: 30 juftdan 26 tasi oʻtdi; qolgani — `screen-viewer-notext` (3 ta: namunada soʻz belgilangan, vebda yoʻq) va `screen-viewer-find` 130 % da (maydon cheti 1 px)) | 3.2; 3.4a, b, e | 3.3 | Butun ekran parity, `gallery` ning `behaviour` qismi |
| 3.6 | Ulanadi (`PhoneViewer`, `MainActivity`), besh qismda: a) panel va menyu; b) toʻliq ekran; c) qidiruv (ochiq turganda yana Ctrl+F yoki ⋮ dagi qator bosilsa, fokus maydonga qaytadi, soʻz belgilanadi va qayta qidiriladi: `openFind()`, tayyor); d) oynalar (savollar ham; «Tahrirlaş» dan keyin fokus WebViewʼga qaytishi va katakda klaviatura chiqishi qurilmada sinaladi), belgi, bildirishnoma; e) `OpenActivity` da `parts`: menyu, oynalar, bildirishnoma, qidiruvsiz. Oxirgisigacha `nativeViewer()` boʻsh satr qaytaradi (tayyor) | 3.1, 3.3, 3.5 | 3.4c, d | `StartTest`, `InOrderTest`, `ViewerLookTest`; `viewer.test.js`: menyu, qidiruv va klaviatura, toʻliq ekran, burish, Back tartibi, menyu ochiqligida chizuvchi jarayon oʻlimi, ekran oʻquvchi tartibi; `start-time.js` |
| 3.7 | Pastki panel, varaqlar, oʻqish tugmalari (tayyor, qurilma sinovi CIʼda) | 3.6; 3.4c, d | — | `ViewerTest`, `behaviour` (`ViewerLowBarBehaves`, `ViewerReadingBehaves`, `ViewerSheetsBehave`), `screen-viewer-text`, `-html`, `-sheets`, `-reader`; `viewer.test.js`: matn, jadval, oʻqish koʻrinishi va «Aa», muharrirga borib qaytish, Tab tartibi |
| — | Eski bosh sahifa ketadi (tayyor, qurilma sinovi CIʼda) | egasining javobi: «olib tashla» | — | Hamma sinov; `reference.test.js` (etalon muzlagan va paketda yoʻq), `follows.test.js` (tanlangan mavzu, tungi oʻqish va tanlanganlar sahifaga yetishi), `HomeWatchTest`; `native.test.js`: 3.14 da eskisini tanlagan odam, ochilishda yopilish; `check_package.py` yoʻq boʻlgan usullarni ham ushlaydi |

Bir vaqtda uch kishi ishlay oladi: veb (3.1, keyin 3.3b), Kotlin (3.2, keyin 3.5), dizayn (3.4). Umumiy fayllar — `targets.js`, `i18n-dict.js`, `check_package.py`: ularga har kim oʻz qatorini qoʻshadi.
`web/index.html` ga 3.3 va eski bosh sahifa qadami, `MainActivity` ga 3.6, 3.7 va yana shu qadam tegadi: bular ketma-ket.
3.3b dan 3.7 gacha va eski bosh sahifaning ketishi bitta pull requestda, shuning uchun bitta relizda chiqadi: **3.15.0**.
Parol bu bosqichda yoʻq: 4-bosqich.

Eski bosh sahifa ketgani uchun `CLAUDE.md` dagi «bosh sahifa qoidalari ikki joyda» qatori eskirdi: uni loyiha egasi oʻzgartiradi.

**Oʻlchanadi:** PDFʼni bosh sahifadan ochish (`tap`, `later`) va boshqa ilovadan ochish oldingi reliz (hozir 3.14.1) bilan navbatma-navbat, har biri kamida 20 marta: mediana eskisining oʻrta yarmidan chiqmaydi; hujjat ochiq turgandagi xotira; paket hajmi.

**Oʻlchandi (2026-12-29, `start-time.yml`, 3.14.1 bilan 5 aylanma, `d9ce581`):** bosh sahifa va boshqa ilovadan ochilgan PDF — farq oʻlchov shovqini ichida; bosh sahifadan bosilgan PDF tezroq (bosilgandan keyin: darrov
bosilsa 3475 → 2398 ms, 10 soniyadan keyin 1912 → 1314 ms); hujjat bilan xotira 134 → 127 MB; paket 7,92 → 7,97 MB.

### Hali isbotlanmagani (3-bosqich)

| Nima | Qayerda bilinadi |
|---|---|
| TalkBack ning oʻzi shu tartibda yurishi: sinov Android bergan roʻyxatni oʻqidi | telefon |
| Toʻliq ekranga oʻtishda bitta kadrlik farq koʻzga tashlanmasligi | telefon |
| CSS belgilari yoʻq eski WebView da native maydon fokusi bilan matndagi belgilar qolishi (u yerda belgi — matn tanlash) | 3.6c; qolmasa, u yerda qidiruv vebniki boʻladi |
| Androidning matn tanlash paneli native yuqori panel bilan toʻgʻri turishi | telefon |
| API 24 da panellar: emulyatordagi eski WebView sahifani ishlatmaydi, hujjat ochilmaydi | u yerda faqat ilova yiqilmasligi sinaladi (`oldest.test.js`) |
| Bosqich oxiridagi hajm | har bir qadamda `check_package.py` |

### Qurilma sinovi topgani (3-bosqich)

- **Muharrirdan Back.** Bosh sahifadan ochilgan hujjatdan muharrirga oʻtilsa, Back avvalgidek bosh sahifaga olib boradi (`FrontTest`), boshqa ilovadan ochilganda faylga qaytadi. Lekin «Tahrirlaş» native boʻlgach,
  hujjat sahifasiga barmoq tegmasdan muharrirga oʻtiladi, Chromium esa bunday sahifani `canGoBack()`, `goBack()` va `goBackOrForward()` da tashlab oʻtadi: Back undan oldingi sahifaga tushishi mumkin edi. Shuning uchun
  `WebHost.goBack()` buni sahifaning oʻzidan soʻraydi (`history.back()`): u hech narsani tashlab oʻtmaydi. Ikkala yoʻl ham `viewer.test.js` da.
- **Eski xato, 3.15.0 dan keyin tuzatildi: 128 dan oldingi WebView CSS `zoom` ni boshqacha hisoblaydi.** `getBoundingClientRect()` u yerda kattalashtirishgacha boʻlgan oʻlchamni qaytaradi. Word hujjatida koʻrinish almashsa matn
  joyidan sakraydi; oʻqish joyi, qidiruvda topilgan joyga oʻtish va barmoq bilan kattalashtirish ham noaniq. 3.14.1 da ham shunday. Brauzerda `--disable-blink-features=StandardizedBrowserZoom` bilan takrorlanadi
  (`reading`, `position` va `zoom` sinovlaridan 11 tasi yiqilardi). Endi bunday WebView da `getBoundingClientRect` va `getClientRects` ekrandagi joyni aytadi (`index.html` boshida, bitta joyda); yangi WebView da hech narsa almashtirilmaydi.
  Shu sinovlar CI da ikkala hisob bilan yuradi (`npm run test:oldzoom`), oʻlchovning oʻzi `oldzoom.test.js` da.
  Shu yerda yana bir xato topildi, u yangi WebView da ham bor edi: oʻqish koʻrinishida matn kattalashtirilsa, keng jadvaldagi ayrim qidiruv natijalari ekrandan chetda qolardi (`revealSpot`).

### Loyiha egasi hal qiladigan savollar (3-bosqich)

1. Eski bosh sahifa olib tashlansinmi? **Javob: ha, olib tashlandi.**
2. Panellar ikki relizda chiqsinmi: avval yuqori panel, menyu va qidiruv (3.16.0), keyin pastki panel, varaqlar va oʻqish tugmalari (3.17.0)? **Bajarilgani: hammasi bitta pull requestda tayyor boʻldi va 3.15.0 da birga chiqdi.**
3. Telegram va boshqa ilovalardan ochilgan faylda panellar hozirgidek (veb) qolib, menyu va oynalar native boʻlsinmi? Tavsiya: ha. Native yuqori panel u yerda ochilishni emulyatorda 0,4–0,8 soniya sekinlashtiradi, bunday
   boʻlinganda esa sekinlashish oʻlchanmadi. **Narxi:** panellar va qidiruvning ikki nusxasi 6-bosqichgacha turadi, ularga tegishli har oʻzgarish ikki marta yoziladi va sinaladi. Hammasi vebda qolsa, bu narx menyu va oynalarga ham tushardi.

## 4-bosqich qarorlari

2026-12-29 da kod oʻrganildi, oʻlchandi va shu qarorlar yozildi. Telefonda hali hech narsa oʻlchanmagan: «taxmin» deb yozilgani taxmin.

| Mavzu | Qaror | Sababi |
|---|---|---|
| Matn, kod, JSON | **Sahifada qoladi**, 6-bosqichgacha | Belgilash, qidiruv va joy u yerda ishlaydi. Compose ning uzun roʻyxati ekrandan chiqqan qatorlarda belgilashni saqlamaydi |
| «Oçilmoqda…» | **Sahifada qoladi** | Native boʻlsa, hujjat chiqqan kadrning oʻzida yoʻqolishi kerak boʻlardi; foydalanuvchi farqini koʻrmaydi. Bosh sahifadan ochilganda birinchi 0,4 soniyadan keyingisi allaqachon native |
| Parol soʻrovi | **Sahifada qoladi**, 5-bosqichda qayta koʻriladi | Shifrni pdf.js, libarchive va `rarworker.js` ochadi, parol baribir u yerga borishi kerak. Native maydon parolni yana bitta jarayondan va koʻprikdan oʻtkazardi, hech narsani kamaytirmasdi |
| Ochib boʻlmagan fayl kartasi, media kartasi | Native, `all` da | Holat va toʻrtta tugma; ulashish, saqlash va boshqa ilovada ochish allaqachon native |
| Arxiv roʻyxati | Native, `all` da; arxivning oʻzi, daraxti, tartibi va paroli sahifada | Native 100 tadan qator soʻraydi va bosilgan qatorning raqamini qaytaradi: nom ham, yoʻl ham buyruqqa kirmaydi |
| Rasm | HEIC ni Android ochadi (Android 9 dan), koʻrsatadigani esa sahifa («HEIC», pastda); qolgani sahifada | HEIC hozir umuman ochilmaydi, eng aniq foyda shu. 12 MP li rasm sahifada ham toʻliq aniqlikda |
| Juda katta JPEG (16 MP dan) | Oʻlchovdan keyin hal qilinadi | Sahifa 50 MP dan chiziqli aniqlikning 57 % ini saqlaydi; native boʻlaklab chizish xotirani kamaytirishi mumkin (taxmin) |
| SVG, GIF, BMP, ICO, AVIF, WebP, PNG | Sahifada qoladi | SVG — CSP ostida qolishi shart boʻlgan begona kod; qolganlarida foyda koʻrinmaydi |
| Video | Androidning `MediaPlayer` i va oʻz boshqaruvimiz; **Media3 olinmaydi** | Pastdagi oʻlchov |
| `parts` va `""` (Telegram va boshqa ilovalar) | Hozirgidek veb | 3-bosqichdagi sabab: u yerda Compose ochilishni sekinlashtiradi |

### Media3 nega olinmadi

Imzosi vaqtinchalik paketda oʻlchandi (chegara oʻshanda 8 000 000 bayt edi; pleyer bilan haqiqiy paket 8 020 982 boʻldi va chegara 8 500 000 ga koʻtarildi):

| Variant | Bayt | Farq |
|---|---|---|
| Hozir | 7 971 830 | – |
| `MediaPlayer`, `SurfaceView` va Compose boshqaruvi (qoralama) | 7 975 926 | +4 096 |
| ExoPlayer, keraksiz qismlari olib tashlangan, oʻsha boshqaruv bilan | 8 401 910 | +430 080 |
| ExoPlayer va `media3-ui` ning tayyor oynasi | 8 556 540 | +584 710 |

Media3 telefonning oʻz dekoderlaridan foydalanadi, shuning uchun hozir ochilmaydigan videolarning koʻpi u bilan ham ochilmaydi. Haqiqiy foydasi ikkita: MKV/MP4 ichidagi subtitr va `.ts` da surish. Yoʻqotishi: MIDI.
Yana ikki ruxsat (`ACCESS_NETWORK_STATE`, `WAKE_LOCK`) va 17 ta yangi kutubxona qoʻshardi; ruxsatlarni olib tashlash mumkin, lekin usiz ishlashi sinalmagan. Pleyer kichik interfeys ortida yoziladi: keyin kerak boʻlsa,
dvigatel boshqaruvga tegmasdan almashadi.

### Qadamlar (4-bosqich)

Har biri alohida qoʻshiladi va oʻz sinovlari bilan keladi.

| Qadam | Nima | Nimadan keyin | Holati |
|---|---|---|---|
| 4.0 | Oʻrganish va topilgan xatolar, sahifaning oʻzida: 4 MB dan katta kirillcha matn, UTF-16, katta JSON tezligi; arxiv roʻyxati klaviatura va TalkBack bilan; parol maydonining nomi; parolli `.docx` va `.pptx` «buzilgan» deyilmasligi | – | yozildi |
| 4.1 | Avval sinovlar: sintetik video, ovoz va rasm namunalari; qurilmada hozirgi pleyer, arxiv, parol va karta ssenariylari; arxiv roʻyxati va karta uchun `tests/parity` juftliklari | – | namunalar va ssenariylar yozildi (pastda); `tests/parity` juftliklari native qismlar bilan keladi: karta 4.4, roʻyxat 4.5 |
| 4.2 | Pleyer qoidalari (`:core:rules`, `player/`, Androidsiz) va boshqaruvi (`:feature:viewer`, `PlayerPanel`): ijro, ±10 soniya, surish, vaqt, xato; besh til, katta shrift, TalkBack, klaviatura. Vebda asli yoʻq: koʻrinishini `gallery` rasmlari (`PlayerSheet`), ishlashini `PlayerBehaviour`, joylashuvini `CheckPlayer` ushlaydi | – | yozildi |
| 4.3 | Pleyer ulanadi: `PlayerActivity` Kotlinda, oʻz yuzasi, ovoz navbati, quloqchin uzilishi, aniq surish; TypeScript (`.ts`) matn boʻlib ochiladi; toʻxtatilgan ilova qaytganda video oʻzi boshlanmaydi | 4.1, 4.2 | yozildi (pastda), qurilmada hali sinalmagan |
| 4.4 | «Hujjat oʻrnida nima turibdi» degan holat (`viewerFacts`) va native karta | 4.1 | |
| 4.5 | Arxiv qatorlari boʻlaklab, qidiruv maʼlumot ustida; keyin native roʻyxat va yoʻl | 4.4 | |
| 4.6 | HEIC: Android ochadi, sahifaning oʻz rasm oynasi koʻrsatadi (chimchilash, burish, kichik rasm oʻsha yerdan); ochilmasa bugungi karta | 4.1 | yozildi, emulyator va telefonda hali sinalmagan |
| 4.7 | Katta JPEG: 4.1 namunasida xotira va vaqt oʻlchanadi, foyda chiqsagina yoziladi | 4.6 | |
| 4.8 | Ovozli fayllar native pleyerda; video va ovoz toʻxtagan joyidan davom etadi | 4.3 | |

### HEIC (4.6)

Ikki yoʻl bor edi: WebView ustida native koʻrinish yoki rasmni Android ochib, sahifaga oddiy rasm qilib berishi. **Ikkinchisi olindi:** chimchilash, burish, toʻliq ekran, tungi fon va kichik rasm sahifada tayyor, u `all`, `parts` va `""` da
(Telegramdan kelgan faylda ham) birdek ishlaydi, ikkinchi rasm oynasi kerak emas.

- **Yoʻli.** Sahifa rasmni oʻzi oʻqiy olmasa, `/__file/<token>/photo` ni soʻraydi (`AppFiles.servePhoto`). `PhonePhotos` fayl baytlarini oʻqiydi, `HeicDecoder` oʻsha baytlarni ochadi, natija JPEG boʻlib yoziladi, sahifa esa yozilayotgan paytda oʻqiydi: diskka hech narsa yozilmaydi.
  Manzil shakli `Route` da qatʼiy tekshiriladi (hujjat ichidagi `<img>` ham shunday manzil yozishi mumkin); u yerda chiqqan har qanday xato 404 boʻladi, ilovani yopmaydi.
  Yangi koʻprik metodi ham, CSP oʻzgarishi ham yoʻq. Ulashish, saqlash va boshqa ilovada ochish asl fayl bilan ishlaydi.
- **Nom emas, mazmun.** `.jpg` deb nomlangan HEIC ham ochiladi, `.heic` deb nomlangan JPEG esa avvalgidek sahifaning oʻzida. Android dekoderiga faqat boshi HEIC/HEIF boʻlgan fayl boradi. AVIF bormaydi: Android uni 12 dan ochadi, u yerdagi WebView esa oʻzi oʻqiydi, foyda yoʻq.
- **Chegara.** Koʻpi bilan 25 million piksel ochiladi (100 MB): 12 va 24 MP li surat toʻliq, 48 MP dan har ikkinchi piksel (12 MP) qoladi. Bir paytda xotirada turadigan hamma narsaning **yigʻindisi** boʻsh xotiraga sigʻishi shart: fayl baytlari, dekoderdagi butun kadr va ochilgan piksellar ikki marta (tik burishda yoki 10 bitdan 8 bitga oʻtkazishda). Sigʻmasa, kamroq piksel ochiladi; kadrning oʻzi sigʻmasa yoki rasm 220 MP dan katta boʻlsa, karta.
  Fayl koʻpi bilan 55 MB: u ilovaning oʻz xotirasida turadi (baʼzi telefonda hammasi 192 MB), 220 MP ga pikseliga 2 bitdan hisoblangan. Oʻlcham dekoddan oldin, sarlavhadan oʻqiladi.
  Panelda asl oʻlcham yoziladi. Android dekoderining oʻzi baribir butun kadrni bir marta xotiraga oladi, bu bizga bogʻliq emas.
- **JPEG, sifati 95.** HEIC ning odatiy surati ham 8 bitli va rangi yarim aniqlikda; yoʻqotishsiz format 20 MB va bir necha soniya boʻlardi. Rang sRGB: ilova oynasi boshqasini koʻrsatmaydi. Shaffoflikni Android HEIC da bermaydi. 10 bitli surat avval 8 bitga oʻtkaziladi, aks holda Android uni JPEG qilib yozolmaydi.
- **Bir vaqtda bitta**, butun ilovada. Hujjat yopilsa yoki boshqasi ochilsa, navbatdagi qadam boshlanmaydi va xotira darrov qaytadi; Android dekoderining oʻzini toʻxtatib boʻlmaydi. Fayl navbatdan oldin, alohida oqimda oʻqiladi: javob bermaydigan bulut ilovasi boshqa rasmlarni toʻsmaydi. Fayl va navbatga birga 35 soniya, sahifada jami 45 soniya; sahifa 10 soniya oʻqimay qoʻysa ham xotira qaytadi. Osilib qolgan oʻqishlar 8 tadan oshmaydi.
- **Karta qoladi:** Android 7–8, dekoderi yoʻq telefon, buzilgan fayl, arxiv ichidagi HEIC (uning telefonda manzili yoʻq; arxivdan saqlab olinsa, ochiladi). Ketma-ket suratlardan birinchisi koʻrinadi.

**4.1 da nima bor.** `tests/device/places.test.js` bugungi holatni ushlab turadi; native qism kelganda oʻsha ssenariylar oʻzgarmay oʻtishi kerak. Tugmalarni topish bitta
yordamchi funksiyada (`buttons`): 4.3 da u almashdi, ssenariylarning talabi oʻzgarmadi. Bilib qoʻyish kerak:

- Namunalarni `tests/make_media.py` bayt-bayt yozadi: H.264 ning eng sodda koʻrinishi, `video.mp4` (2 daqiqa, 145 KB), `video.ts` (1 daqiqa), `video-kesik.mp4` (indeksi yetib kelmagan), `ovoz.wav` (5 soniya). Toʻliq kadr har 2 soniyada,
  oradagisi «oʻzgarish yoʻq» deydi, shuning uchun aniq surish ham shularda sinaladi. Videoda ovoz yoʻq; ovoz navbati uchun `video-ovoz.mp4` bor (oʻsha video, ichida jimlikdan iborat ovoz yoʻli).
- Pleyer sensorga qarab buriladi (`fullSensor`), emulyator esa qimirlamaydi: ssenariy ekranni `wm fixed-to-user-rotation` bilan buradi.
- Yonboshlab saqlangan rasm (EXIF 6) namunalari oldindan bor: `foto-kichik.jpg` va 27 MP li `foto-burilgan.jpg` sinov paytida chiziladi. 4.7 oʻlchovi shundan boshlanadi.

**4.3 da nima bor.** `PlayerActivity` — faqat oyna (nomi, `exported=false` va `configChanges` oʻzgarmadi); `PhonePlayer` qoidalarni telefon bilan bogʻlaydi, `PhoneEngine` — `MediaPlayer`.

- Fayl yuza bor payt ochiq turadi: ekrandan chiqilganda dekoder qoʻyib yuboriladi, qaytilganda fayl qayta tayyorlanadi va `Player` uni oʻz joyiga olib boradi. Burilishda hech narsa qayta ochilmaydi.
- Aniq surish Android 8 dan (`SEEK_CLOSEST`); 7 da oldingi toʻliq kadrga boradi. Faylda surib boʻlishini ochiq API aytmaydi: javob kelmasa, `Player` toʻrt soniyadan ortiq kutmaydi.
- Media xizmati yiqilsa (`what = 100`), bu faylning aybi emas: fayl ikki martagacha qayta ochiladi, uchinchisida xato koʻrsatiladi.
- Ovoz navbati `onResume` da soʻraladi: Android 15 uni faqat eng ustdagi ilovaga beradi.
- `.ts`/`.mts` ning boshidagi 4 KB oʻqiladi: 188 yoki 192 baytda takrorlanadigan `0x47` boʻlsa yoki u matnga oʻxshamasa — video, aks holda matn (`isCode`, `web/index.html`). Boʻsh yoki oʻqib boʻlmagan fayl avvalgidek pleyerga boradi.
- Rasmni ochadigan dekoder boʻlmasa (4K HEVC, AV1), Android 8 dan boshlab `MediaPlayer` xato emas, 805 raqamli xabar beradi: pleyer buni xato deb oladi va boshqa ilovani taklif qiladi. Faqat ovozi ochilmagan video (804) ovozsiz ijro etiladi. Android 7 bunday xabar bermaydi.
- Boshqa ilovaning faylini kutish ham, `MediaPlayer` ni qoʻyib yuborish ham alohida oqimda (`OffTheScreen.kt`): sekin bulut ilovasi Back va Home ni toʻxtatib qoʻymaydi.
- **Yoʻqotildi: video ichidagi yashirin subtitr (CEA-608/708).** Uni `VideoView` chizardi (telefonning subtitr sozlamasi yoqilgan boʻlsa); `MediaPlayer` ning oʻzi chizmaydi, ochiq API ham bermaydi. Asosan Amerika teleyozuvlarida uchraydi.
- Simsiz (Bluetooth) quloqchin tugmasi Android 8 dan ishlamaydi: u oynaga emas, `MediaSession` ga boradi; eski pleyerda ham shunday edi. Android 7 da u oddiy tugma boʻlib keladi va ishlaydi.
- Oʻzgarmagan: Bitik ikonkasi bosilsa, Bitikning oʻz roʻyxatidan ochilgan pleyer yopiladi (`MainActivity` — `singleTask`), avval ham shunday edi.

### Xavflar (4-bosqich)

- **Paket hajmi.** Bosqich boshida 28 KB joy bor edi, 4.2–4.6 birga undan oshishi mumkin deb kutilgan (pleyer 15–30 KB, HEIC 6–12 KB, taxmin). Egasi chegarani kerak boʻlganda oshirishga ruxsat bergan; faqat haqiqiy paket oshganda oshiriladi. 4.3 dan keyin oʻlchandi: 8 008 694 bayt (+36 864); 4.6 bilan birga 8 020 982, yaʼni 20 982 bayt ortiq. Shundan keyin chegara 8 MB dan 8,5 MB ga koʻtarildi.
- **HEIC ilovaning oʻz jarayonida ochiladi.** Hozir begona rasmni WebView ning ajratilgan jarayoni ochadi, uning dekoderlari Play orqali yangilanadi; Androidniki faqat tizim bilan. Shuning uchun native yoʻl HEIC dan boshqasiga ochilmaydi.
- **Karta va roʻyxatning ikki nusxasi** 6-bosqichgacha turadi (`parts` uchun).
- Pleyerning koʻrinishi yangi, solishtiradigan veb asli yoʻq: egasi koʻrib beradi.

### Loyiha egasi hal qiladigan savollar (4-bosqich)

1. Ovozli fayllar ham native pleyerda ochilsinmi (hozir sahifaning ichida)? Tavsiya: ha, 4.3 dan keyin alohida. **Javob: ha.**
2. Video toʻxtagan joyidan davom etsinmi? Bu yangi imkoniyat, saqlanadigan maʼlumotga tegadi. Tavsiya: ha, oʻqish joylari kabi. **Javob: ha.**
3. HEIC yuqoridagi xavf bilan ochilsinmi? Tavsiya: ha. **Javob: ha.**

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
| Koʻchirishda tanlanganlar yoʻqolishi | Ikkala omborga yozish, native omborning zaxira nusxasi va nazorat yigʻindisi («2-bosqich qarorlari») |
| Jetpack PDF yetarli boʻlmasligi | 5-bosqichdagi sinov; hozirgi PDF dvigateli olib tashlanmaydi |
| APK hajmi oshishi | 3.12.4 da 6,57 MB. Native ekranlar ulanganda 7,92 MB (2.4 da oʻlchangan, «2-bosqich qarorlari»): 8 MB chegaraga 0,08 MB qoladi; 3-bosqich shuning uchun izohlarni paketdan chiqarishdan boshlanadi. Chegara faqat koʻrib chiqilgan qaror bilan koʻtariladi |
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
