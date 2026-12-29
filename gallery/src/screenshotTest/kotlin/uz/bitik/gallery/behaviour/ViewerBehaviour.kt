package uz.bitik.gallery.behaviour

import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.LocalDialogsInPlace
import uz.bitik.design.components.Fact
import uz.bitik.design.components.FactsDialog
import uz.bitik.design.components.FindBar
import uz.bitik.design.components.FindCount
import uz.bitik.design.components.FindWords
import uz.bitik.design.components.ForPreviews
import uz.bitik.design.components.HtmlFoot
import uz.bitik.design.components.PageDialog
import uz.bitik.design.components.PageDialogWords
import uz.bitik.design.components.QuestionDialog
import uz.bitik.design.components.QuestionWords
import uz.bitik.design.components.ReaderPill
import uz.bitik.design.components.ReaderView
import uz.bitik.design.components.ReaderWords
import uz.bitik.design.components.SheetTabs
import uz.bitik.design.components.ToastHost
import uz.bitik.design.components.ToastState
import uz.bitik.design.components.TextFoot
import uz.bitik.design.components.TextFootWords
import uz.bitik.gallery.largetext.Unseen

// What the pieces of the viewer say when they are tapped and typed in, and what a screen reader hears of them: as [HomeBehaves].

/** [content] alive on a 360 dp phone, and [block], which says in `wrong` what is not as it should be. A preview is drawn twice, and [block] runs each time: it begins by putting back what it changes. */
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
        count = FindCount.Untouched; run(32)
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
        said("the keyboard's search key", "enter") { enter() }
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

@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerDialogsBehave() {
    val heard = ArrayList<String>()
    var pages by mutableStateOf(true)
    val message = "1 dan 17 gaça raqam yozing."
    Alive("ViewerDialogsBehave", {
        if (pages) PageDialog(PageDialogWords("Sahifaga ötiş", "Sahifa raqami (1–17)", message, "Bekor qiliş", "Ötiş"), 3, 17, { heard += "cancel" }, { heard += "page $it" })
        else FactsDialog("Fayl haqida", listOf(Fact("Nomi", "qidiruv.pdf"), Fact("Hajmi", "2,4 KB")), "Yopiş") { heard += "close" }
    }) { wrong ->
        fun said(what: String, vararg right: String, act: () -> Unit) { heard.clear(); act(); run(48); wrong.same(what, right.toList(), heard.toList()) }
        fun refused(what: String) { wrong.same("the message after $what", 1, find(message).size); wrong.same("the field after $what", message, error()); wrong.same("what is selected after $what", typed(), selected()) }
        pages = true; run(96)
        if (find("Sahifaga ötiş").none { SemanticsProperties.Heading in it.config }) wrong += "the title is no heading"
        if (!isTyping()) wrong += "the field has not the focus"
        wrong.same("what is selected at first", "3", selected())
        wrong.same("the message at first", 0, find(message).size)
        said("the page that is seen", "page 3") { tap(place("Ötiş")!!.center) }
        said("Enter", "page 17") { type("17"); enter() }
        said("a page that is not there") { type("18"); tap(place("Ötiş")!!.center) }
        refused("18")
        // the message is about the letters that are there: the cursor may go to any of them
        said("the cursor moves") { cursor(1) }
        wrong.same("what is selected after the cursor moved", "", selected())
        wrong.same("the message after the cursor moved", 1, find(message).size); wrong.same("the field after the cursor moved", message, error())
        said("a letter more than 18") { type("1") }
        wrong.same("the message when something else is typed", 0, find(message).size); wrong.same("the field when something else is typed", null, error())
        for (text in listOf("0", "", "2a", "-1", "1.5")) { said("«$text»") { type(text); enter() }; refused("«$text»") }
        said("a long number") { type("12345678") }
        wrong.same("a number of more than six digits", "123456", typed())
        said("Bekor qiliş", "cancel") { tap(place("Bekor qiliş")!!.center) }
        said("beside the dialog", "cancel") { tap(Offset(400f, 60f)) }
        said("in the dialog") { tap(place("Sahifaga ötiş")!!.center) }
        pages = false; run(48)
        wrong.same("what is read", listOf("Fayl haqida", "Nomi", "qidiruv.pdf", "Hajmi", "2,4 KB", "Yopiş"), texts())
        said("Yopiş", "close") { tap(place("Yopiş")!!.center) }
        said("beside the facts", "close") { tap(Offset(400f, 60f)) }
    }
}

