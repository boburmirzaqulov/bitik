package uz.bitik.rules.viewer

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import uz.bitik.i18n.Lang
import uz.bitik.rules.shownName

/** The bars over a document: in every order in which the page speaks and the user taps. What both sides have written down together is in [ViewerFixtureTest]. */
class ViewerTest {
    private val did = ArrayList<String>()
    private var state = ViewerState()
    private var isThere = true
    private val viewer = viewer(all = true)
    private fun viewer(all: Boolean) = Viewer(object : Viewer.Screen<String> {
        override fun show(state: ViewerState) { this@ViewerTest.state = state }
        override fun tell(d: Long, command: Command) { did += "$d ${command.what} ${command.value}" }
        override fun file(token: String) = if (isThere) "<$token>" else null
        override fun share(file: String) { did += "share $file" }
        override fun openWith(file: String) { did += "with $file" }
        override fun play(file: String) { did += "play $file" }
        override fun landscape(on: Boolean) { did += "landscape $on" }
        override fun night(on: Boolean) { did += "night $on" }
        override fun back() { did += "back" }
        override fun odd(what: Odd) { did += "odd $what" }
    }, all)
    private fun did(vararg what: String) { assertEquals(what.toList(), did); did.clear() }

    private fun facts(name: String = "a.pdf", more: String = "") = """{"name":"$name","token":"$name","rows":["find","rot","land","night","fav","name","save"],"pages":9$more}"""
    private fun Viewer<String>.facts(d: Long, json: String) = facts(d, ViewerFacts.read(json))
    private fun Viewer<String>.say(no: Long, key: String, vars: String, action: String, ms: Int, wide: Boolean) = say(no, saidOf(key, vars), action, ms, wide)
    private fun Viewer<String>.row(row: ViewerRow) { openMenu(); tap(row) }

