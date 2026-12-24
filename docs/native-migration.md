# Native ilovaga oʻtish rejasi

Bu hujjat Bitikni WebView ichidagi veb ilovadan native Kotlin + Jetpack Compose ilovaga oʻtkazish qarorlari va
bosqichlarini qayd etadi. Bosqich tugaganda yoki qaror oʻzgarganda shu fayl ham yangilanadi.

Asosiy shart bitta: **interfeys va undan foydalanish tartibi oʻzgarmaydi.**

## Hozirgi holat va sabab

Interfeysning deyarli hammasi — bosh sahifa, Sozlamalar, koʻrish oynasi, muharrir — bitta WebView ichidagi veb ilova
(`web/index.html`, `editor-src.html` va JS kutubxonalar: pdf.js, docx-preview, SheetJS, pptx-preview, mammoth,
libarchive.js, JSZip). Android qismi — uning atrofidagi yupqa qobiq; faqat video pleyer allaqachon native (`PlayerActivity`).

- Bosh sahifa ham WebView ichida: u veb sahifa yuklangandan keyingina koʻrinadi. Native ekran tezroq ochilishi kutiladi;
  bu 2-bosqichda oʻlchanadi.
- Tanlanganlar, soʻnggi fayllar va oʻqish joylari WebViewʼning `localStorage` ida turadi, native omborda emas.
- Katta rasm, video va PDF uchun Androidʼning oʻz vositalari bor (4- va 5-bosqichlar).

## Uchta qaror

### 1. Qismma-qism, birdaniga emas

Ilova boshidan qayta yozilmaydi: native ekranlar eski ekranlarni birma-bir almashtiradi (strangler usuli).
Har bir bosqich ishlaydigan reliz bilan tugaydi. Almashtirilgan eski ekran yana bitta versiya davomida ilovada
qoladi va muammo chiqsa, unga qaytish mumkin.

### 2. Office va muharrir veb dvigatelda qoladi

Word, Excel, PowerPoint va muharrir hozirgi veb dvigatelda ishlayveradi, lekin u alohida modulga ajratiladi va
ilova bilan tor va qatʼiy tiplangan koʻprik orqali bogʻlanadi. Uning atrofidagi hamma narsa — yuqori panel, menyular,
qidiruv, sahifa belgisi — native boʻladi. Sabablari:

- hujjat koʻrinishi allaqachon tekshirilgan (181 ta brauzer sinovi);
- bepul va internet talab qilmaydi;
- Androidʼda Office hujjatlarini chizadigan mos bepul native kutubxona topilmadi: Apache POI faylni oʻqiydi, lekin
  matnni sahifalarga joylashtirmaydi;
- rejadagi iPhone ilovasi (Swift, alohida repozitoriy) shu dvigatelni WKWebViewʼda ishlatishi mumkin (sinalmagan);
  hujjat ikkala tizimda oʻxshash koʻrinishi kutiladi.

### 3. «Oʻzgarmaydi» degani oʻlchanadi

Bugungi ekranlarning etalon skrinshotlari olinadi: ikki xil ekran eni, yorugʻ va tungi mavzu, besh til, katta shrift.
Har bir native ekran shu etalonlar bilan avtomatik solishtiriladi. Piksel darajasida bir xillik kutilmaydi (pastda,
«Xavflar»da): qabul qilinadigan farq chegarasi 1-bosqichda etalonlar bilan birga belgilanadi.

## Texnik tanlovlar

| Soha | Tanlov |
|---|---|
| Til va interfeys | Kotlin, Jetpack Compose; Activityʼlar hozirgidek qoladi (`MainActivity`, boshqa ilovadan ochilgan fayl uchun `OpenActivity`, `PlayerActivity`) |
| Holat | ViewModel + StateFlow, coroutines |
| Maʼlumotlar | Room — soʻnggi fayllar, tanlanganlar, oʻqish joylari; DataStore — sozlamalar |
| Office va muharrir | Hozirgi veb dvigatel, alohida modulda |
| Yigʻish | Gradle, R8, sha256 yigʻindisi bilan tekshiriladigan bogʻliqliklar |
| Xavfsizlik | Hozirgi shartlar oʻzgarmaydi («Oʻzgarmas xavfsizlik shartlari» boʻlimiga qarang) |

## Bosqichlar

Muddatlar bitta tajribali (senior) dasturchi uchun taxmin, sana emas. Jami 22 hafta, yaʼni zaxirasiz 5 oy; amalda 5–6 oy.

