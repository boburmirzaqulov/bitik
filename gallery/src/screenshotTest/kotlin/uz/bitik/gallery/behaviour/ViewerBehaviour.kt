package uz.bitik.gallery.behaviour

import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.LocalDialogsInPlace
import uz.bitik.design.components.FindBar
import uz.bitik.design.components.FindCount
import uz.bitik.design.components.FindWords
import uz.bitik.design.components.ForPreviews
import uz.bitik.gallery.largetext.Unseen

// What the pieces of the viewer say when they are tapped and typed in, and what a screen reader hears of them: as [HomeBehaves].

/** [content] alive on a 360 dp phone, and [block], which says in `wrong` what is not as it should be. */
@OptIn(ForPreviews::class)
@Composable
private fun Alive(name: String, content: @Composable () -> Unit, block: Living.(wrong: MutableList<String>) -> Unit) {
    val view = LocalView.current
    Unseen({
        val wrong = ArrayList<String>()
        living(view, content).use { block(wrong) }
        check(wrong.isEmpty()) { "${wrong.size} things are wrong:\n${wrong.joinToString("\n")}".also { System.err.println("$name: $it") } }
    }) {}
}

@OptIn(ForPreviews::class)
private fun living(view: View, content: @Composable () -> Unit) = Living(view, 945, 2100) { BitikTheme(dark = false) { CompositionLocalProvider(LocalDialogsInPlace provides true, content = content) } }


private fun <T> MutableList<String>.same(what: String, right: T, is_: T) { if (is_ != right) this += "$what: $is_, not $right" }

@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun FindBarBehaves() {
    var count by mutableStateOf(FindCount.Untouched)
    val state = TextFieldState("")
    val heard = ArrayList<String>()
    Alive("FindBarBehaves", {
        FindBar(state, FindWords("Qidiriş…", "Hujjatdan qidiriş", "Tozalaş", "Oldingi", "Keyingi", "Yopiş"), count, { heard += "step $it" }, { heard += if (it) "enter back" else "enter" }, { heard += "close" }, insets = WindowInsets(0))
    }) { wrong ->
        fun said(what: String, vararg right: String, act: () -> Unit) { heard.clear(); act(); run(32); wrong.same(what, right.toList(), heard.toList()) }
        wrong.same("the buttons", listOf("Oldingi", "Keyingi", "Yopiş"), buttons())
        said("previous", "step -1") { tap(place("Oldingi")!!.center) }
        said("next", "step 1") { tap(place("Keyingi")!!.center) }
        said("close", "close") { tap(place("Yopiş")!!.center) }
        // nothing to go to
        count = FindCount.found(1, 1); run(32)
        wrong.same("the buttons with one place", listOf("Oldingi (off)", "Keyingi (off)", "Yopiş"), buttons())
        said("a button that is off") { tap(place("Oldingi")!!.center); tap(place("Keyingi")!!.center) }
        count = FindCount.found(3, 17); run(32)
        if (find("3 / 17").none { it.config.getOrElseNullable(SemanticsProperties.LiveRegion) { null } == LiveRegionMode.Polite }) wrong += "nobody hears the counter change"
        // the cross is there with the focus and a text only; without the focus a tap on its place goes to the field
        type("salom"); run(32)
        wrong.same("the cross without the focus", emptyList(), find("Tozalaş"))
        val cross = Offset(field().right - 40f, field().center.y)
        said("the cross's place without the focus") { tap(cross) }
        if (!isTyping()) wrong += "a tap in the field does not put the cursor there"
        wrong.same("the text after it", "salom", typed())
        wrong.same("the buttons with the focus", listOf("Tozalaş", "Oldingi", "Keyingi", "Yopiş"), buttons())
        said("Enter", "enter") { key(KeyEvent.KEYCODE_ENTER) }
        said("Shift+Enter", "enter back") { key(KeyEvent.KEYCODE_ENTER, shift = true) }
        said("Escape", "close") { key(KeyEvent.KEYCODE_ESCAPE) }
        if (!isTyping()) wrong += "Enter took the focus away"
        said("the cross") { tap(cross) }
        wrong.same("the text after the cross", "", typed())
        if (!isTyping()) wrong += "the cross took the focus away"
        wrong.same("the cross of an empty field", emptyList(), find("Tozalaş"))
    }
}
