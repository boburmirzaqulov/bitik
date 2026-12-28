package uz.bitik.gallery.parity

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.components.HtmlFoot
import uz.bitik.design.components.SheetTabs
import uz.bitik.design.components.TextFoot
import uz.bitik.design.components.TextFootWords

// The bar under a text, a web page and a workbook.

@Composable
private fun Text(pretty: Boolean?, wrap: Boolean) = Stage({ desk }) {
    TextFoot(TextFootWords(words("Çiroyli"), words("Asl"), words("Qatorni öraş"), words("Nusxa")), pretty, wrap, {}, {}, {})
}

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun FootText() = Text(null, wrap = true)

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun FootJson() = Text(true, wrap = false)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FootJsonRaw() = Text(false, wrap = true)

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun FootHtml() = Stage({ desk }) { HtmlFoot(words("Sahifa"), words("Kod"), true, {}) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FootHtmlCode() = Stage({ desk }) { HtmlFoot(words("Sahifa"), words("Kod"), false, {}) }

@PreviewTest @Parity360 @Parity412 @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun SheetTabs() = Stage({ desk }) { SheetTabs(listOf("Yanvar", "Fevral"), 0, {}) }

/** The names of `varaqlar.xlsx` (tests/make_samples.py) */
@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun SheetTabsMany() = Stage({ desk }) {
    SheetTabs(listOf("Yanvar", "Fevral", "Birinçi çorak yakunlari (2026)", "Aprel", "Hisob-kitob va jami xarajatlar", "Izoh"), 0, {})
}

/** The keys on the thing number [step] in the bar. */
@Composable
private fun WithKeysOn(step: Int, bar: @Composable (Modifier) -> Unit) {
    val first = remember { FocusRequester() }
    CompositionLocalProvider(LocalInputModeManager provides Keys) {
        val focus = LocalFocusManager.current
        bar(Modifier.focusRequester(first).onGloballyPositioned { first.requestFocus(); repeat(step) { focus.moveFocus(FocusDirection.Next) } })
    }
}

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun FootHtmlFocus() = Stage({ desk }) { val page = words("Sahifa"); val code = words("Kod"); WithKeysOn(0) { HtmlFoot(page, code, true, {}, it) } }

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun SheetTabsFocus() = Stage({ desk }) { WithKeysOn(1) { SheetTabs(listOf("Yanvar", "Fevral"), 0, {}, it) } }
