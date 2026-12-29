package uz.bitik.gallery.behaviour

import android.view.KeyEvent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.LocalDialogsInPlace
import uz.bitik.design.components.ForPreviews
import uz.bitik.gallery.largetext.Unseen
import uz.bitik.i18n.Lang
import uz.bitik.rules.viewer.Command
import uz.bitik.rules.viewer.Odd
import uz.bitik.rules.viewer.ShownCard
import uz.bitik.rules.viewer.Viewer
import uz.bitik.rules.viewer.ViewerFacts
import uz.bitik.rules.viewer.ViewerState
import uz.bitik.rules.viewer.saidOf
import uz.bitik.viewer.BarRoom
import uz.bitik.viewer.ViewerBottom
import uz.bitik.viewer.ViewerCard
import uz.bitik.viewer.ViewerTop

/** A [Viewer] whose state is drawn, and that notes what the page and the phone are told. */
private class Watched : Viewer.Screen<String> {
    var state by mutableStateOf(ViewerState())
    var lang by mutableStateOf(Lang.UZ)
    /** How large the letters are, which may change while a document is open. */
    var letters by mutableStateOf(1f)
    val told = ArrayList<String>()
    val viewer: Viewer<String> = Viewer(this)
    val room = BarRoom(viewer)
    /** The card on the screen. [keepsCard]: the page has not drawn yet what comes after it. */
    var card by mutableStateOf<ShownCard?>(null)
    var keepsCard = false
    var focusAsked by mutableStateOf(0)
    /** Tab: the key itself is not known here, there is no keyboard whose letters could be asked for. */
    lateinit var focus: FocusManager
    override fun show(state: ViewerState) { this.state = state; if (!keepsCard || state.card != null) card = state.card }
    /** The room under the bars, which is said by itself and not by a tap. */
    val rooms = ArrayList<String>()
    override fun tell(d: Long, command: Command) { (if (command is Command.Room) rooms else told) += "$d ${command.what} ${command.value}" }
    override fun file(token: String) = token
    override fun share(file: String) { told += "share $file" }
    override fun openWith(file: String) { told += "open $file" }
    override fun play(file: String) { told += "play $file" }
    override fun landscape(on: Boolean) { told += "landscape $on" }
    override fun night(on: Boolean) { told += "night $on" }
    override fun back() { told += "back" }
    override fun odd(what: Odd) { told += "$what" }
}

private const val REST = """"token":"t","tag":"PDF","fam":"pdf","meta":["PDF"],"edit":"open","rows":["find","rot","land","fav"]"""

/**
 * The bars and the windows of the viewer alive, over something that stands for the document: a tap on each does what the user means by it, and nothing of one document
 * is left when the next one comes. The rules themselves are `ViewerTest`'s; here is what lies between them and a finger. As [HomeBehaves].
 * In parts: a preview that takes more than a few seconds is given up.
 */
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerScreenBehaves() = Behaves("ViewerScreenBehaves") { screen, under -> screen.barsAndMenu(under) }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerFindBehaves() = Behaves("ViewerFindBehaves") { screen, _ -> screen.search() }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerCounterBehaves() = Behaves("ViewerCounterBehaves") { screen, _ -> screen.counter() }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerWindowsBehave() = Behaves("ViewerWindowsBehave") { screen, _ -> screen.aboutAndQuestions() }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerLowBarBehaves() = Behaves("ViewerLowBarBehaves") { screen, under -> screen.lowBar(under) }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerReadingBehaves() = Behaves("ViewerReadingBehaves") { screen, under -> screen.reading(under) }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerSheetsBehave() = Behaves("ViewerSheetsBehave") { screen, _ -> screen.manySheets() }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerToastBehaves() = Behaves("ViewerToastBehaves", machineTime = true) { screen, _ -> screen.toast(); screen.nextDocument() }

