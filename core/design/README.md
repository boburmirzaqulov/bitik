# `:core:design` — Bitik koʻrinishi Composeʼda

Veb qismidagi CSS (`web/index.html`; faqat bosh sahifa va Sozlamalarda boʻlgan qoidalar uchun muzlatilgan `tests/parity/reference/index.html`) qiymatlarining Kotlin nusxasi: ranglar, matn uslublari, oʻlchamlar, burchaklar, soyalar,
harakat va mavzu, ikonkalar (`icons/`) hamda shu qiymatlardan yigʻilgan komponentlar (`components/`). Material ishlatilmaydi.

## Komponentlar

Har biri veb ilovadagi aslining nusxasi. Koʻrinadigan qismlari `tests/parity` da veb bilan piksel darajasida solishtirilgan (ikki
ekran eni, yorugʻ va tungi mavzu, kerakli joyda besh til, klaviatura fokusi). Oynaning oʻzi boʻlgan yoki bir nechta qismdan
yigʻilgan komponentlar — `MenuSheet` / `MenuPanel` (butun menyu), `TitledDialog`, `ActionSheet`, `ViewerPhotoBar`, `ToastHost` —
butunligicha solishtirilmagan, faqat ichidagi qismlari (menyu qatori, dialog paneli, amallar paneli, surat ustidagi tugma, toast);
menyudagi qatorlar joylashuvi birlik sinovlari va `gallery` dagi rasm bilan ushlab turiladi. `ActionSheet` va `NameDialog` bosh
sahifa ustida, `LanguageMenu` va `DiagnosticsDialog` Sozlamalar ustida butun ekran boʻlib solishtiriladi (`screen-sheet`, `screen-name`,
`screen-language`, `screen-diagnostics`). Ekranlar — `:feature:home` dagi `HomeScreen` va `SettingsScreen`; ilovaga 2-bosqichda kiradi.

| Guruh | Komponentlar |
|---|---|
| Tugmalar | `PrimaryButton`, `SecondaryButton`, `IconButton` (olti xil), `OpenFileButton`, `NewDocumentButton` |
| Bosh sahifa | `SectionTitle`, `ShelfCaption`, `FavouriteCover`, `FileTile`, `RecentCard`, `RecentRow`, `SearchField` |
| Bosh sahifaning joylashuvi | `HomePane` (sarlavha, qidiruv, roʻyxat, suzuvchi tugmalar), `HomeHeader`, `HomeSearch`, `HomeRow` / `HomeRows`, `CoverStrip`, `CoverRow`, `FloatingButtons`, `NothingFound`, `FirstRun` |
| Koʻrish oynasi | `ViewerTopBar`, `ViewerPhotoBar`, `FindBar`, `TextFoot` / `HtmlFoot` / `SheetTabs` (pastki panel), `ReaderPill` (oʻqish tugmalari), `PagePill`, `MenuSheet` / `MenuPanel`, `MenuRow` |
| Pleyer (vebda yoʻq) | `PlayerButton`, `SeekBar`, `PlayerColors` (har qanday rasm ustida oʻqiladigan ranglar, `PlayerColorsTest`), `playerScrim` |
| Pastki oyna va dialog | `ActionSheet` / `ActionSheetPanel`, `SheetRow`, `TitledDialog` / `DialogPanel`, `DialogButtons`, `NameDialog`, `NameField`, `PageDialog` (sahifaga oʻtish), `FactsDialog` (fayl haqida), `QuestionDialog` (saqlanmagan oʻzgarishlar) |
| Sozlamalar | `SettingsPane`, `SettingsCard`, `SettingsRow`, `SwitchRow`, `SettingsSwitch`, `LanguageMenu` (`MenuAnchor` ostida), uning qatorlari sahifa ichida — `LanguageCard` (vebda yoʻq), `DiagnosticsDialog`, `SmallButton` |
| Bildirishnoma | `BitikToast`, `ToastHost` |

Ekran yoki yangi komponent yozuvchi bilishi kerak boʻlganlar (`WrappingText`, `focusRing` va `PixelRows` — modulning ichki
yordamchilari: yangi komponent shu modulda yoziladi va ulardan foydalanadi):

