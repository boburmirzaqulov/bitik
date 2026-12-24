# `:core:design` — Bitik koʻrinishi Composeʼda

Veb qismidagi CSS (`web/index.html`) qiymatlarining Kotlin nusxasi: ranglar, matn uslublari, oʻlchamlar, burchaklar, soyalar,
harakat va mavzu. Material ishlatilmaydi. Tugma, qator, dialog kabi komponentlar bu yerda hali yoʻq.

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
- **Shrift oʻlchami.** Veb qismi telefondagi shrift oʻlchamiga boʻysunmaydi (`setTextZoom(100)`), shuning uchun mavzu ham uni 1 da ushlaydi.
- **Dialog va popup.** Faqat `BitikDialog` va `BitikPopup`. Composeʼning oʻz `Dialog` va `Popup` i alohida oyna: ranglar unga oʻtadi,
  shrift oʻlchami esa telefonnikiga qaytadi va matn bildirmasdan kattalashadi.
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