@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerCardBehaves() = Behaves("ViewerCardBehaves") { screen, under -> screen.card(under) }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerCardKeysBehave() = Behaves("ViewerCardKeysBehave") { screen, _ -> screen.cardKeys(); screen.cardOfBefore() }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun ViewerMediaCardBehaves() = Behaves("ViewerMediaCardBehaves") { screen, _ -> screen.mediaCard(); screen.lowCard() }

@OptIn(ForPreviews::class)
@Composable private fun Behaves(name: String, machineTime: Boolean = false, part: Hand.(screen: Living, under: () -> Int) -> Unit) {
    val view = LocalView.current
    Unseen({
        // a preview is drawn twice or more, and this runs each time: from the beginning
        val on = Watched()
        var under = 0
        val wrong = ArrayList<String>()
        val screen = Living(view, 945, 2100, machineTime) {
            // The theme alone is told that this is a preview: asked for larger letters, the renderer answers with the normal ones, and every preview after this one would get them (PhoneText.hold).
            val isPreview = LocalInspectionMode.current
            on.focus = LocalFocusManager.current
            CompositionLocalProvider(LocalInspectionMode provides true) { BitikTheme(dark = false, fontScale = on.letters) {
                CompositionLocalProvider(LocalDialogsInPlace provides true, LocalInspectionMode provides isPreview) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { under++ } })          // the document
                        on.card?.let { ViewerCard(it, on.state.facts?.isFull == true, on.lang, on.viewer, focusAsked = on.focusAsked, room = on.room) }          // without one it is out of sight in the app
                        ViewerTop(on.state, on.lang, on.viewer, room = on.room)
                        ViewerBottom(on.state, on.lang, on.viewer, room = on.room)
                    }
                }
            } }
        }
        screen.use { val hand = Hand(on, wrong); with(hand) { begin() }; hand.part(this) { under } }
        check(wrong.isEmpty()) { "${wrong.size} things are wrong:\n${wrong.joinToString("\n")}".also { System.err.println("$name: $it") } }
    }) {}
}

/** A finger on the screen of a document of twelve pages, and what it finds [wrong]. */
private class Hand(val on: Watched, val wrong: MutableList<String>) {
    val viewer get() = on.viewer
    fun <T> same(what: String, right: T, is_: T) { if (is_ != right) wrong += "$what: $is_, not $right" }
    fun facts(name: String = "a.pdf", more: String = "") = ViewerFacts.read("""{"name":"$name","pages":12,$REST$more}""")
    fun Living.said(what: String, vararg right: String, ms: Int = 400, act: () -> Unit) { on.told.clear(); act(); run(ms); same(what, right.toList(), on.told.toList()) }
    fun Living.tapped(text: String, vararg right: String) = said(text, *right) { place(text)?.let { tap(it.center) } ?: run { wrong += "«$text» is not there" } }
    fun Living.begin() { on.lang = Lang.UZ; viewer.started(); viewer.facts(1, facts()); run(400) }

    fun Living.barsAndMenu(under: () -> Int) {
        same("the bar", listOf("Orqaga", "Tahrirlaş", "Boşqa amallar"), buttons())
        tapped("Orqaga", "1 leave null"); tapped("Tahrirlaş", "1 row \"edit\"")
        val before = under()
        tap(Offset(400f, 1000f)); run(400)
        same("a tap on an empty place goes to the document", before + 1, under())

        // the menu: a row that stays, a row that opens a window, a row that opens the find bar
        tapped("Boşqa amallar"); same("the menu", 1, panes("Hujjat menyusi"))
        tapped("Çapga buriş", "1 row \"rot\""); same("the menu after turning", 1, panes("Hujjat menyusi"))
        tapped("Ekranni yotqiziş", "landscape true"); same("the switch", listOf("Switch Ekranni yotqiziş (on)"), choices())
        tapped("Sahifaga ötiş"); same("the menu after a row", 0, panes("Hujjat menyusi")); same("the number in the window", "1", typed())
        said("another page", "1 page 7") { type("7"); enter() }
        viewer.openMenu(); run(400)
        said("beside the menu") { tap(Offset(400f, 60f)) }; same("the menu after a tap beside it", 0, panes("Hujjat menyusi"))
        viewer.openMenu(); run(400); tapped("Tanlanganlarga qöşiş"); same("the name that is offered", "a", typed())
        said("its name", """1 name {"as":"add","text":"Ijara"}""") { type("Ijara"); enter() }

    }