@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerFootBehaves() {
    val heard = ArrayList<String>()
    var kind by mutableStateOf("text")
    var pretty by mutableStateOf<Boolean?>(null)
    var on by mutableStateOf(false)
    var shown by mutableStateOf(0)
    val sheets = listOf("Yanvar", "Fevral", "Birinçi çorak yakunlari (2026)", "Aprel", "Hisob-kitob va jami xarajatlar", "Izoh")
    val scroll = ScrollState(0)
    Alive("ViewerFootBehaves", {
        when (kind) {
            "text" -> TextFoot(TextFootWords("Çiroyli", "Asl", "Qatorni öraş", "Nusxa"), pretty, on, { heard += "pretty $it" }, { heard += "wrap $it" }, { heard += "copy" }, insets = WindowInsets(0))
            "html" -> HtmlFoot("Sahifa", "Kod", on, { heard += "page $it" }, insets = WindowInsets(0))
            else -> SheetTabs(sheets, shown, { heard += "sheet $it" }, insets = WindowInsets(0), scroll = scroll)
        }
    }) { wrong ->
        fun said(what: String, vararg right: String, act: () -> Unit) { heard.clear(); act(); run(32); wrong.same(what, right.toList(), heard.toList()) }
        fun tapped(text: String, vararg right: String) = said(text, *right) { tap(place(text)!!.center) }
        kind = "text"; pretty = null; on = false; run(32)
        wrong.same("under a text", listOf("Switch Qatorni öraş"), choices())
        tapped("Qatorni öraş", "wrap true"); tapped("Nusxa", "copy")
        pretty = true; on = true; run(32)
        wrong.same("under JSON", listOf("RadioButton Çiroyli (on)", "RadioButton Asl", "Switch Qatorni öraş (on)"), choices())
        // the web draws the text again when the pressed one is pressed, which changes nothing: here it is said, and the screen may leave it
        tapped("Asl", "pretty false"); tapped("Çiroyli", "pretty true"); tapped("Qatorni öraş", "wrap false")
        wrong.same("what is read", listOf("Çiroyli", "Asl", "Qatorni öraş", "Nusxa"), texts())
        kind = "html"; on = false; run(32)
        wrong.same("under a page", listOf("RadioButton Sahifa", "RadioButton Kod (on)"), choices())
        tapped("Sahifa", "page true"); tapped("Kod", "page false")
        kind = "sheets"; shown = 1; scroll.dispatchRawDelta(-1e5f); run(64)
        wrong.same("under a workbook", sheets.mapIndexed { i, it -> "Tab $it" + if (i == 1) " (on)" else "" }, choices())
        tapped("Yanvar", "sheet 0"); tapped("Fevral", "sheet 1")
        // the last one lies beyond the edge until the row is drawn along
        if (place("Izoh")!!.left < 945) wrong += "all the tabs have room: ${place("Izoh")}"
        said("drawing the row along") { repeat(3) { drag(Offset(800f, 60f), Offset(100f, 60f)) } }
        if (place("Izoh")!!.right > 945 - 42 + 1) wrong += "the last tab cannot be seen: ${place("Izoh")}"
        tapped("Izoh", "sheet 5")
        shown = 5; run(48)
        wrong.same("the tab that is on", listOf("Tab Izoh (on)"), choices().filter { "(on)" in it })
    }
}