- **Matn tayyor holda beriladi.** Bu modul tarjimani bilmaydi (`:core:i18n` ga bogʻliq emas): komponentga tayyor satr uzatiladi.
- **Faqat ikonkali tugmada nom shart** (`label`): ikonkaning oʻzi ekran oʻquvchi uchun jim.
- **Bir necha qatorga boʻlinadigan matn — `WrappingText`.** Brauzer qatorni defisdan keyin boʻladi («2026-» / «yil»), Android esa
  boʻlmaydi; `WrappingText` brauzer qoidasini takrorlaydi.
- **Klaviatura fokusi — `Modifier.focusRing(shape, offset)`**, CSSʼdagi `:focus-visible` halqasi (2 dp, butun pikselga kesilgan).
- **52 dp li qatorlar — `PixelRows`.** 52 dp 2,625 zichlikda 136,5 piksel: brauzer avval qoʻshib, keyin yaxlitlaydi, shuning uchun
  qatorlar navbat bilan 136 va 137 piksel chiqadi. Har bir qatorni alohida yaxlitlash roʻyxatni vebdagidan uzunroq qiladi.
- **Avval qoʻshiladi, keyin bir marta yaxlitlanadi — har qanday zichlikda.** Qator, panel va oynalarning har biri bitta joylashuv
  (`Layout`): chetdagi boʻshliq, oraliq, ikonka va chiziq kasri bilan (dp → piksel) qoʻshiladi va har bir joy bir marta yaxlitlanadi.
  `Modifier.padding`, `spacedBy`, `size` har bir uzunlikni alohida yaxlitlaydi: 6 dp 2,625 zichlikda 15,75, 3,25 da 19,5 piksel, va
  bir zichlikda toʻgʻri chiqqan narsa boshqasida bir-ikki pikselga siljiydi (egasining telefoni 3,25). Qoida va yordamchilar
  `WholePixels.kt` boshida: `exactly` (ikonkaning yaxlitlanmagan oʻlchami), `ExactHeight` (qator oʻz balandligini kasri bilan
  `PixelRows` ga aytadi), `SubPixel` (rasm aslida pikselning qaysi qismidan boshlanishi), `RowMiddle`. Yangi qator yozsangiz, shu
  yoʻl bilan yozing; tayyor qatorlar atrofiga `padding` qoʻymang, ularni `Column` ga emas, `PixelRows` ga (`SettingsCard`,
  `RecentCard`, `ActionSheetPanel`, `DialogPanel`, `MenuPanel` shunday; hujjat ustidagi panellar — `ViewerBars`) joylang.
- **Bir qatorli «…» — `CutText`.** Android uch nuqtani matnning ichiga qoʻyib, oldidagi harf bilan birga shakllantiradi: «F» yoki «r»
  dan keyin nuqtalar brauzerdagidan 4,6 pikselgacha chapda turadi. `CutText` qatorni butunligicha oʻlchaydi, sigʻmagan harflarni
  koʻrsatmaydi va nuqtalarni oʻzi chizadi. Joyning yaxlitlanmagan enini `ExactRoom` bilan ayting: 468,2 pikselga sigʻgan harf 468 ga
  sigʻmay qoladi. Bir necha qatorlisi — `ClampedText`. Composeʼning `TextOverflow.Ellipsis` i bitta joyda qolgan: «Fayl oçiş»
  tugmasi katta shriftda ikki qatorli boʻlganda (`OpenFileButton`) — tugma bir qatorda past turishi kerak, `ClampedText` esa har
  doim ikki qator joy oladi; ilovaning hech bir yozuvi u yerda kesilmaydi.
- **Uzun roʻyxat — `HomeRow`.** `LazyColumn` har bir qatorni butun pikselga qoʻyadi va kasrlar yoʻqoladi: 157,5 pikselli yuz qator 50
  pikselga siljiydi. `HomeRows` koʻringan qatorlarning yaxlitlanmagan balandligini eslab qoladi, `HomeRow` esa oʻzidan oldingilarning
  yigʻindisidan boshlanadi. Kun kartasi shuning uchun boʻlak-boʻlak chiziladi (`CardPart`).