    fun Living.search() {
        // the field has the focus, a letter is searched for when the fingers rest, Enter does not wait
        viewer.openMenu(); run(400)
        said("find", """1 find {"seq":1,"text":""}""") { tap(place("Hujjatdan qidiriş")!!.center) }
        if (!isTyping()) wrong += "the find field has not the focus"
        said("the first letters", ms = 160) { type("so"); run(160); type("soz") }
        said("the fingers rest", """1 find {"seq":2,"text":"soz"}""", ms = 48) {}
        viewer.found(1, 2, "done", 1, 17); run(32); same("the counter", 1, find("1 / 17").size)
        tapped("Keyingi", "1 step 1"); tapped("Oldingi", "1 step -1")
        said("Enter", "1 step 1") { enter() }
        said("Enter at once after a letter, and only one search", """1 find {"seq":3,"text":"sozl"}""") { type("sozl"); enter() }
        viewer.openMenu(); run(400); on.told.clear(); tap(place("Hujjatdan qidiriş")!!.center); run(400)          // with the bar open under the menu
        same("find a second time", listOf("""1 find {"seq":4,"text":"sozl"}"""), on.told.filter { " find " in it })
        if (!isTyping()) wrong += "the find field has not the focus the second time"
        same("the word, for a letter to take its place", "sozl", selected())
        said("Escape still held down from something else") { key(KeyEvent.KEYCODE_ESCAPE, repeat = 1) }; same("the find bar after that", 1, find("Keyingi").size)
        said("Escape", "1 findEnd null") { key(KeyEvent.KEYCODE_ESCAPE) }
        same("the find bar after Escape", 0, find("Keyingi").size)
    }

    fun Living.counter() {
        // the counter comes when the reader moves and goes by itself; its number is there for a screen reader all the time
        viewer.page(1, 8, true); run(400)
        tapped("8-sahifa, jami 12. Sahifaga ötiş"); same("the window of the counter", "8", typed())
        tapped("Bekor qiliş"); run(1600)          // 2.4 s after the tap on it, which is as good as another move
        same("the counter before its time is over", 1, find("8-sahifa, jami 12. Sahifaga ötiş").size)
        run(480)
        same("the counter after a while", 0, find("8-sahifa, jami 12. Sahifaga ötiş").size); same("its number", 1, find("8 / 12").size)
    }

    fun Living.aboutAndQuestions() {
        // about the file: the page is asked, and not waited for for ever
        viewer.openMenu(); run(400); tapped("Fayl haqida", "1 facts null"); same("before the answer", 0, find("Yopiş").size)
        run(1100); same("a page that does not answer", listOf("Nomi", "a.pdf", "Turi", "PDF"), texts().filter { it in setOf("Nomi", "a.pdf", "Turi", "PDF") }.takeLast(4))
        viewer.about(1, """[["Hajmi","2,4 KB"]]"""); run(48); same("the late answer", 1, find("2,4 KB").size)
        tapped("Yopiş")

        // the questions; a toast
        viewer.facts(1, facts(more = ""","ask":{"no":1,"q":"formula","of":""}""")); run(48)
        same("two answers", 0, find("Bekor qiliş").size); tapped("Formulasiz davom etiş", """1 answer {"no":1,"value":"drop"}""")
        viewer.facts(1, facts(more = ""","ask":{"no":2,"q":"unsaved","of":"close"}""")); run(48)
        tapped("Saqlaş", """1 answer {"no":2,"value":"save"}""")
        viewer.facts(1, facts(more = ""","ask":{"no":3,"q":"unsaved","of":"close"}""")); run(48)
        tapped("Bekor qiliş", """1 answer {"no":3,"value":"keep"}""")
        // another question comes while the finger is on the answer to this one
        viewer.facts(1, facts(more = ""","ask":{"no":4,"q":"formula","of":""}""")); run(48)
        said("a finger held down while the question changes") {
            tap(place("Formulasiz davom etiş")!!.center) { viewer.facts(1, facts(more = ""","ask":{"no":5,"q":"unsaved","of":"open"}""")); run(48) }
        }
        same("the question that came", 1, find("Saqlamasdan çiqiş").size); tapped("Bekor qiliş", """1 answer {"no":5,"value":"keep"}""")
    }

