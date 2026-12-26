package uz.bitik.gallery

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.LocalDialogsInPlace
import uz.bitik.design.components.ForPreviews
import uz.bitik.home.settings.SettingsScreen
import uz.bitik.home.settings.SettingsState
import uz.bitik.home.settings.SettingsWindow
import uz.bitik.i18n.Lang
import uz.bitik.rules.TextChoice
import uz.bitik.rules.TextSetting

// "Yozuv kattaligi" in Settings: the row and its menu. The web's Settings have no such row, so tests/parity compares Settings without it.

private const val PHONE_WINDOW = "spec:width=360dp,height=740dp,dpi=420"
private const val SMALL_WINDOW = "spec:width=320dp,height=568dp,dpi=320"

/** What everybody has until they choose. */
@PreviewTest @Preview(device = PHONE_WINDOW) @Composable fun TextSizeRow() = Window(Lang.UZ, TextSetting(1f), open = false)
@PreviewTest @Preview(device = PHONE_WINDOW, uiMode = UI_MODE_NIGHT_YES) @Composable fun TextSizeMenuDark() = Window(Lang.UZ, TextSetting(1.5f), open = true)
@PreviewTest @Preview(device = PHONE_WINDOW) @Composable fun TextSizeMenuChosen() = Window(Lang.RU, TextSetting(1f, TextChoice.P130), open = true)
/** The way back from the largest size, on a phone where there is least room for it. */
@PreviewTest @Preview(device = SMALL_WINDOW) @Composable fun TextSizeMenuSmallPhoneLargestText() = Window(Lang.UZ, TextSetting(1.3f, TextChoice.P200), open = true)
@PreviewTest @Preview(device = SMALL_WINDOW) @Composable fun TextSizeRowSmallPhoneLargestText() = Window(Lang.UZ, TextSetting(1.3f, TextChoice.P200), open = false)

/** The row in the other languages, whose words for it are longer; first as everybody has it, then at the largest size. */
@PreviewTest @Preview(device = "spec:width=720dp,height=1130dp,dpi=320") @Composable fun TextSizeRowLanguages() = Column {
    for (text in listOf(TextSetting(1f), TextSetting(1f, TextChoice.P200))) for (langs in listOf(Lang.UZC, Lang.KAA, Lang.RU, Lang.EN).chunked(2)) Row {
        for (lang in langs) Box(Modifier.requiredSize(360.dp, if (text.used == 1f) 230.dp else 330.dp).clipToBounds()) { Page(lang, text, open = false) }
    }
}

@Composable
private fun Window(lang: Lang, text: TextSetting, open: Boolean) {
    val phone = LocalConfiguration.current
    Box(Modifier.requiredSize(phone.screenWidthDp.dp, phone.screenHeightDp.dp)) { Page(lang, text, open) }
}

@OptIn(ForPreviews::class)
@Composable
private fun Page(lang: Lang, text: TextSetting, open: Boolean) = BitikTheme(isSystemInDarkTheme(), text.used) {
    CompositionLocalProvider(LocalDialogsInPlace provides true) {
        SettingsScreen(SettingsState(lang, text = text, version = "1", window = if (open) SettingsWindow.TextSizes else null), {}, insets = WindowInsets(0))
    }
}