- **Ota-ona joyni oʻlchashdan oldin aytadi.** Bola pikselning qaysi qismidan boshlanishini bilsa, balandligini toʻgʻri yaxlitlaydi, lekin bir kadr ichida
  keyin aytilgani unga yetib bormaydi. Shuning uchun `ExactHeight.putAt` — `measure` dan oldin; joyi faqat joylashtirishda maʼlum boʻladigan
  narsa (`LanguageMenu`) oʻsha yerning oʻzida oʻlchanadi.
- **Toast har bir oynada oʻz joyiga ega.** Dialog va menyu alohida oyna: ekran `LocalToasts` ni taʼminlashi kerak, aks holda
  bildirishnoma oyna ostida qoladi (`ToastHost` izohida batafsil).
- **Tuzatishlarning sababi kodda yozilgan.** Piksel tuzatishlarining deyarli hammasi bitta sababdan: brauzer uzunliklarni qoʻshib
  bir marta yaxlitlaydi, Compose har birini alohida. Sababsiz «sozlangan» son qoʻshmang: `tests/parity` REVIEW yoki FAIL bersa,
  avval sababini toping. Bitta zichlikda (2,625) topilgan piksel soni boshqasida notoʻgʻri: `tests/parity/run.js --phone` 3 va 3,25
  zichlikni ham solishtiradi.
- **Ekran eni piksellardan olinadi.** `shelfCoverWidth` va dialogga oynaning haqiqiy enini bering: `LocalWindowInfo.containerSize.width`
  ÷ zichlik. `Configuration.screenWidthDp` butun dp gacha yaxlitlangan: 1281 pikselli (394,15 dp) ekranda u 394 deydi va muqova
  vebdagidan bir piksel past chiqadi.
- **Yarim piksel yuqoriga yaxlitlanadi**, yigʻindida nima boʻlishidan qatʼi nazar: brauzer ham, `roundToInt` ham. Ekran eni 1280 yoki
  1281 piksel boʻlsa ham shunday (ikkalasida tekshirilgan). Yagona istisno — harflarning balandligi: Android shriftning yuqori
  qismini manfiy son sifatida yaxlitlaydi va 73,5 undan 73 chiqadi, brauzerda 74; buni `browserAscent` tuzatadi (`BitikText.kt`).
- **Eni berilmagan joyda ham yiqilmaydi.** Yonga suriladigan roʻyxat yoki `IntrinsicSize` komponentdan «qancha joy kerak?» deb
  soʻraydi. Enini toʻldiradigan joylashuvlar `FillsWidth` dan yoziladi; `NothingBreaksInOddRoom` (gallery) har bir namunani shunday soʻroqlar
  bilan tekshiradi.
- **Qurilmada hali sinalmagan:** `MenuSheet` va dialoglarning oynasi, bosishga javob, uzoq bosish, klaviatura va TalkBack.
  Birinchi native ekran bilan birga tekshiriladi (`docs/native-migration.md`).

## Komponent yozuvchiga

```kotlin
BitikTheme(dark = isDark) {
    BitikText("Sozlamalar", BitikTheme.type.settingsTitle)
    Box(Modifier
        .background(BitikTheme.colors.chrome, BitikTheme.shapes.card)
        .border(BitikTheme.hairline, BitikTheme.colors.line, BitikTheme.shapes.card)
        .clickable(null, BitikPress.fill(BitikTheme.shapes.card)) { })
}
```

- **Matn.** `BitikText(text, style, color = …)`: rang uslubdan alohida beriladi, har safar yangi `TextStyle` yaratilmaydi.
- **Shrift oʻlchami.** `BitikTheme(dark)` telefon sozlamasiga oʻzi ergashadi; `fontScale` ni faqat rasm va sinovda qotirish uchun bering.
  Batafsil: «Katta shrift» boʻlimi.
- **Dialog va popup.** Faqat `BitikDialog` va `BitikPopup`. Composeʼning oʻz `Dialog` va `Popup` i alohida oyna: ranglar unga oʻtadi,
  shrift oʻlchami esa Compose hisoblagan qiymatdan qayta boshlanadi va ostidagi ekrannikidan farq qilishi mumkin.