    /** What the page was last told of the room under the bars: top, find, foot, read. */
    private fun room() = on.rooms.last().substringAfter("room ").let { s -> Regex("[0-9.]+").findAll(s).map { it.value.toDouble() }.toList() }
    /** A finger as MainActivity sends it: past all bars first, then to what lies there. */
    private fun Living.finger(at: Offset) { on.room.fingerAt(at.x, at.y); tap(at) }

    fun Living.lowBar(under: () -> Int) {
        // a text: each button says its own; the counter's place is above the bar, and beside the buttons the bar itself takes the finger
        fun text(seg: String) = viewer.facts(2, facts("a.json", ""","foot":{"seg":[$seg]}""")).also { run(48) }
        text("""["pretty",true],["raw",false],["wrap",false],["copy",false]""")
        same("the choices", listOf("RadioButton Çiroyli (on)", "RadioButton Asl", "Switch Qatorni öraş"), choices().filter { "Tab " !in it })
        tapped("Asl", """2 foot "raw""""); tapped("Qatorni öraş", """2 foot "wrap""""); tapped("Nusxa", """2 foot "copy"""")
        text("""["pretty",false],["raw",true],["wrap",true],["copy",false]"""); tapped("Çiroyli", """2 foot "pretty"""")
        val high = room()[2]; same("a bar of some height", true, high in 30.0..70.0)
        val foot = 2100 - high * 2.625; viewer.page(2, 3, true); run(400)
        val counter = place("3-sahifa, jami 12. Sahifaga ötiş"); same("the counter stands on the bar", true, counter != null && counter.bottom <= foot && counter.bottom > foot - 80)
        var before = under(); tap(Offset(940f, 2090f)); run(400); same("a finger on the bar beside its buttons", before, under())
        before = under(); tap(Offset(60f, foot.toFloat() - 60)); run(400); same("a finger above the bar goes to the document", before + 1, under())
        // full screen takes the bar away, and the room that was said stays; the next document begins with another one
        viewer.facts(2, facts("a.json", ""","full":true,"foot":{"seg":[["wrap",false],["copy",false]]}""")); run(48); same("full screen", 0, find("Nusxa").size); same("the room in full screen", high, room()[2])
        on.rooms.clear(); viewer.facts(3, facts("b.html", ""","foot":{"seg":[["view",true],["src",false]]}""")); run(48)
        same("the room of the next document begins at nothing", true, on.rooms.any { """"foot":0,""" in it }); same("and is said again", true, room()[2] > 30)
        same("a web page", listOf("RadioButton Sahifa (on)", "RadioButton Kod"), choices()); tapped("Kod", """3 foot "src"""")
        viewer.facts(3, facts("b.html", ""","foot":{"seg":[["view",false],["src",true]]}""")); run(48); tapped("Sahifa", """3 foot "view"""")
        // a workbook
        viewer.facts(4, facts("c.xlsx", ""","foot":{"tabs":["Yanvar","Fevral"],"at":0}""")); run(48); same("the sheets", listOf("Tab Yanvar (on)", "Tab Fevral"), choices()); tapped("Fevral", "4 tab 1")
        viewer.facts(4, facts("c.xlsx", ""","foot":{"tabs":["Yanvar"],"at":0}""")); run(48); same("one sheet", emptyList(), choices())
        viewer.facts(5, facts("d.pdf")); run(48); same("a document without a bar", emptyList(), choices())
    }

    fun Living.reading(under: () -> Int) {
        fun word(size: Int = 100, preview: Int = 0, mode: String = "read", more: String = "") = viewer.facts(2, facts("a.docx", ""","read":{"mode":"$mode","size":$size,"modes":true,"busy":false,"preview":$preview}$more""")).also { run(48) }
        word(); same("the view", listOf("RadioButton Öqiş (on)", "RadioButton Sahifa"), choices())
        tapped("Sahifa", """2 read {"mode":"page"}"""); word(mode = "page"); tapped("Öqiş", """2 read {"mode":"read"}"""); word()
        fun aa() = checkNotNull(place("Matn ölçami")) { "no Aa: ${buttons()}" }.center
        // "Aa" opens the sizes and closes them, and the finger that goes down on it does not close them first
        finger(aa()); run(400); same("the sizes", 1, find("100%").size); tapped("Kattaroq matn", """2 read {"step":1}"""); tapped("Kiçikroq matn", """2 read {"step":-1}""")
        finger(place("100%")!!.center); run(400); same("the sizes after a finger on them", 1, find("100%").size)
        finger(aa()); run(400); same("the sizes after Aa", 0, find("100%").size)
        // beside them a finger closes them and is the document's all the same
        finger(aa()); run(400); val before = under(); on.room.fingerAt(400f, 900f); run(48); same("a finger beside the sizes, while it is still down", 0, find("100%").size)
        tap(Offset(400f, 900f)); run(400); same("it is the document's too", before + 1, under())
        // the ends of the row of sizes
        word(size = 150); viewer.sizes(); run(400); same("the largest", listOf("Kattaroq matn (off)"), buttons().filter { "(off)" in it }); viewer.touched(); word(size = 85); viewer.sizes(); run(400)
        same("the smallest", listOf("Kiçikroq matn (off)"), buttons().filter { "(off)" in it }); viewer.touched(); word()
        // two fingers on the document: the size that they reach, before the document has it
        word(preview = 130); run(400); same("the size under the fingers", 1, find("130%").size); word(size = 130); same("and when they have let go", 1, find("130%").size); viewer.touched(); run(400); word(size = 130)
        // away while somebody types, and in full screen
        viewer.openFind(); run(400); if (!isTyping()) wrong += "the find field has not the focus"
        same("the reading buttons while somebody types", emptyList(), choices()); key(KeyEvent.KEYCODE_ESCAPE); run(400); same("and after it", 2, choices().size)
        word(more = ""","full":true"""); same("and in full screen", emptyList(), choices())
        // with a bar under them they stand on it, and are read before it
        word(more = ""","foot":{"tabs":["Yanvar","Fevral"],"at":0}"""); same("in the order in which they are read", listOf("RadioButton Öqiş (on)", "RadioButton Sahifa", "Tab Yanvar (on)", "Tab Fevral"), choices())
        same("the buttons stand on the bar", true, place("Sahifa")!!.bottom < place("Yanvar")!!.top)
    }

    fun Living.manySheets() {
        fun book(d: Long, count: Int, at: Int = 0) = viewer.facts(d, facts("a.xlsx", ""","foot":{"tabs":[${(1..count).joinToString(",") { "\"Varaq $it\"" }}],"at":$at}"""))
        fun ms(what: () -> Unit): Long { val t = System.nanoTime(); what(); return (System.nanoTime() - t) / 1_000_000 }
        book(2, 6); run(48); book(3, 6); val few = ms { frame() }
        book(4, 1000); val many = ms { frame() }; book(4, 1000, 1); val other = ms { frame() }
        System.err.println("ViewerSheetsBehave: first frame of 6 sheets $few ms, of 1000 sheets $many ms, another sheet of 1000 $other ms")
        run(48); tapped("Varaq 3", "4 tab 2")
        // only those in reach are there, whatever the row is drawn to; the last one is where all the others leave it
        fun there() = choices().size
        if (there() !in 8..60) wrong += "of a thousand tabs ${there()} are there"
        val foot = place("Varaq 3")!!.center.y
        repeat(8) { drag(Offset(900f, foot), Offset(60f, foot)); if (choices().none { c -> place(c.removePrefix("Tab ").removeSuffix(" (on)"))!!.let { it.left <= 60 && it.right > 0 } }) wrong += "a hole in the row after ${it + 1} times" }
        if (find("Varaq 1").isNotEmpty() || there() !in 8..60) wrong += "after drawing it along ${there()} are there, the first one too: ${find("Varaq 1").isNotEmpty()}"
        val seen = choices().map { it.removePrefix("Tab ").removeSuffix(" (on)") }.first { place(it)!!.left > 200 }
        tapped(seen, "4 tab ${seen.removePrefix("Varaq ").toInt() - 1}")
        // the row is drawn to its end and the letters become smaller: it is still as far along as the longer row was, when it is asked which tabs are in reach
        on.letters = 2f; book(5, 100); run(48); var times = 0
        fun last() = place("Varaq 100")
        while ((last()?.right ?: 2000f) > 945 && times++ < 60) drag(Offset(900f, foot), Offset(60f, foot))
        same("the row is drawn to its end", true, (last()?.right ?: 2000f) <= 945); val large = last()?.width ?: 0f
        on.letters = 1f; run(48); same("the last tab, when the letters are smaller", true, last()?.let { it.left < 945 && it.right > 0 && it.width < large })
    }

    fun Living.toast() {
        // a toast is said again in another language, and does not begin its time again. It looks at the machine's clock, so here the machine waits
        viewer.say(1, saidOf("Tanlanganlardan olib taşlandi", "{}"), "", 1500, false); run(48)
        Thread.sleep(1000); on.lang = Lang.RU; run(48)
        same("the toast in Russian", 1, find("Убрано из избранного").size); same("and not in Uzbek any more", 0, find("Tanlanganlardan olib taşlandi").size)
        Thread.sleep(700); run(600); same("the toast after its time", 0, find("Убрано из избранного").size)
        on.lang = Lang.UZ; run(48)
        viewer.say(2, saidOf("Tanlanganlardan olib taşlandi", "{}"), "undo", 60_000, false); run(48)
        tapped("Qaytariş", "0 undo 2"); same("the toast after it", 0, find("Tanlanganlardan olib taşlandi").size)
    }

    /** Beside every card, on the desk. */
    private val beside = Offset(20f, 1900f)
    private fun Living.card(d: Long, acts: String, is_: String = "card", full: Boolean = false, drawn: Boolean = true) = viewer.facts(d, ViewerFacts.read("""{"name":"a.bin","token":"t","tag":"BIN","full":$full,"rows":["save"],"place":{"is":"$is_","says":[["Bu turdagi faylni içida körsatib bölmaydi.",{}]],"size":"2,4 KB","acts":[$acts]}}""")).also { if (drawn) run(48) }
    private fun Living.of(card: Boolean) = buttons().filter { (it in setOf("Orqaga", "Boşqa amallar")) != card }

    fun Living.card(under: () -> Int) {
        val before = under(); val all = listOf("Qurilmaga saqlaş", "Telefon pleyerida oçiş", "Boşqa ilovada oçiş", "Ulaşiş")
        card(2, """"save","play","with","share""""); same("the buttons of the card", all, of(card = true)); same("the bar is there too", 2, of(card = false).size)
        for ((text, does) in all.zip(listOf("2 row \"save\"", "play t", "open t", "share t"))) tapped(text, does)
        said("a tap beside the card", "2 full true") { tap(beside) }; said("two of them") { tap(beside); run(80); tap(beside, later = 100) }
        said("a tap on the card") { tap(place("a.bin")!!.center) }; same("the page under it hears nothing", before, under())
        // full screen: the card begins where the bar was
        val at = place("a.bin")!!.top; card(2, """"with"""", full = true); same("how much higher it is in full screen", room()[0] * 2.625, (at - place("a.bin")!!.top).toDouble().let { if (kotlin.math.abs(it - room()[0] * 2.625) <= 1) room()[0] * 2.625 else it })
        said("a tap brings the bar back", "2 full false") { tap(beside) }
    }

    fun Living.cardKeys() {
        // the keys are the document's, and no button has the focus until somebody goes to it
        card(2, """"with","share""""); on.focusAsked = 1; run(48); same("the focus at first", null, focusedText())
        said("Enter with nothing chosen") { key(KeyEvent.KEYCODE_ENTER) }; said("Escape", "back") { key(KeyEvent.KEYCODE_ESCAPE) }
        on.focus.moveFocus(FocusDirection.Next); run(48); same("Tab", "Boşqa ilovada oçiş", focusedText()); said("Enter", "open t") { key(KeyEvent.KEYCODE_ENTER) }
        on.focus.moveFocus(FocusDirection.Next); run(48); same("Tab again", "Ulaşiş", focusedText())
        on.focus.moveFocus(FocusDirection.Previous); on.focus.moveFocus(FocusDirection.Previous); run(48); same("back past the first button there is no stop that nobody sees", true, focusedText().let { it != null && it != "Boşqa ilovada oçiş" })
        on.focusAsked = 2; run(48); same("the keys are the document's again", null, focusedText())
    }

    fun Living.cardOfBefore() {
        // the next document is here, and the page has not drawn it: the card is there and does nothing any more
        on.keepsCard = true; viewer.facts(3, facts("b.pdf")); run(48); same("the card stays", 1, find("Ulaşiş").size)
        tapped("Ulaşiş"); tapped("Boşqa ilovada oçiş"); said("beside the card of before") { tap(beside) }
        card(4, """"share""""); same("the next card takes its place", listOf("Ulaşiş"), of(card = true)); tapped("Ulaşiş", "share t"); on.keepsCard = false
        said("the next file has the same button, and comes while the finger is still down on this one's") { tap(place("Ulaşiş")!!.center) { card(6, """"share"""", drawn = false) } }
        viewer.facts(7, facts("c.pdf")); run(48); same("no card", 0, find("Ulaşiş").size)
    }

    fun Living.mediaCard() {
        // a sound that another screen plays: both buttons play it, and the card itself is as good as the desk
        card(5, """"play"""", is_ = "media"); same("the buttons of a sound", listOf("Ijro etiş", "Ijro etiş"), of(card = true))
        for (one in find("Ijro etiş")) said("play", "play t") { tap(one.boundsInRoot.center) }
        said("a tap on its card", "5 full true") { tap(place("a.bin")!!.center) }
    }

    fun Living.lowCard() {
        // large letters on a low screen: the last button is reached by drawing the card along
        on.letters = 2f; card(6, """"save","play","with","share""""); turn(2100, 945); run(48)
        same("the last button is out of sight", true, (place("Ulaşiş")?.top ?: 9999f) >= 945 || place("Ulaşiş")!!.height < 60)
        repeat(8) { drag(Offset(1000f, 800f), Offset(1000f, 300f)); run(320) }
        tapped("Ulaşiş", "share t"); turn(945, 2100); on.letters = 1f
    }

    fun Living.nextDocument() {
        // the next document: nothing is left of this one, not even a menu that slides out
        viewer.openFind(); run(48); viewer.openMenu(); run(400)
        viewer.facts(2, facts("b.pdf")); frame()
        same("the menu of the document before", 0, panes("Hujjat menyusi")); same("its find bar", 0, find("Keyingi").size); same("its name", 0, find("a.pdf").size); same("the new name", 1, find("b.pdf").size)
        viewer.facts(2, facts("b.pdf", ""","full":true""")); run(48); same("full screen", emptyList(), buttons())
        viewer.facts(3, null); run(48); same("a document of which nothing is known", listOf("Orqaga"), buttons()); tapped("Orqaga", "3 leave null")
    }
}
