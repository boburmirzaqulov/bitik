# `:core:design` — Bitik koʻrinishi Composeʼda

Veb qismidagi CSS (`web/index.html`) qiymatlarining Kotlin nusxasi: ranglar, matn uslublari, oʻlchamlar, burchaklar, soyalar,
harakat va mavzu, ikonkalar (`icons/`) hamda shu qiymatlardan yigʻilgan komponentlar (`components/`). Material ishlatilmaydi.

## Komponentlar

Har biri veb ilovadagi aslining nusxasi. Koʻrinadigan qismlari `tests/parity` da veb bilan piksel darajasida solishtirilgan (ikki
ekran eni, yorugʻ va tungi mavzu, kerakli joyda besh til, klaviatura fokusi). Oynaning oʻzi boʻlgan yoki bir nechta qismdan
yigʻilgan komponentlar — `MenuSheet` / `MenuPanel` (butun menyu), `TitledDialog`, `ActionSheet`, `ViewerPhotoBar`, `ToastHost` —
butunligicha solishtirilmagan, faqat ichidagi qismlari (menyu qatori, dialog paneli, amallar paneli, surat ustidagi tugma, toast);
menyudagi qatorlar joylashuvi birlik sinovlari va `gallery` dagi rasm bilan ushlab turiladi. Hali birorta ekranda ishlatilmagan:
ilovaga 2-bosqichda kiradi.

| Guruh | Komponentlar |
|---|---|
| Tugmalar | `PrimaryButton`, `SecondaryButton`, `IconButton` (olti xil), `OpenFileButton`, `NewDocumentButton` |
| Bosh sahifa | `SectionTitle`, `ShelfCaption`, `FavouriteCover`, `FileTile`, `RecentCard`, `RecentRow`, `SearchField` |
| Koʻrish oynasi | `ViewerTopBar`, `ViewerPhotoBar`, `PagePill`, `MenuSheet` / `MenuPanel`, `MenuRow` |
| Pastki oyna va dialog | `ActionSheet` / `ActionSheetPanel`, `SheetRow`, `TitledDialog` / `DialogPanel`, `DialogButtons`, `NameDialog`, `NameField` |
| Sozlamalar | `SettingsCard`, `SettingsRow`, `SwitchRow`, `SettingsSwitch` |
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
- **Toast har bir oynada oʻz joyiga ega.** Dialog va menyu alohida oyna: ekran `LocalToasts` ni taʼminlashi kerak, aks holda
  bildirishnoma oyna ostida qoladi (`ToastHost` izohida batafsil).
- **Tuzatishlarning sababi kodda yozilgan.** Piksel tuzatishlarining deyarli hammasi bitta sababdan: brauzer uzunliklarni qoʻshib
  bir marta yaxlitlaydi, Compose har birini alohida. Sababsiz «sozlangan» son qoʻshmang: `tests/parity` REVIEW yoki FAIL bersa,
  avval sababini toping.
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
- **Qator balandligi.** CSSʼda `line-height` yoʻq uslublarda balandlik veb bilan bir xil. Bor boʻlganlarida Compose har qatorni butun pikselga
  yuqoriga yaxlitlaydi: n qatorli matn vebdagidan koʻpi bilan n piksel baland boʻladi. Bu maʼlum va qabul qilingan farq.

## Katta shrift

N sp matn telefonda qanday kattalikda boʻlsa, bu yerda ham aynan shunday (`TypedValue.applyDimension`). Androidʼning oʻzi versiyaga qarab
turlicha hisoblaydi: 13 gacha oddiy koʻpaytma, 14 dan boshlab jadval (mayda matn yirigidan koʻproq kattalashadi; 14 da 115 % gacha hali
koʻpaytma). Compose 1.13 esa jadvalni hamma versiyada ishlatadi, shuning uchun mavzu eski telefonlarda uning jadvalini almashtiradi:
`phoneDensity` (`BitikFontScale.kt`). Mavzu telefonga 80 % dan 200 % gacha ergashadi, vebdagi kabi (`TextSizes.kt`); undan tashqarida eng yaqin
chegara olinadi.

Oʻz `Density` ingizni yozish yordam bermaydi: matnni joylashtirish tuguni oʻlchaydi va undan faqat ikki sonni (`density`, `fontScale`)
oladi. Yana bir tuzoq: piksel bilan topilgan qator balandligini `sp` ga aylantirmang, `em` bering (`wholePixelLines`) — katta shriftda
Compose `sp` dagi qator balandligini shrift oʻlchamiga nisbat deb tushunadi.

**Oʻsmaydi (dp):** ikonkalar, almashtirgichlar, oraliqlar, chegaralar, burchaklar, faqat ikonkali tugmalar.