- **Bosilganda.** `clickable` oʻzicha hech narsa koʻrsatmaydi. CSSʼda `:active` bor boʻlsa, uni ayting: `BitikPress.fill(shape)`,
  `.button`, `.fab`, `.cover`. Qaysi element nima qilishi `BitikPress` izohida yozilgan. Sichqoncha ustida turish va fokus uchun effekt yoʻq.
- **Matn maydoni.** `cursorBrush = SolidColor(BitikTheme.colors.caret)` bering: Composeʼda kursor qora, qorongʻi mavzuda koʻrinmaydi. Oq qoladigan
  maydonlarda — `paperFieldCaret`. Belgilangan matn rangini mavzuning oʻzi beradi.
- **Ingichka chiziq.** Vebdagi `1px` 2,625 zichlikdagi ekranda 2 piksel, `1.dp` esa 3 piksel chiqadi: brauzer pastga, Compose yuqoriga
  yaxlitlaydi. Chegara uchun `BitikTheme.hairline`, boshqa qalinlik uchun `Density.cssBorder(width)`.
- **Soya.** `Modifier.bitikShadow(BitikTheme.shadows.dialog, shape)`, `background` dan oldin. Composeʼning oddiy `dropShadow` i ham CSSʼdagi
  blur soni bilan vebdan koʻpi bilan 2,2 rang qadamiga farq qilgan (oʻlchangan).
- **Qator balandligi.** CSSʼda `line-height` yoʻq uslublarda balandlik veb bilan bir xil. Bor boʻlganlarida Compose har qatorni butun
  pikselga yaxlitlaydi; `wholePixelLines()` eng yaqin butun sonni beradi, shunda har qator vebdagidan koʻpi bilan yarim piksel farq qiladi.
  Izohlarda (`SwitchRow`, `NameDialog`) bu ham tuzatilgan: `Modifier.summedLines(uslub)` har bir qatorni brauzer qoʻyadigan joyga
  (n × aniq balandlik, yaxlitlangan) chizadi, `browserLines` esa matn balandligini `PixelRows` ga kasri bilan aytadi; qatorni oʻzi
  joylaydigan komponent `exactLines` bilan hisoblaydi. Matnning oʻz balandligi butun pikselli qatorlarniki boʻlib qoladi.
  Matn piksel ichida qayerdan boshlansa, har bir qatorning yaxlitlanishi shunga bogʻliq: buni `summedLines` ga `begins` orqali bering.
- **Harf ustidagi boʻshliq (half-leading).** Brauzer `line-height` ning harf balandligidan ortigʻini ikkiga boʻladi va PASTGA yaxlitlaydi:
  50,7 piksel qatorda 47 piksel harf ustida 1 piksel, Composeʼda (51 deb olgani uchun) 2 piksel. Qoida bitta joyda, `halfLeading`.
  `line-height:1` li yozuv (fayl turi belgilari) harfidan past qator, shuning uchun harf undan 3–7 piksel yuqoridan boshlanadi:
  belgini `TagLetters` bilan chizing, u oxirgi harfdan keyingi oraliqni ham brauzerdagidek hisobga oladi.

## Katta shrift

N sp matn telefonda qanday kattalikda boʻlsa, bu yerda ham aynan shunday (`TypedValue.applyDimension`). Android buni versiyaga, hatto bitta
versiyaning yigʻilishiga qarab turlicha hisoblaydi: 13 gacha oddiy koʻpaytma; 14 ning dastlabki yigʻilishlarida jadval 115 % dan, keyingilarida
110 % dan boshlanadi, oxirgilari esa 15 bilan bir xil (jadvalda mayda matn yirigidan koʻproq kattalashadi). Yaʼni «Android 14» — uch xil telefon.
Compose 1.13 oʻz jadvalini (Android 15 sonlari) hamma telefonda ishlatadi. Shuning uchun mavzu versiyaga qaramaydi, **telefonning oʻzidan
soʻraydi**: toʻqqizta oʻlchamni `TypedValue` orqali oladi (`phoneSizes`) va javob Composeʼnikidan farq qilsa, uni Compose jadvali oʻrniga
qoʻyadi (`PhoneText`, `BitikFontScale.kt`). Veb tomoni sonlarni xuddi shu yoʻl bilan oladi (`TextSizes.kt`), shu sabab ikkalasi har qanday
telefonda teng. Versiyaga qarab hisoblash faqat telefon javob bermagan holat uchun qolgan. Mavzu telefonga 80 % dan 200 % gacha ergashadi,
vebdagi kabi; undan tashqarida eng yaqin chegara olinadi va telefondan aynan oʻsha chegaradagi oʻlchamlar soʻraladi.