    @Test fun `what is shared is what the bar says`() {
        viewer.facts(1, facts("a.pdf")); viewer.row(ViewerRow.SHARE); did("share <a.pdf>")
        viewer.openMenu(); viewer.facts(2, facts("b.pdf")); viewer.tap(ViewerRow.SHARE); did()          // the menu was of the other one
        viewer.row(ViewerRow.OPEN_WITH); did("with <b.pdf>")
        viewer.facts(2, facts("b.pdf", ""","token":"later"""")); viewer.row(ViewerRow.SHARE); did("share <later>")
        viewer.facts(3, "broken"); viewer.row(ViewerRow.SHARE); did("odd FACTS")
    }

    @Test fun `a file that this screen was never given cannot be shared`() {
        isThere = false
        viewer.facts(1, facts()); assertTrue(ViewerRow.SHARE !in state.rows && ViewerRow.OPEN_WITH !in state.rows)
        viewer.row(ViewerRow.SHARE); viewer.row(ViewerRow.OPEN_WITH); did()
        isThere = true
        viewer.facts(2, facts(more = ""","token":""""")); assertTrue(ViewerRow.SHARE !in state.rows)          // from an archive
    }

    private fun card(acts: String = "\"save\",\"play\",\"with\",\"share\"", says: String = "[\"Rasmni oçib bölmadi.\",{}]") = ""","place":{"is":"card","says":[$says],"size":"1 KB","acts":[$acts]}"""

    @Test fun `the card does what its buttons say, for its own document only`() {
        viewer.facts(1, facts("a.mp4", card())); assertEquals(CardButton.entries, state.card!!.buttons)
        for (b in CardButton.entries) viewer.tap(1, b); did("1 row \"save\"", "play <a.mp4>", "with <a.mp4>", "share <a.mp4>")
        viewer.openMenu(); viewer.tap(1, CardButton.SHARE); did(); viewer.back()          // the window lies over it
        viewer.facts(2, facts("b.mp4", card("\"with\""))); viewer.tap(1, CardButton.OPEN_WITH); viewer.tap(2, CardButton.SHARE); did()
        viewer.tap(2, CardButton.OPEN_WITH); did("with <b.mp4>")
        viewer.facts(2, facts("b.mp4")); assertNull(state.card, "the document came after all"); viewer.tap(2, CardButton.OPEN_WITH); did()
        for (end in listOf(viewer::closed, viewer::started, { viewer.facts(9, "") })) { viewer.facts(8, facts(more = card())); assertTrue(state.card != null); end(); assertNull(state.card); viewer.tap(state.d, CardButton.SAVE); did.clear(); viewer.started() }
    }

    @Test fun `a button of the card that could do nothing is not there`() {
        isThere = false
        viewer.facts(1, facts(more = card())); assertEquals(listOf(CardButton.SAVE), state.card!!.buttons)
        isThere = true
        viewer.facts(2, facts(more = card() + ""","rows":["fav"]""")); assertEquals(CardButton.entries - CardButton.SAVE, state.card!!.buttons)
        // what is there to be played, and cannot be: the page's own card stays in sight
        fun media(token: String) = facts(more = ""","token":"$token","place":{"is":"media","says":[["telefon pleyerida oçiladi",{}]],"acts":["play"]}""")
        viewer.facts(3, media("")); assertNull(state.card); viewer.facts(3, media("t")); assertEquals(listOf(CardButton.PLAY), state.card!!.buttons)
    }

    @Test fun `where the bars are the page's, so is the card`() {
        val parts = viewer(all = false); parts.facts(1, facts(more = card())); assertNull(parts.state.card); parts.tap(1, CardButton.SHARE); did()
    }

    @Test fun `the screen that lies on its side goes back with its document`() {
        var d = 1L
        for (end in listOf({ viewer.facts(state.d + 1, facts()) }, { viewer.facts(state.d + 1, "") }, viewer::closed, viewer::started)) {
            d += 10; viewer.facts(d, facts()); viewer.row(ViewerRow.LANDSCAPE)
            did("landscape true"); assertEquals(Window.Menu, state.window); assertTrue(state.isOn(ViewerRow.LANDSCAPE))
            end(); assertTrue("landscape false" in did); assertTrue(!state.isLandscape); did.clear()
        }
    }

    @Test fun `night is asked for the other way round than the page says it is`() {
        viewer.facts(1, facts()); viewer.row(ViewerRow.NIGHT); did("night true")
        viewer.facts(1, facts(more = ""","on":["night"]""")); viewer.tap(ViewerRow.NIGHT); did("night false")
    }

    @Test fun `a window goes when the document has nothing for it any more`() {
        viewer.facts(1, facts()); viewer.openPage(); viewer.facts(1, facts(more = ""","pages":0""")); assertNull(state.window)
        viewer.facts(1, facts()); viewer.row(ViewerRow.FAVOURITE); assertEquals(Window.Name(true), state.window)
        viewer.facts(1, facts(more = ""","on":["fav"]""")); assertNull(state.window, "it is one already")          // done on another screen
        viewer.row(ViewerRow.NAME); viewer.facts(1, facts(more = ""","rows":["fav"]""")); assertNull(state.window)
        viewer.facts(1, facts()); viewer.openFind(); did.clear(); viewer.facts(1, facts(more = ""","rows":[]""")); assertNull(state.find); did("1 findEnd null")
        viewer.facts(1, facts(more = ""","ask":{"no":1,"q":"unsaved","of":"close"}""")); viewer.facts(1, facts()); assertNull(state.window); did()
    }

    @Test fun `Back closes one thing at a time, and leaves full screen once`() {
        viewer.facts(1, facts()); viewer.openFind(); viewer.openMenu(); viewer.facts(1, facts(more = ""","full":true""")); did.clear()
        assertTrue(viewer.back()); assertNull(state.window); assertTrue(state.find != null); did()
        assertTrue(viewer.back()); assertNull(state.find); did("1 findEnd null")
        assertTrue(viewer.back()); did("1 full false")
        assertTrue(!viewer.back()); did()          // the page has not said yet that it did; the second Back is for the document
        viewer.facts(1, facts()); viewer.facts(1, facts(more = ""","full":true""")); assertTrue(viewer.back()); did("1 full false")
    }

    @Test fun `the word is kept for the next document, its hits are not`() {
        viewer.facts(1, facts()); viewer.openFind(); viewer.type("qaror"); viewer.enter(); viewer.found(1, 2, "done", 1, 5); did.clear()
        viewer.type("qarori"); viewer.enter(); did("1 find {\"seq\":3,\"text\":\"qarori\"}")          // typed since: not the next hit
        viewer.found(1, 3, "done", 0, 0); viewer.enter(); did()
        viewer.enter(); viewer.found(1, 3, "done", 1, 1); viewer.enter(); did("1 step 1")          // the only one, and the reader has scrolled away from it
        viewer.facts(2, facts()); assertNull(state.find); viewer.openFind(); did("2 find {\"seq\":4,\"text\":\"qarori\"}"); assertNull(state.find!!.found)
    }

    @Test fun `asked for again, the find bar looks for its word again`() {
        viewer.facts(1, facts()); viewer.openFind(); viewer.openFind(); assertEquals(FindBar(1, "", null, calls = 2), state.find); did("1 find {\"seq\":1,\"text\":\"\"}")          // nothing to look for
        viewer.type("a"); viewer.search(); viewer.found(1, 2, "done", 3, 5); did.clear()
        viewer.openMenu(); viewer.tap(ViewerRow.FIND); assertEquals(FindBar(3, "a", null, calls = 3), state.find); did("1 find {\"seq\":3,\"text\":\"a\"}")
        viewer.closed(); viewer.facts(2, facts()); viewer.openFind(); assertEquals(1, state.find!!.calls)
    }

    @Test fun `the find bar is not opened where nobody sees it`() {
        viewer.facts(1, facts(more = ""","full":true""")); viewer.key(1, "find"); did("1 full false", "1 find {\"seq\":1,\"text\":\"\"}"); viewer.key(1, "find"); did()
        viewer.facts(1, facts()); viewer.openFind(); did()
    }

    @Test fun `a tap answers the question in which it was made, and closes no other window`() {
        fun asks(no: Long, more: String) = facts(more = ""","pages":3,"ask":{"no":$no,$more}""")
        viewer.facts(1, asks(1, "\"q\":\"formula\",\"of\":\"\"")); val first = state.window!!
        viewer.facts(1, asks(2, "\"q\":\"unsaved\",\"of\":\"open\"")); val second = state.window!!
        viewer.answer(1, Ask.Answer.DROP); viewer.answer(1, Ask.Answer.KEEP); viewer.close(first); viewer.close(Window.Menu); did(); assertEquals(second, state.window)
        viewer.answer(2, Ask.Answer.DROP); did("1 answer {\"no\":2,\"value\":\"drop\"}"); assertNull(state.window)
        viewer.facts(1, asks(3, "\"q\":\"unsaved\",\"of\":\"open\"")); viewer.close(state.window!!); did("1 answer {\"no\":3,\"value\":\"keep\"}")
        viewer.openPage(); viewer.close(Window.Menu); viewer.close(second); assertEquals(Window.GoToPage, state.window); viewer.close(Window.GoToPage); assertNull(state.window); did()
        viewer.row(ViewerRow.ABOUT); val asked = state.window!!; viewer.about(1, "[[\"a\",\"b\"]]"); viewer.close(asked); assertNull(state.window)
    }

    @Test fun `a toast outlives its document, not the page`() {
        viewer.facts(1, facts()); viewer.say(1, "Tanlanganlardan olib taşlandi", "{}", "undo", 5000, false); viewer.facts(2, facts())
        assertEquals("Removed from favourites", state.toast!!.said.text(Lang.EN)); viewer.undo(2); did(); viewer.undo(1); viewer.undo(1); did("0 undo 1"); assertNull(state.toast)
        viewer.say(1, "Nusxa olindi", "{}", "", 3000, false); assertNull(state.toast, "late")
        viewer.say(2, "Bu matn ilovaniki emas", "{}", "", 3000, false); assertNull(state.toast); did("odd WORDS")
        viewer.say(3, "Bu ham emas", "{}", "", 3000, false); viewer.say(3, "Nusxa olindi", "{}", "", 3000, false); assertNull(state.toast); did()          // the journal is not theirs to fill
        viewer.say(4, "«{s}» saqlandi", "{\"s\":\"a\\u202Eb\"}", "", 3000, true); assertEquals("«ab» saqlandi", state.toast!!.said.text(Lang.UZ)); assertTrue(state.toast!!.isWide)
        viewer.undo(4); did(); viewer.toastIsOver(1); assertTrue(state.toast != null); viewer.toastIsOver(4); assertNull(state.toast)
        for (end in listOf(viewer::closed, viewer::started)) { viewer.facts(7, facts()); viewer.say(9, "Nusxa olindi", "{}", "", 3000, false); assertTrue(state.toast != null); end(); assertNull(state.toast); viewer.started() }
    }

    @Test fun `a toast without a document is Home's, where there is one`() {
        viewer.facts(1, facts()); viewer.closed(); viewer.say(1, "Tanlanganlarga qöşildi", "{}", "", 3000, false); assertNull(state.toast)
        viewer.facts(2, facts()); assertNull(state.toast, "over a document that it has nothing to do with")
        viewer(all = false).say(1, "Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing.", "{}", "", 3000, false); assertTrue(state.toast != null)
    }

    @Test fun `what cannot be read is told once`() {
        viewer.facts(1, "broken"); viewer.facts(1, "broken"); did("odd FACTS"); viewer.facts(1, facts()); viewer.facts(1, "broken"); did()
        viewer.facts(2, "broken"); did("odd FACTS"); viewer.started(); viewer.facts(2, "broken"); did("odd FACTS")
        for (no in 1L..2L) viewer.say(no, "Bunday yozuv yöq", "{}", "", 3000, false); did("odd WORDS")
        viewer.started(); viewer.say(1, "Bunday yozuv yöq", "{}", "", 3000, false); did("odd WORDS")          // a page of its own, and possibly another fault
    }

    /** The field searches by itself a moment after the last letter, whatever was opened meanwhile. */
    @Test fun `a search that comes late closes no window`() {
        viewer.facts(1, facts(more = ""","pages":3""")); viewer.openFind(); viewer.type("a"); viewer.openMenu(); viewer.search(); assertEquals(Window.Menu, state.window); viewer.back()
        viewer.type("b"); viewer.facts(1, facts(more = ""","ask":{"no":1,"q":"unsaved","of":"close"}""")); did.clear()
        viewer.search(); assertTrue(state.window is Window.Question && state.find?.asked == "b"); did("1 find {\"seq\":3,\"text\":\"b\"}")
        viewer.back(); did("1 answer {\"no\":1,\"value\":\"keep\"}")
        viewer.openMenu(); viewer.openFind(); assertNull(state.window, "Ctrl+F with the find bar open")
    }

    @Test fun `a number that no page can count to is none`() {
        for (d in listOf(Long.MIN_VALUE, -1, 0, NUMBER_MAX + 1, Long.MAX_VALUE)) { viewer.facts(d, facts()); assertEquals(0, state.d) }
        viewer.facts(NUMBER_MAX, facts()); assertEquals(NUMBER_MAX, state.d); viewer.closed(); viewer.facts(NUMBER_MAX, facts()); assertEquals(0, state.d); viewer.started(); viewer.facts(1, facts()); assertEquals(1, state.d)
    }

    @Test fun `nothing is left over for the next document or the next page`() {
        val asks = facts(more = ""","ask":{"no":1,"q":"unsaved","of":"close"}""")
        viewer.facts(1, asks); viewer.answer(1, Ask.Answer.DROP); viewer.facts(1, asks); assertNull(state.window)
        viewer.started(); viewer.facts(1, asks); assertTrue(state.window is Window.Question, "the new page counts from 1 again, and would wait for ever"); viewer.back(); did.clear()
        for (next in listOf({ viewer.facts(2, facts()) }, { viewer.closed(); viewer.facts(3, facts()) })) {
            viewer.openFind(); viewer.typing(true); assertTrue(state.isTyping); next(); assertTrue(!state.isTyping); viewer.openFind(); assertTrue(!state.isTyping, "the new field has not the focus yet")
        }
        viewer.typing(true); viewer.closed(); viewer.typing(false); viewer.typing(true); assertEquals(ViewerState(), state, "the field loses the focus as it goes; without a find bar there is none"); did.clear()
        val full = facts(more = ""","full":true""")
        viewer.facts(4, full); viewer.back(); viewer.facts(5, full); did.clear(); assertTrue(viewer.back(), "full screen of the file before was being left, not of this one"); did("5 full false")
    }

    @Test fun `the sizes open under pinching fingers and close at the next finger`() {
        fun reading(preview: Int, mode: String = "read") = facts(more = ""","read":{"mode":"$mode","size":130,"modes":true,"busy":false,"preview":$preview}""")
        viewer.facts(1, reading(0)); assertTrue(!state.hasSizes); viewer.size(1); did()
        viewer.facts(1, reading(115)); assertTrue(state.hasSizes); viewer.facts(1, reading(0)); assertTrue(state.hasSizes)
        viewer.size(1); viewer.size(2); did("1 read {\"step\":1}")
        viewer.touched(); assertTrue(!state.hasSizes)
        viewer.facts(1, reading(0, "page")); viewer.sizes(); did("1 read {\"mode\":\"read\"}"); assertTrue(state.hasSizes); viewer.sizes(); did(); assertTrue(!state.hasSizes)
    }

    @Test fun `the bar at the bottom and the reading buttons are there when they are of use`() {
        fun sheets(names: String, more: String = "") = facts(more = ""","foot":{"tabs":[$names],"at":0},"read":{"mode":"read","size":100,"modes":true}$more""")
        viewer.facts(1, sheets("\"a\"")); assertNull(state.foot, "one sheet"); assertTrue(state.reading != null)
        viewer.facts(1, sheets("\"a\",\"b\"")); assertEquals(Foot.Sheets(listOf("a", "b"), 0), state.foot)
        viewer.openFind(); assertTrue(state.reading != null); viewer.typing(true); assertNull(state.reading, "the keyboard is there too"); assertTrue(state.foot != null)
        viewer.facts(1, sheets("\"a\",\"b\"")); assertNull(state.reading, "newer facts change nothing of that"); viewer.typing(false); assertTrue(state.reading != null)
        viewer.typing(true); viewer.closeFind(); assertTrue(state.reading != null); viewer.openFind(); viewer.typing(true)
        viewer.facts(1, sheets("\"a\",\"b\"", ""","rows":[]""")); assertTrue(state.reading != null, "the find bar has gone, and the field with it")
        viewer.facts(1, sheets("\"a\",\"b\"", ""","full":true""")); assertNull(state.foot); assertNull(state.reading)
        viewer.facts(1, facts(more = ""","foot":{"seg":[["copy",false]]}""")); assertEquals(Foot.Buttons(listOf(FootButton.COPY to false)), state.foot); assertNull(state.reading)
    }

    @Test fun `what is not in the bar cannot be tapped`() {
        viewer.facts(1, facts(more = ""","foot":{"tabs":["a","b"],"at":0}"""))
        viewer.sheet(2); viewer.sheet(-1); viewer.tap(FootButton.RAW); viewer.mode(ReadMode.PAGE); viewer.sizes(); viewer.edit(); did()
        viewer.sheet(1); did("1 tab 1")
        viewer.facts(1, facts(more = ""","foot":{"seg":[["raw",false]]},"edit":"cells"""")); viewer.tap(FootButton.PRETTY); did(); viewer.tap(FootButton.RAW); viewer.edit(); did("1 foot \"raw\"", "1 row \"edit\"")
    }

    @Test fun `about the file, from a page that is late or busy`() {
        viewer.facts(1, facts()); viewer.row(ViewerRow.ABOUT); did("1 facts null"); viewer.aboutIsLate(); assertEquals(Window.About(null, isLate = true), state.window)
        viewer.about(1, "[[\"Nomi\",\"a.pdf\"]]"); assertEquals(Window.About(listOf("Nomi" to "a.pdf")), state.window)
        viewer.language(); did("1 facts null"); viewer.about(1, "false"); assertEquals(Window.About(listOf("Nomi" to "a.pdf"), isLate = true), state.window)
        viewer.facts(2, facts()); viewer.row(ViewerRow.ABOUT); viewer.about(1, "[[\"Nomi\",\"b.pdf\"]]"); assertEquals(Window.About(null), state.window)
    }

    @Test fun `the room of the bars is for every page, and only where they are native`() {
        val room = Command.Room(57.0, 49.0, 0.0, 0.0)
        viewer.ready(); did(); viewer.room(room); viewer.room(room); did("0 room ${room.value}"); viewer.started(); did(); viewer.ready(); did("0 room ${room.value}")
        viewer(all = false).room(room); did()
    }

    @Test fun `a name in one line that says what it is`() {
        assertEquals("invoiceexe.pdf", shownName("invoice\u202Eexe.pdf")); assertEquals("a b c", shownName("a\nb\u2029c")); assertEquals("ab", shownName("a\u0000\u200F\u061C\u009Fb"))
        val same = "Oʻzbek — «şartnoma» 😀.docx"; assertTrue(same === shownName(same))
        assertEquals("x".repeat(299), ViewerFacts.read("""{"name":"${"x".repeat(299)}😀"}""")!!.name)          // never half of a character
    }

    /** A page that opens documents one after the other, whose words come late, twice, in another order or broken, and a user who taps everything. */
    @Test fun `any order`() {
        val reached = HashSet<String>()
        for (seed in 1..4000) {
            val random = Random(seed); val all = seed % 4 != 0
            var newest = 0L; var closed = 0L; var epoch = 0
            val late = ArrayList<(Viewer<String>) -> Unit>()
            val answered = HashSet<Long>(); val undone = HashSet<Long>(); var isLying = false; var strip = 0L; var told = 0; var toasts = 0L; var questions = 0L
            var now = ViewerState()
            lateinit var v: Viewer<String>
            fun name(d: Long) = "$epoch-$d"
            fun ok(what: String, isSo: Boolean) = assertTrue(isSo, "seed $seed: $what\n$now")
            v = Viewer(object : Viewer.Screen<String> {
                override fun show(state: ViewerState) {
                    if (state.d != now.d) ok("a window of another document", state.window == null && state.find == null && !state.isTyping && !state.hasSizes && !state.isLandscape && state.page.no == 1)
                    if (state.d != now.d) strip = 0
                    now = state
                    ok("another document's name", state.facts == null || state.title == name(state.d))
                    ok("something without a document", state.d != 0L || (if (all) state else state.copy(toast = null)) == ViewerState())
                    ok("a page that the document has not got", state.page.no in 1..(state.facts?.pages?.takeIf { it > 0 } ?: PAGES_MAX))
                    ok("somebody types in a field that is not there", !state.isTyping || state.find != null)
                    ok("a bar in full screen", state.facts?.isFull != true || state.foot == null && state.reading == null)
                    ok("rows of nothing", state.facts != null || state.rows.isEmpty())
                    ok("the card of nothing, or where the page has its own", state.card == null || all && state.facts?.place is Place.Card && state.card!!.d == state.d && state.card!!.name == name(state.d))
                    (state.window as? Window.Question)?.let { ok("a question that is answered", it.ask.no !in answered) }
                    state.window?.let { reached += it::class.simpleName!! }
                }
                override fun tell(d: Long, command: Command) {
                    told++; reached += command::class.simpleName!!
                    if (command is Command.Undo) { ok("undone twice", d == 0L && undone.add(command.no)); return }
                    ok("a command for another document: $command to $d", d != 0L && d == now.d)
                    when (command) {
                        is Command.Find -> { ok("find where it is the page's", all); strip = d }
                        is Command.FindEnd -> { ok("find is closed twice", strip == d); strip = 0 }
                        is Command.Answer -> ok("answered twice", answered.add(command.no) && command.answer in now.facts!!.ask!!.about.answers)
                        is Command.Page -> ok("no such page", command.no in 1..now.facts!!.pages)
                        else -> {}
                    }
                }
                override fun file(token: String) = "<$token>"
                override fun share(file: String) { reached += "share"; ok("another file: $file", file == "<${now.title}>") }
                override fun openWith(file: String) = share(file)
                override fun play(file: String) = share(file)
                override fun landscape(on: Boolean) { ok("landscape $on twice", on != isLying); isLying = on }
                override fun night(on: Boolean) {}
                override fun back() { told++ }
                override fun odd(what: Odd) {}
            }, all)

            fun facts(d: Long): String {
                val rows = ViewerRow.entries.filter { random.nextInt(4) > 0 }.joinToString(",") { "\"${it.id}\"" }
                val ask = if (random.nextInt(6) == 0) """{"no":${if (random.nextBoolean()) ++questions else questions},${if (random.nextBoolean()) "\"q\":\"unsaved\",\"of\":\"close\"" else "\"q\":\"formula\",\"of\":\"\""}}""" else "null"
                val json = """{"name":"${name(d)}","token":"${name(d)}","full":${random.nextBoolean()},"rows":[$rows],"on":[$rows],"pages":${random.nextInt(4)},"edit":"cells","ask":$ask,"place":{"is":"${listOf("open", "card", "media", "doc").random(random)}","says":[["Fayl",{}]],"acts":["save","play","with","share"]},
                    "foot":{"tabs":["a","b"]},"read":{"mode":"${if (random.nextBoolean()) "page" else "read"}","modes":true,"preview":${if (random.nextInt(5) == 0) 115 else 0}}}"""
                return if (random.nextInt(8) == 0) json.take(random.nextInt(json.length)) else json
            }
            repeat(60) {
                val before = now
                when (random.nextInt(12)) {
                    0, 1 -> { newest++; val d = newest; val json = facts(d); v.facts(d, json); ok("the newest is not there", now.d == d) }
                    2 -> if (newest > 0) { val d = newest; val json = facts(d); if (random.nextBoolean()) v.facts(d, json) else late += { it.facts(d, json) } }
                    3 -> { val d = random.nextLong(newest + 1); val seq = now.find?.seq ?: random.nextInt(8); val one = listOf<(Viewer<String>) -> Unit>({ it.page(d, random.nextInt(9), true) }, { it.found(d, seq, "done", 1, 3) }, { it.tapped(d) },
                        { it.key(d, "menu") }, { it.key(d, "find") }, { it.about(d, "[[\"a\",\"b\"]]") }).random(random); late += { val b = now; val n = told; one(it); if (d != b.d) ok("a late word changed another document", now == b && told == n) } }
                    4, 5 -> if (late.isNotEmpty()) {
                        val message = late.random(random); if (random.nextBoolean()) late -= message
                        message(v)
                        ok("an older document is back", now.d == before.d || now.d > before.d && now.d > closed)
                    }
                    6 -> v.say(if (random.nextInt(3) > 0) ++toasts else toasts, "Nusxa olindi", "{}", if (random.nextBoolean()) "undo" else "", 3000, false)
                    7 -> when (random.nextInt(6)) {
                        0 -> { closed = maxOf(closed, now.d); v.closed(); ok("closed", now == ViewerState()) }
                        1 -> { late.clear(); v.started(); epoch++; newest = 0; closed = 0; toasts = 0; questions = 0; answered.clear(); undone.clear(); ok("begun anew", now == ViewerState()) }
                    }
                    8 -> if (!v.back()) ok("Back passed something by", now.window == null && now.find == null)
                    9 -> { v.openMenu(); v.tap(ViewerRow.entries.random(random)) }
                    10 -> { val d = random.nextLong(newest + 1); val n = told; if (now.card != null) reached += "card"; v.tap(d, CardButton.entries.random(random)); if (d != now.d) ok("a tap on the card of another document", told == n) }
                    else -> when (random.nextInt(14)) {
                        0 -> v.openFind(); 1 -> v.type("$it"); 2 -> { v.search(); now.find?.let { f -> v.found(now.d, f.seq, "done", 1, random.nextInt(4)) }; v.step(1) }; 3 -> v.enter(random.nextBoolean()); 4 -> v.typing(random.nextBoolean()); 5 -> v.goTo(random.nextInt(9)); 6 -> v.name("x")
                        7 -> { val asked = (now.window as? Window.Question)?.ask?.no; val n = told; v.answer(questions - 1, Ask.Answer.entries.random(random)); if (asked != questions - 1) ok("the answer to another question", told == n); asked?.let { q -> v.answer(q, Ask.Answer.entries.random(random)) } }; 8 -> now.toast?.let { t -> v.undo(t.no) }; 9 -> v.sizes(); 10 -> v.touched(); 11 -> v.edit(); 12 -> v.leave(); else -> v.sheet(1)
                    }
                }
                (before.window as? Window.Question)?.let { ok("a question goes by an answer, by newer facts or with its document", now.window == it || it.ask.no in answered || now.facts !== before.facts || now.d != before.d) }
                ok("the state that is shown is the one there is", now == v.state)
                ok("the screen lies on its side, and the menu does not say so", isLying == now.isLandscape)
                ok("the strip of the find bar", strip == if (now.find != null) now.d else 0L)
            }
        }
        // or it has tried less than it seems
        assertEquals(setOf("Menu", "GoToPage", "Name", "About", "Question", "Full", "Find", "Step", "FindEnd", "Page", "Row", "Sheet", "Mode", "Answer", "Undo", "Leave", "share", "card") - reached, setOf())
    }
}