@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ReaderPillBehaves() {
    val heard = ArrayList<String>()
    var view by mutableStateOf<ReaderView?>(ReaderView.Page)
    var open by mutableStateOf(false)
    var percent by mutableStateOf(100)
    var busy by mutableStateOf(false)
    var under = 0
    val words = ReaderWords("Öqiş", "Sahifa", "Hujjat körinişi", "Matn ölçami", "Kiçikroq matn", "Kattaroq matn")
    Alive("ReaderPillBehaves", {
        CompositionLocalProvider(LocalInputModeManager provides Keys) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { under++ } })          // the document
                ReaderPill(words, view, percent, open, { heard += "$it" }, { heard += "step $it" }, { heard += "open $it"; open = it }, canShrink = percent > 85, canGrow = percent < 150, busy = busy)
            }
        }
    }) { wrong ->
        fun said(what: String, vararg right: String, act: () -> Unit) { heard.clear(); act(); run(320); wrong.same(what, right.toList(), heard.toList()) }
        fun tapped(text: String, vararg right: String) = said(text, *right) { tap(place(text)!!.center) }
        fun size() = find("Matn ölçami").single().config
        view = ReaderView.Page; open = false; percent = 100; busy = false; under = 0; run(320)
        wrong.same("the views", listOf("RadioButton Öqiş", "RadioButton Sahifa (on)"), choices())
        wrong.same("the buttons", listOf("Matn ölçami"), buttons())
        wrong.same("the name of the whole", 1, find("Hujjat körinişi").size)
        tapped("Öqiş", "Read"); tapped("Sahifa", "Page")
        view = ReaderView.Read; run(320)
        wrong.same("the views after reading began", listOf("RadioButton Öqiş (on)", "RadioButton Sahifa"), choices())
        // Aa opens the size in place of the views, and closes it
        if (SemanticsActions.Expand !in size() || SemanticsActions.Collapse in size()) wrong += "Aa does not say that it can be opened"
        tapped("Matn ölçami", "open true")
        if (SemanticsActions.Collapse !in size() || SemanticsActions.Expand in size()) wrong += "Aa does not say that it can be closed"
        wrong.same("the views while the size is open", emptyList(), choices())
        wrong.same("the buttons of the size", listOf("Kiçikroq matn", "Kattaroq matn", "Matn ölçami"), buttons())
        if (find("100%").none { it.config.getOrElseNullable(SemanticsProperties.LiveRegion) { null } == LiveRegionMode.Polite }) wrong += "nobody hears the size change"
        tapped("Kiçikroq matn", "step -1"); tapped("Kattaroq matn", "step 1")
        percent = 85; run(48)
        wrong.same("Aa at 85", "85%", size()[SemanticsProperties.StateDescription])
        wrong.same("the buttons at the least size", listOf("Kiçikroq matn (off)", "Kattaroq matn", "Matn ölçami"), buttons()); tapped("Kiçikroq matn")
        percent = 150; run(48)
        wrong.same("the buttons at the greatest size", listOf("Kiçikroq matn", "Kattaroq matn (off)", "Matn ölçami"), buttons()); tapped("Kattaroq matn")
        // between the buttons, on the percent and at the border: nothing, and nothing of it under the pill
        tapped("150%")
        wrong.same("taps that went through the pill", 0, under)
        tapped("Matn ölçami", "open false")
        // Escape closes the size and leaves the keys on Aa, wherever they were
        open = true; run(48); find("Kiçikroq matn").first().config[SemanticsActions.RequestFocus].action!!(); run(48)
        wrong.same("where the keys are", "A−, Kiçikroq matn", focusedText())
        said("Escape", "open false") { key(KeyEvent.KEYCODE_ESCAPE) }
        wrong.same("where the keys are after Escape", "Aa, Matn ölçami", focusedText())
        said("Escape with the size closed") { key(KeyEvent.KEYCODE_ESCAPE) }
        // a long document is laid out: a dot is drawn in place of the word, which is still the button's name
        open = false; busy = true; run(320)
        wrong.same("the views of a document that is laid out", listOf("RadioButton Öqiş (on)", "RadioButton Sahifa"), choices())
        view = null; busy = false; run(48)
        wrong.same("a document with one view", emptyList(), choices()); wrong.same("its buttons", listOf("Matn ölçami"), buttons())
    }
}