Oldindan koʻrish (preview) telefon emas: unda mavzu hech narsani soʻramaydi va rasmlar Composeʼning oʻz jadvali bilan, yaʼni Android 15 va
undan keyingilarning oʻlchamida chiqadi. `tests/parity` veb tomoniga ham shu jadvalni beradi.

Compose roʻyxatiga yozish ochiq API emas (`@RestrictTo`, `@VisibleForTesting`). **Compose BOM yangilanganda** `FontScaling.android.kt` va
`FontScaleConverterFactory.android.kt` ni qayta oʻqing va galereyani chizing: undagi `TextFollowsTheTable` chizilgan matn hali ham shu
roʻyxatga qarashini oʻlchaydi (birlik sinovlari buni koʻrmaydi), `PreviewsHaveTheNewestSizes` esa rasmlardagi oʻlchamlar Android 15 niki
ekanini tekshiradi.

Oʻz `Density` ingizni yozish yordam bermaydi: matnni joylashtirish tuguni oʻlchaydi va undan faqat ikki sonni (`density`, `fontScale`)
oladi. Yana bir tuzoq: piksel bilan topilgan qator balandligini `sp` ga aylantirmang, `em` bering (`wholePixelLines`) — katta shriftda
Compose `sp` dagi qator balandligini shrift oʻlchamiga nisbat deb tushunadi. Muqova enlarini (`shelfCoverWidth`, `allCoversColumns`,
`allCoversWidth`) `BitikTheme` ichidagi `LocalDensity` bilan chaqiring: tashqaridagisi 200 % da toʻxtamaydi.

**Oʻsmaydi (dp):** ikonkalar, almashtirgichlar, oraliqlar, chegaralar, burchaklar, faqat ikonkali tugmalar.

**Hujjat ustidagi yozuvlar ham oʻsmaydi.** PDF sahifasi burchagidagi raqam (`BitikType.pdfPageNumber`), slayd raqami, jadval ustunlarining
harflari, sahifa uzilishi belgisi hujjatga tegishli: vebda ular oddiy `px` va hujjatning oʻz masshtabi bilan kattalashadi. Bunday uslub matnga
hech qachon oʻzicha berilmaydi: `BitikType.pdfPageNumber.onPage()`.

**Matn bilan oʻsadi:**

- matnli har bir narsaning balandligi «kamida» deb berilgan: qidiruv maydoni (44), nom maydoni (48), qatorlar (52, 56, 64), sahifa belgisi (44),
  suzuvchi tugma (52), tur belgisi. 100 % da bular CSSʼdagi son;
- fayl turi kvadrati: 36 dp × harflari necha baravar kattalashgani; 85 % da shuncha kichrayadi;
- muqova: nomi oʻsganining yarmicha kengroq (84 → 126 dp), hech qachon torroq emas. Enini `shelfCoverWidth` / `allCoversWidth` dan oling.

**100 % dan kichik shriftda** tugma harflari bilan birga pasaymaydi: ustki va ostki boʻshligʻi harflar yoʻqotganining 0,67 qismicha oʻsadi
(`keptHigh`, vebda `:root[data-text="smaller"]`).

**Joylashuv faqat 100 % dan katta shriftda oʻzgaradi:**

