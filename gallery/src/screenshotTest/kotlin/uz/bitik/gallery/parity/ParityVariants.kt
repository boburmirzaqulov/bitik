package uz.bitik.gallery.parity

import android.content.res.Configuration.UI_MODE_NIGHT_NO
import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.ui.tooling.preview.Preview

// The variants that tests/parity compares, as one annotation: a preview named after a target carries it and gets a
// picture per variant. The names are the variant ids of tests/parity/targets.js, which is how compare.js finds the
// pictures (no dots in them: the render tool cuts file names there). No widthDp on purpose: the picture is then
// exactly as large as the content, and a piece that should fill the row says how wide it is.

/** Uzbek on a 360 dp screen: light and dark, text at 100 % and 130 %. */
@Preview(name = "w360-light-t100-uz", locale = "uz", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w360-light-t130-uz", locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 1.3f)
@Preview(name = "w360-dark-t100-uz", locale = "uz", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "w360-dark-t130-uz", locale = "uz", uiMode = UI_MODE_NIGHT_YES, fontScale = 1.3f)
annotation class Parity360