**Matn bilan oʻsadi:**

- matnli har bir narsaning balandligi «kamida» deb berilgan: qidiruv maydoni (44), nom maydoni (48), qatorlar (52, 56, 64), sahifa belgisi (44),
  suzuvchi tugma (52), tur belgisi. 100 % da bular CSSʼdagi son;
- fayl turi kvadrati: 36 dp × harflari necha baravar kattalashgani; 85 % da shuncha kichrayadi;
- muqova: nomi oʻsganining yarmicha kengroq (84 → 126 dp), hech qachon torroq emas. Enini `shelfCoverWidth` / `allCoversWidth` dan oling.

**Joylashuv faqat 100 % dan katta shriftda oʻzgaradi:**

| Qism | Joy yetmaganda |
|---|---|
| `RecentRow` | nomga qator enining 40 % idan kam joy qolsa, yulduzcha va vaqt uchinchi qatorga tushadi |
| `ShelfCaption` | sarlavhaning eng uzun soʻzi sigʻmasa, tugma uning ostiga, oʻng chetga tushadi |
| `SettingsRow`, `MenuRow` | matnning eng uzun soʻzi sigʻmasa, qiymat (bayroq bilan) matn ostiga tushadi (`ValueRow`) |
| `DialogButtons` | ikki tugma bir qatorga sigʻmasa, ustma-ust turadi, ikkalasi oʻng chetda va bir xil balandlikda |
| `ViewerTopBar` | «Tahrirlaş» soʻzi 420 dp × shu soʻz necha baravar oʻsgani boʻlgan ekrandan boshlab koʻrinadi, undan torida faqat ikonka |
| `FavouriteCover` | ogohlantirishdagi uzun soʻz boʻlinadi (100 % da vebdagidek chetga chiqadi) |

Soʻz faqat butun qatorga sigʻmasa boʻlinadi. «…» faqat 100 % da ham bor joyda; bitta istisno — qidiruv maydonining boʻsh turgandagi yozuvi.
Dialog, amallar oynasi va menyu ekrandan baland boʻlsa, ichi suriladi.

**Sinov.** `gallery/…/largetext/LargeTextCheck.kt` har bir komponentni 85, 100, 130 va 200 % da (va eski Androiddagi oddiy 200 % da), 320 va
360 dp enlikda, besh tilda joylashtiradi va kesilgan matn, chetga chiqqan, ustma-ust tushgan, 100 % dagidan kichik bosiladigan joyni topsa, rasm
chizish vazifasini roʻyxat bilan toʻxtatadi. Yangi komponent yozsangiz, uni `Pieces.kt` ga eng uzun matnlari bilan qoʻshing. `LargeText.kt` —
odam koʻrishi uchun toʻrt varaq.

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

`BitikIcons.kt` qoʻlda yozilmaydi: u `web/index.html` va `web/i18n-core.js` dagi SVGʼdan yasaladi va repozitoriyda turadi.
`IconDriftTest` uni har safar qaytadan yasab solishtiradi, shuning uchun vebda ikonka oʻzgarsa, qoʻshilsa yoki oʻchirilsa, sinov yiqiladi:

1. ikonka yangi yoki oʻchirilgan boʻlsa, `WebIconNames.kt` dagi roʻyxatni toʻgʻrilang va sinovni qayta ishga tushiring;
2. sinov yangi faylni `core/design/build/icons/` ga yozadi va uni koʻchiradigan buyruqni aytadi;
3. rasmlarni qayta chizing (pastga qarang) va `tests/icons.test.js` ni ishga tushiring: u har bir ikonkani ikkala mavzuda haqiqiy brauzer
   bilan piksel boʻyicha solishtiradi. Yangi ikonkani galereyadagi `IconSheet.kt` ga va shu sinovga ham qoʻshing.

Vebdagi biror joy boshqa ikonka ola boshlasa ham sinov yiqiladi: qaysi joy qaysi ikonkani olishi `WebIconNames.kt` dagi `ICON_USES` da
yozilgan. Avval native ekranni moslang, keyin roʻyxatni.

Tushunilmagan SVG (`transform`, `opacity`, `<g>` …) va boshqa yoʻl bilan qoʻyilgan rasm (`.svg` fayl, `mask`, CSSʼdagi `content` belgisi)
taxmin qilinmaydi, sinov xato beradi. Muharrirning (`editor-src.html`) ikonkalari bu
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

`tests/design.test.js` rasmlarni haqiqiy brauzer bilan solishtiradi: matn eni va balandligi, soyalar, bosilgan holat, chegara qalinligi.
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