| Qism | Joy yetmaganda |
|---|---|
| `RecentRow` | yulduzcha va vaqt uchinchi qatorga tushadi — kartadagi HAMMA qatorda birdan, qatorda aslida nima borligidan qatʼi nazar: qator yulduzchali (14 dp va 6 dp oraliq) va vaqti 3 em (13 sp ning uch barobari) deb hisoblanganda matnlarga qator enining yarmidan kam joy qolsa, yaʼni qator eni < 140 dp + 2 × kvadrat + 6 × 13 sp boʻlsa (Android 15 da 130 % — 368,8 dp dan tor ekran, 200 % — 466 dp dan tor). Yonma-yon turganda yulduzcha va vaqt oʻz haqiqiy enini oladi |
| `OpenFileButton` | yozuv bir qatorga sigʻmasa, ikki qatorga boʻlinadi: tugma berilgan enning hammasini oladi, yozuv chapdan boshlanadi, ustida va ostida 8 dp, balandligi 52 dp dan kam emas, burchagi 26 dp, ikonka balandlikning oʻrtasida. «…» faqat bitta soʻz tugmadan keng boʻlsa. Roʻyxat oxiridagi boʻsh joy: `homeListPaddingBottom()` |
| `BitikToast` | eni ekranning yarmi emas, ekran − 32 dp gacha (`wide` bilan 100 % da ham shunday) (matn bir qatorga sigʻsa, oʻshancha). Bundan keng soʻz boʻlinadi (100 % da ham) |
| `ShelfCaption` | sarlavhaning eng uzun soʻzi sigʻmasa, tugma uning ostiga, oʻng chetga tushadi |
| `SettingsRow`, `MenuRow` | matn qiymat yonida BIR qatorga sigʻmasa, qiymat (bayroq bilan) matn ostiga tushadi (`ValueRow`); almashtirgich joyidan qoʻzgʻalmaydi |
| `DialogButtons` | ikki tugma bir qatorga sigʻmasa, ustma-ust turadi, ikkalasi oʻng chetda; har biri oʻz balandligida, lekin toʻldirilgan tugmanikidan past emas (34 dp + 1,26 × 16,5 sp: `dialogButton()`). Soʻzi ikki qatorga boʻlingan tugma ikkinchisidan baland boʻladi |
| `FactsDialog` | oyna ichi matnning 16,99 em idan tor boʻlsa, qiymat nomining ostiga tushadi (2 dp) va butun qatorni oladi |
| `ViewerTopBar` | «Tahrirlaş» soʻzi 420 dp × shu soʻz necha baravar oʻsgani boʻlgan ekrandan boshlab koʻrinadi, undan torida faqat ikonka |
| `ViewerTopBar` | nomga oʻz harflaridan sakkiztasicha (8 em) joy qolmasa, fayl turi belgisi koʻrsatilmaydi: turni nom ostidagi qator ham aytadi |
| `FindBar` | maydonga besh harflik (5 em + 26 dp) joy qolmasa, u alohida qatorga, ustga chiqadi; hisob va tugmalar ostida, oʻng chetda. Hisob ham tugmalar yoniga sigʻmasa, u ham oʻz qatorini oladi |
| `TextFoot` | bir qatorga sigʻmagan narsa keyingisiga tushadi, «Nusxa» doim oʻng chetda. 100 % da va undan kichikda qator bitta: JSON ostida «Nusxa» tor ekranda chetga chiqib ketadi, vebda ham shunday |
| `ReaderPill` | «Aa» bir qatorga sigʻmasa pastga tushadi va butun qatorni oladi, keyin ikki koʻrinish ham alohida qatorlarga boʻlinadi. Hujjat oxirida shuncha koʻp joy kerak: `readerPillMore` |
| `FavouriteCover` | ogohlantirishdagi uzun soʻz boʻlinadi (100 % da vebdagidek chetga chiqadi) |

Soʻz faqat butun qatorga sigʻmasa boʻlinadi. «…» faqat 100 % da ham bor joyda; bitta istisno — qidiruv maydonining boʻsh turgandagi yozuvi.
Dialog, amallar oynasi va menyu ekrandan baland boʻlsa, ichi suriladi. Qoidalarning yagona matni: `docs/large-text.md` («Layout rules»).

