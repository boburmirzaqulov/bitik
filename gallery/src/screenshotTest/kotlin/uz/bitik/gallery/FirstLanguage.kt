package uz.bitik.gallery

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.home.language.LanguageScreen
import uz.bitik.home.language.LanguageState
import uz.bitik.i18n.Lang

// The first window of a new user as a whole. The web has none, so tests/parity cannot see it.

private const val WINDOW = "spec:width=360dp,height=740dp,dpi=420"

@PreviewTest @Preview(device = WINDOW) @Composable fun FirstLanguageLight() = Window(Lang.UZ)
@PreviewTest @Preview(device = WINDOW, uiMode = UI_MODE_NIGHT_YES) @Composable fun FirstLanguageDark() = Window(Lang.UZ)
@PreviewTest @Preview(device = "spec:width=320dp,height=568dp,dpi=320", fontScale = 2f) @Composable fun FirstLanguageSmallPhoneLargeText() = Window(Lang.UZC)
/** The names scroll, the button stays. */
@PreviewTest @Preview(device = "spec:width=640dp,height=360dp,dpi=320", fontScale = 1.3f) @Composable fun FirstLanguageOnItsSide() = Window(Lang.RU)
@PreviewTest @Preview(device = "spec:width=800dp,height=1280dp,dpi=160") @Composable fun FirstLanguageTablet() = Window(Lang.EN)

@Composable
private fun Window(lang: Lang) = BitikTheme(isSystemInDarkTheme()) {
    val phone = LocalConfiguration.current
    Box(Modifier.requiredSize(phone.screenWidthDp.dp, phone.screenHeightDp.dp)) { LanguageScreen(LanguageState(lang), {}, insets = WindowInsets(0)) }
}