@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun QuestionBehaves() {
    val heard = ArrayList<String>()
    val question = "Özgarişlar saqlanmagan."
    Alive("QuestionBehaves", {
        CompositionLocalProvider(LocalInputModeManager provides Keys) {
            QuestionDialog(QuestionWords(question, "Saqlaş", "Saqlamasdan çiqiş", "Bekor qiliş"), { heard += "save" }, { heard += "leave" }, { heard += "cancel" })
        }
    }) { wrong ->
        fun said(what: String, vararg right: String, act: () -> Unit) { heard.clear(); act(); run(48); wrong.same(what, right.toList(), heard.toList()) }
        wrong.same("what is read", listOf(question, "Saqlaş", "Saqlamasdan çiqiş", "Bekor qiliş"), texts())
        wrong.same("the buttons", listOf("Saqlaş", "Saqlamasdan çiqiş", "Bekor qiliş"), buttons())
        wrong.same("the name of the dialog", 1, panes(question))
        // no key answers by accident, whatever the window does with the focus; Tab goes round the three buttons
        givesTheKeys(); run(48)
        wrong.same("where the keys are", null, focusedText())
        said("Enter") { key(KeyEvent.KEYCODE_ENTER) }
        said("Enter held down") { repeat(4) { key(KeyEvent.KEYCODE_ENTER, repeat = it) } }
        fun went(times: Int, back: Boolean = false) = (1..times).map { key(KeyEvent.KEYCODE_TAB, shift = back); run(48); focusedText() }
        wrong.same("where Tab goes", listOf("Saqlaş", "Saqlamasdan çiqiş", "Bekor qiliş", "Saqlaş"), went(4))
        said("Enter on a button that was chosen", "save") { key(KeyEvent.KEYCODE_ENTER) }
        wrong.same("where Shift+Tab goes", listOf("Bekor qiliş", "Saqlamasdan çiqiş"), went(2, back = true))
        said("Saqlaş", "save") { tap(place("Saqlaş")!!.center) }
        said("Saqlamasdan çiqiş", "leave") { tap(place("Saqlamasdan çiqiş")!!.center) }
        said("Bekor qiliş", "cancel") { tap(place("Bekor qiliş")!!.center) }
        said("the question") { tap(place(question)!!.center) }
        said("beside the dialog", "cancel") { tap(Offset(400f, 60f)) }
    }
}

/** Two answers: there is no button for "neither", and a tap beside the dialog still says it. So does Back, which is the window's and there is none here: that is for a device. */
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun QuestionOfTwoBehaves() {
    val heard = ArrayList<String>()
    val question = "Formula oxirigaça yozilmagan."
    Alive("QuestionOfTwoBehaves", {
        QuestionDialog(QuestionWords(question, "Tahrirlaş", "Formulasiz davom etiş"), { heard += "edit" }, { heard += "go on" }, { heard += "cancel" })
    }) { wrong ->
        fun said(what: String, vararg right: String, act: () -> Unit) { heard.clear(); act(); run(48); wrong.same(what, right.toList(), heard.toList()) }
        wrong.same("the buttons", listOf("Tahrirlaş", "Formulasiz davom etiş"), buttons())
        said("Tahrirlaş", "edit") { tap(place("Tahrirlaş")!!.center) }
        said("Formulasiz davom etiş", "go on") { tap(place("Formulasiz davom etiş")!!.center) }
        said("beside the dialog", "cancel") { tap(Offset(400f, 60f)) }
    }
}

/** A long message about an archive may be wider than half of the screen, and the next message is not, because of it. */
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun WideToastBehaves() {
    val toasts = ToastState()
    val text = "Arxiv töliq emas: ayrim fayllar yöq yoki oçilmasligi mumkin."
    Alive("WideToastBehaves", { ToastHost(toasts) }) { wrong ->
        fun share() = place(text)?.let { it.width / (360 * 2.625f) } ?: 0f
        toasts.show(text, ms = 6000, wide = true); run(48)
        if (share() < .75f) wrong += "a wide one takes ${share()} of the screen"
        toasts.show(text); run(48)
        if (share() !in .1f..0.5f) wrong += "a usual one takes ${share()} of the screen"
    }
}