**Sinov.** `gallery/…/largetext/LargeTextCheck.kt` har bir komponentni 85, 100, 130 va 200 % da (hamda eski Androiddagi oddiy koʻpaytma bilan
130 va 200 % da), 320 va 360 dp enlikda, besh tilda joylashtiradi. Kesilgan matn, chetga chiqqan, ustma-ust tushgan narsa, 100 % dagidan kichik
bosiladigan joy yoki olti harfdan kam qolgan «…» topilsa, rasm chizish vazifasi toʻxtaydi; roʻyxat konsolga ham chiqadi
(`LargeTextCheck, uz: …`). Yangi komponent yozsangiz, uni `Pieces.kt` ga eng uzun matnlari bilan qoʻshing. `LargeText.kt` — odam koʻrishi uchun
toʻrt varaq. Faqat shu tekshiruvlarni (bir daqiqadan kam) ishga tushirish:

```sh
./gradlew :gallery:updateDebugScreenshotTestDefaultTestSuite --rerun --tests 'uz.bitik.gallery.largetext.LargeTextCheckKt'
```

Bu sinov **koʻrmaydigan** narsalar:

- haqiqiy oynalar: `MenuSheet`, `ActionSheet`, `TitledDialog`, `NameDialog`, `ToastHost`. Faqat ularning ichi qoʻyiladi (`MenuPanel`,
  `ActionSheetPanel`, `DialogPanel`, `NameDialogContent`, `BitikToast`); `TitledDialog` ning past ekrandagi zichroq koʻrinishi ham koʻrilmaydi;
- matn maydoni ichidagi matn (maydonning oʻzi va boʻsh turgandagi yozuvi koʻriladi);
- bosilgan, fokusdagi va oʻchirilgan holatlar;
- tungi mavzu: joylashuv rangga bogʻliq emas (komponentlarda mavzuga qarab oʻzgaradigan uzunlik yoʻq), shuning uchun u alohida
  oʻtkazilmaydi; koʻrinishi `LargeText.kt` varaqlarining oʻng yarmida;
- haqiqiy telefon: `phoneSizes` ning javobi, oynalar, klaviatura. Bular birinchi native ekran bilan qurilmada tekshiriladi.

## Ikonkalar

```kotlin
BitikIcon(BitikIcons.Search, tint = BitikTheme.colors.accent, size = BitikTheme.dimens.icon.menu)
BitikFlag(BitikFlags.Uz, size = BitikFlags.menu)
```

- **Nomlar vebniki.** `IC` va `MI` kalitlari oʻz nomi bilan (`Down`, `Rotl`), HTML ichida yozilganlari joyi bilan (`HomeSettings`,
  `FindNext`). Har birining izohida vebda qayerda, qanday oʻlcham va rangda turgani yozilgan. Bir xil shakl vebda turli joyda turli
  qalinlikda chizilgan (papka: 1,9 va 2), shuning uchun ular alohida ikonka: oʻxshashini emas, joyiga mosini oling.
- **Rang** — `tint` (vebdagi `currentColor`), berilmasa `ink`. Logotip va bayroqlarning rangi oʻzida. Oʻlchamni faqat `size` belgilaydi,
  chiziq qalinligi u bilan birga oʻzgaradi.
- **Shaffoflik.** Shaffof `tint` har bir shaklga alohida tushadi (SVGʼda ham shunday), shuning uchun shakllar ustma-ust kelgan joy toʻqroq
  chiqadi. CSSʼdagi `opacity` esa butun elementga tegishli (masalan, `.findbar .icon-btn:disabled{opacity:.35}`): uning oʻrniga
  `tint.copy(alpha = …)` emas, `Modifier.alpha(…)` ishlating.
- **Ekran oʻqigich.** Ikonkaning oʻzi ataylab jim (vebdagi `aria-hidden` kabi). Shuning uchun faqat ikonkadan iborat tugma nomni majburiy
  parametr qilib olsin va uni oʻzi aytsin: `contentDescription` va `Role.Button`.
- **Nega `ImageVector` emas.** Unda aylana va burchagi yumaloq toʻrtburchak yoʻq, yoy esa egri chiziq bilan taxminan almashtiriladi;
  chizganda butun ikonka avval bitmapga tushadi. `BitikSvg` SVG shakllarini oʻzidek, brauzer tartibida chizadi.

Vebda yoʻq ikonkalar `NativeIcons.kt` da, qoʻlda yoziladi («Yozuv kattaligi» va pleyerniki: pauza, 10 soniya orqaga va oldinga).

