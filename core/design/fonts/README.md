# Interfeys shriftlari

Native ekranlar veb qismi bilan bir xil harflarni chizishi kerak, lekin Android `.woff2` faylni resurs sifatida oʻqiy olmaydi.
`build_fonts.py` `assets/fonts/` dagi `.woff2` boʻlaklarini (lotin, kengaytirilgan lotin, kirill, kengaytirilgan kirill) har bir
qalinlik uchun bitta TrueType faylga birlashtiradi va natijani `src/main/res/font/` ga yozadi. Harflar qayta chizilmaydi.

| Fayl | Manba | Qayerda |
|---|---|---|
| `golos_text_regular.ttf`, `golos_text_medium.ttf`, `golos_text_semibold.ttf` | Golos Text 400, 500, 600 | butun interfeys (`--ui`); CSS soʻraydigan 700 ham brauzerda, ham bu yerda 600 fayli bilan chiziladi |
| `tinos_reader_bold.ttf` | Tinos 700, faqat `A a + −` | oʻqish koʻrinishidagi «Aa», «A−», «A+» tugmalari |

Fayllar statik: Android 8.0 dan eski tizim oʻzgaruvchan (variable) shriftni qoʻllamaydi, ilova esa 7.0 dan ishlaydi.

## Qayta yigʻish

`assets/fonts/` yoki lugʻat (`web/i18n-dict.js`) oʻzgarganda, repozitoriy ildizida:

```sh
# node ham kerak: lugʻat veb kodning oʻzi orqali oʻqiladi
pip install --break-system-packages fonttools brotli uharfbuzz
python3 core/design/fonts/build_fonts.py           # yigʻadi va tekshiradi
python3 core/design/fonts/build_fonts.py --check   # faqat tekshiradi, hech narsa yozmaydi
```

Bir xil manbadan bir xil baytlar chiqadi. Tekshiruv `.woff2` fayllar bilan solishtiradi:

- har bir belgining bor-yoʻqligi, eni va konturi; vertikal oʻlchamlar;
- lugʻatdagi hamma satr (besh til, oʻzbek kirilli ham) brauzerdagidek terilishi: harflar orasi (kerning) va jadval raqamlari;
- lugʻatda bor, shriftda yoʻq belgilar roʻyxati (`KNOWN_GAPS`: `ǵ`, `ʻ`, `→`, `≈`). Bularni veb qismida ham, native ekranda ham
  telefonning oʻz shrifti chizadi. Roʻyxat oʻzgarsa, tekshiruv xato beradi.

Ikkala shrift SIL Open Font License 1.1 bilan tarqatiladi; litsenziya matni ilovada bor (`web/licenses.html`).