| № | Bosqich | Nima qilinadi | Muddat | Holati |
|---|---|---|---|---|
| 0 | Poydevor | Gradle va Kotlin, ilovaning oʻzi oʻzgarmaydi; CI va imzolash yangi yigʻishda | 1 hafta | bajarildi |
| 1 | Dizayn tizimi va maʼlumotlar | Composeʼda ranglar, shriftlar, tugmalar, pastki oynalar, dialoglar; tarjimalar bitta manbadan; tanlanganlar va tarix native omborga oʻtadi; etalon skrinshotlar va solishtirish vositasi | 3 hafta | rejada |
| 2 | Bosh sahifa, Sozlamalar, Diagnostika | Tokcha, roʻyxat, qidiruv, nom berish oynasi; ochilish vaqti shu bosqichdan oldin va keyin oʻlchanadi | 4 hafta | rejada |
| 3 | Koʻrish oynasining panellari | Yuqori panel, ⋮ menyusi, qidiruv, toʻliq ekran, burish | 3 hafta | rejada |
| 4 | Rasm, matn, JSON, video, arxivlar | Katta rasmlar boʻlaklab chiziladi; video pleyer `VideoView` dan Media3ʼga oʻtadi; arxiv roʻyxati native, ochish hozirgi dvigatelda | 3 hafta | rejada |
| 5 | PDF | Jetpack PDF sinovi va qaror (pastga qarang) | 3 hafta | rejada |
| 6 | Office dvigatelini ajratish | Tor koʻprik; keraksiz boʻlib qolgan veb kod olib tashlanadi | 3 hafta | rejada |
| 7 | Yakunlash va 4.0.0 | Tezlik, TalkBack, planshetlar, Google Play | 2 hafta | rejada |

### 1-bosqich: maʼlumotlarni koʻchirish

Native ombor 1-bosqichda yaratiladi va `localStorage` dagi yozuvlar unga koʻchiriladi. Shundan keyin asosiy manba — native
ombor; hali veb boʻlgan ekranlar (Office koʻrish oynasi ham) maʼlumotni koʻprik orqali oladi. Yozuvlar ikkala omborga ham
yoziladi; bu shu maʼlumotni koʻrsatadigan oxirgi veb ekran almashtirilgan relizdan keyin yana bitta reliz davom etadi.
`localStorage` dagi eski nusxa undan keyin yana ikki reliz saqlanadi va faqat shundan soʻng oʻchiriladi.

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

## Bosqich qachon tugagan hisoblanadi

- brauzer sinovlari oʻtgan (`npm test`);
- qurilma sinovlari emulyatorda oʻtgan (`tests/device/`);
- paket tekshiruvi oʻtgan (`tests/check_package.py`);
- etalon skrinshotlar bilan solishtirish oʻtgan (birinchi native ekran chiqadigan 2-bosqichdan boshlab);
- eng eski Android (API 24 emulyatori) sinovlari oʻtgan (`tests/device/run.sh oldest`): ilova oʻrnatiladi, ishga tushadi va boshqa
  ilovadan fayl qabul qiladi (veb sahifalar u yerdagi eski WebViewʼda ishlamaydi; native ekranlar esa shu yerda sinaladi);
- loyiha egasi buildni haqiqiy telefonda sinab koʻrgan;
- reliz izohida foydalanuvchi nimani sezishi va nimani sezmasligi yozilgan.

## Xavflar

| Xavf | Chora yoki izoh |
|---|---|
| Koʻchirishda tanlanganlar yoʻqolishi | Ikkala omborga yozish va eski omborning zaxira nusxasi (1-bosqich) |
| Jetpack PDF yetarli boʻlmasligi | 5-bosqichdagi sinov; hozirgi PDF dvigateli olib tashlanmaydi |
| APK hajmi oshishi | Hozir 6,3 MB; Compose bilan yana taxminan 2–3 MB kutiladi (oʻlchanmagan). Bu paket tekshiruvidagi 8 MB chegaradan oshishi mumkin: chegara faqat koʻrib chiqilgan qaror bilan koʻtariladi |
| Ekran aynan bir xil chiqmasligi | Piksel darajasida bir xillik kutilmaydi: shrift chizilishi, surish inersiyasi va animatsiyalar WebView va Composeʼda biroz farq qiladi. Qabul qilinadigan farq chegarasi 1-bosqichda etalonlar bilan birga belgilanadi |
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