`BitikIcons.kt` qoʻlda yozilmaydi: u `web/index.html` (vebdan ketgan ekranlarniki — `tests/parity/reference/`) va `web/i18n-core.js` dagi SVGʼdan yasaladi va repozitoriyda turadi.
`IconDriftTest` uni har safar qaytadan yasab solishtiradi, shuning uchun vebda ikonka oʻzgarsa, qoʻshilsa yoki oʻchirilsa, sinov yiqiladi:

1. ikonka yangi yoki oʻchirilgan boʻlsa, `WebIconNames.kt` dagi roʻyxatni toʻgʻrilang va sinovni qayta ishga tushiring;
2. sinov yangi faylni `core/design/build/icons/` ga yozadi va uni koʻchiradigan buyruqni aytadi;
3. rasmlarni qayta chizing (pastga qarang) va `tests/web/icons.test.js` ni ishga tushiring: u har bir ikonkani ikkala mavzuda haqiqiy brauzer
   bilan piksel boʻyicha solishtiradi. Yangi ikonkani galereyadagi `IconSheet.kt` ga va shu sinovga ham qoʻshing.

Vebdagi biror joy boshqa ikonka ola boshlasa ham sinov yiqiladi: qaysi joy qaysi ikonkani olishi `WebIconNames.kt` dagi `ICON_USES` da
yozilgan. Avval native ekranni moslang, keyin roʻyxatni.

Tushunilmagan SVG (`transform`, `opacity`, `<g>` …) va boshqa yoʻl bilan qoʻyilgan rasm (`.svg` fayl, `mask`, CSSʼdagi `content` belgisi)
taxmin qilinmaydi, sinov xato beradi. Muharrirning (`web/editor-src.html`) ikonkalari bu
yerda yoʻq: u veb dvigatelda qoladi.

## CSS bilan mosligi

`CssDriftTest` CSSʼni oʻqiydi va ikki tomonga solishtiradi: bir tomonda qiymat oʻzgarsa yoki CSSʼga yangi rang, shrift, uzunlik, burchak, soya,
harakat, media soʻrov yoki `style="…"` qoʻshilsa, sinov yiqiladi. Yiqilganda nima qilish `CssTokenMap.kt` boshida yozilgan:
yo token qoʻshiladi, yo qiymat sababi bilan `NOT_A_TOKEN` yoki `NOT_NATIVE` ga yoziladi.

```sh
./gradlew :core:design:testDebugUnitTest
```

Sinov **koʻrmaydigan** narsalar: qoida qaysi tokendan foydalanishi (`var(--chrome)` oʻrniga `var(--desk)`), joylashuv kalit soʻzlari
(`display`, `-webkit-line-clamp`), skriptlar ish vaqtida beradigan uslublar (`e.style.width = …`) va SVG rasmlarning oʻz ranglari.

`tests/web/design.test.js` rasmlarni haqiqiy brauzer bilan solishtiradi: matn eni va balandligi, soyalar, bosilgan holat, chegara qalinligi.
Brauzer `--force-device-scale-factor` bilan ochiladi. Playwrightʼning `deviceScaleFactor` i telefondagidek emas: u chegara va shrift
balandligini CSS pikselida yaxlitlaydi. Haqiqiy telefondagi WebView bilan solishtirish hali qilinmagan.

## Rasmlar

Token varaqlari `gallery/src/screenshotTest/kotlin/uz/bitik/gallery/` da, rasmlari `gallery/src/screenshotTestDefaultDebug/reference/` da.
Oldindan koʻrish parametri (masalan, `heightDp`) oʻzgarsa, rasm nomi ham oʻzgaradi va **eskisi oʻchmay qoladi**. Shuning uchun varaq
oʻzgarganda avval uning papkasidagi rasmlarni oʻchiring, keyin qayta chizing:

```sh
rm gallery/src/screenshotTestDefaultDebug/reference/uz/bitik/gallery/TypeSheetKt/*.png
./gradlew :gallery:updateDebugScreenshotTestDefaultTestSuite
```

Shriftlar haqida: [fonts/README.md](fonts/README.md).
