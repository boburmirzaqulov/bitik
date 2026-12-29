package uz.bitik.rules.viewer

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import uz.bitik.rules.Family

/** The native side against tests/fixtures/viewer.tsv, where what the page and the bars say to each other is written down for both. */
class ViewerFixtureTest {
    private val records: Map<String, List<List<String>>> =
        File(System.getProperty("bitik.viewer.fixture") ?: error("run this with Gradle: it says where the fixture is")).readText().trimEnd('\n').split('\n')
            .filterNot { it.startsWith("#") }.map { it.split('\t') }.groupBy({ it[0] }, { it.drop(1) })

    private fun of(kind: String, atLeast: Int) = records[kind].orEmpty().also { assertTrue(it.size >= atLeast, "only ${it.size} '$kind' records in the fixture") }

    @Test fun `no kind of record is left unread`() = assertEquals(setOf("limit", "ids", "facts", "cut", "bad", "about", "tell", "play"), records.keys)

    /** Not the numbers beside each other but what they do: a text one longer than the limit comes out as long as that. */
    @Test fun `limits`() {
        val long = "x".repeat(2000)
        fun of(field: String, value: String) = ViewerFacts.read("""{"name":"a","$field":$value}""")!!
        fun many(n: Int, piece: String) = List(n) { piece }.joinToString(",", "[", "]")
        val about = readAbout("""[["$long","$long"]${""",["a","b"]""".repeat(2000)}]""")!!
        val sheets = (of("foot", """{"tabs":${many(5000, "\"$long\"".take(150) + "\"")}}""").foot as Foot.Sheets).names
        val values = of("meta", """[["{n} sahifa",{"a":"$long","b":1,"c":1,"d":1,"e":1,"f":1}]]""").meta.single().vars!!
        var tooLong = FACTS_MAX - """{"name":""}""".length
        while (ViewerFacts.read("""{"name":"${"x".repeat(tooLong)}"}""") != null) tooLong++
        val toasts = ArrayList<Toast>()
        val said = Viewer(screen(show = { s -> s.toast?.let(toasts::add) }), all = false).apply { say(1, saidOf("Qaytariş", "{}"), "", -5, false); say(2, saidOf("Qaytariş", "{}"), "", Int.MAX_VALUE, false) }
        assertEquals(2, said.state.toast?.no?.toInt())
        val typed = Viewer(screen()).apply { type(long) }.word
        val found = Viewer(screen()).run { facts(1, ViewerFacts.read("""{"name":"a","rows":["find"]}""")); openFind(); found(1, 1, "more", 1, Int.MAX_VALUE); state.find!!.found!!.all }
        assertEquals(of("limit", 10).associate { (name, n) -> name to n.toInt() }, mapOf(
            "facts" to tooLong - 1 + """{"name":""}""".length, "name" to ViewerFacts.read("""{"name":"$long"}""")!!.name.length, "title" to of("title", "\"$long\"").title.length, "tag" to of("tag", "\"$long\"").tag.length,
            "token" to (1..2000).last { of("token", "\"${"x".repeat(it)}\"").token.isNotEmpty() }, "sheet" to sheets[0].length, "sheets" to sheets.size,
            "piece" to of("meta", "[\"$long\"]").meta.single().text.length, "meta" to of("meta", many(99, "\"x\"")).meta.size, "values" to values.size, "value" to (values["a"] as String).length,
            "pages" to of("pages", "1e15").pages, "says" to (of("place", """{"is":"card","says":${many(99, "[\"Rasm\",{}]")}}""").place as Place.Card).says.size, "found" to found, "word" to typed.length, "about" to about.size, "aboutName" to about[0].first.length, "aboutValue" to about[0].second.length,
            "toastMsMin" to toasts[0].ms, "toastMsMax" to toasts[1].ms))
    }

    @Test fun `every value of a field, in its order`() = assertEquals(of("ids", 10).associate { it[0] to it.drop(1) }, mapOf(
        "look" to Look.entries.map { it.id }, "fam" to Family.entries.map { it.code }, "edit" to Edit.entries.map { it.id }, "menu" to ViewerRow.entries.map { it.id }, "rows" to ViewerRow.entries.filter { it.byPage }.map { it.id },
        "seg" to FootButton.entries.map { it.id }, "mode" to ReadMode.entries.map { it.id }, "place" to Place.Id.entries.map { it.id }, "acts" to CardButton.entries.map { it.id }, "size" to READ_SIZES.map { "$it" }, "q" to Ask.About.entries.map { it.q }.distinct(), "of" to Ask.About.entries.map { it.of }.filter { it.isNotEmpty() },
        "answer" to Ask.Answer.entries.map { it.id }, "found" to Found.State.entries.map { it.id }))

    /** The facts as the page would send them. */
    private fun sent(f: ViewerFacts): Map<String, Any?> = mapOf(
        "look" to f.look.id, "token" to f.token, "full" to f.isFull, "tag" to f.tag, "fam" to f.family.code, "name" to f.name, "title" to f.title,
        "meta" to f.meta.map { if (it.vars == null) it.text else listOf(it.text, it.vars) }, "edit" to f.edit.id, "rows" to f.rows.map { it.id }, "on" to f.on.map { it.id }, "pages" to f.pages.toDouble(),
        "foot" to when (val foot = f.foot) { null -> null; is Foot.Buttons -> mapOf("seg" to foot.buttons.map { (b, on) -> listOf(b.id, on) }); is Foot.Sheets -> mapOf("tabs" to foot.names, "at" to foot.at.toDouble()) },
        "read" to f.reading?.run { mapOf("mode" to mode.id, "size" to size.toDouble(), "modes" to hasModes, "busy" to isBusy, "preview" to preview.toDouble()) },
        "place" to when (val p = f.place) {
            Place.Opening -> mapOf("is" to "open"); Place.Password -> mapOf("is" to "password"); Place.Files -> mapOf("is" to "list"); Place.Document -> mapOf("is" to "doc")
            is Place.Card -> mapOf("is" to if (p.isMedia) "media" else "card", "says" to p.says.map { listOf(it.text, it.vars) }, "size" to p.size, "acts" to p.buttons.map { it.id })
        },
        "ask" to f.ask?.run { mapOf("no" to no.toDouble(), "q" to about.q, "of" to about.of) })

    @Test fun `nothing is lost of what the page sends`() {
        for ((name, json) in of("facts", 10)) assertEquals(Json.read(json), sent(assertNotNull(ViewerFacts.read(json), name)), name)
    }

    @Test fun `what a page may not send is cut or left out`() {
        for ((name, json, kept) in of("cut", 10)) assertEquals(Json.read(kept), sent(assertNotNull(ViewerFacts.read(json), name)), name)
        for ((name, text) in of("bad", 7)) assertNull(ViewerFacts.read(text), name)
    }

    @Test fun `about the file`() {
        for ((json) in of("about", 1)) assertEquals(Json.read(json), readAbout(json)!!.map { listOf(it.first, it.second) })
        for (json in listOf("", "null", "false", "[]", "{}", "[1]", "[[\"a\"]]", "[[\"a\",null]]")) assertNull(readAbout(json), json)
        assertEquals(listOf("a b" to "c"), readAbout("[[\"a\\nb\",\"\\u202Ec\"],7]"))
    }

    @Test fun `what the page is told`() {
        val d = 1_700_000_000_001
        val all = listOf(
            0L to Command.Room(57.0, 49.333, 0.0, 12.5), d to Command.Full(true), d to Command.Find(4, "\"qaror\" \u2028\\"), d to Command.Step(-1), d to Command.FindEnd, d to Command.Night(true), d to Command.Page(12), d to Command.Row("rot"),
            d to Command.Name(true, "Ijara"), d to Command.Name(false, ""), d to Command.FootTap(FootButton.PRETTY), d to Command.Sheet(2), d to Command.Mode(ReadMode.PAGE), d to Command.Size(1), d to Command.Zoom(0),
            d to Command.Answer(3, Ask.Answer.KEEP), 0L to Command.Undo(8), d to Command.About, d to Command.Leave)
        assertEquals(of("tell", 15).map { it.toList() }, all.map { (d, c) -> listOf(c.what, c.script(d)) })
    }

    // ---------------------------------------------------------------- the stories

    private fun screen(show: (ViewerState) -> Unit = {}, tell: (Long, Command) -> Unit = { _, _ -> }, back: () -> Unit = {}, tellPhone: (String) -> Unit = {}) = object : Viewer.Screen<String> {
        override fun show(state: ViewerState) = show(state)
        override fun tell(d: Long, command: Command) = tell(d, command)
        override fun file(token: String) = "file $token"
        override fun share(file: String) { tellPhone("share $file") }
        override fun openWith(file: String) { tellPhone("with $file") }
        override fun play(file: String) { tellPhone("play $file") }
        override fun landscape(on: Boolean) {}
        override fun night(on: Boolean) {}
        override fun back() = back()
        override fun odd(what: Odd) {}
    }

    private fun shows(s: ViewerState): String {
        val window = when (val w = s.window) {
            null -> "-"; Window.Menu -> "menu"; Window.GoToPage -> "page"; is Window.Name -> if (w.adds) "add" else "rename"; is Window.About -> "about"
            is Window.Question -> "question ${w.ask.no} ${w.ask.about.of.ifEmpty { w.ask.about.q }}"
        }
        val find = s.find?.run { "$seq" + found?.run { " ${state.id} $at/$all" }.orEmpty() } ?: "-"
        return "d=${s.d} | title=${s.title} | rows=${s.rows.joinToString(" ") { it.id }} | window=$window | find=$find | page=${s.page.no} | full=${s.facts?.isFull == true}" + s.card?.run { " | ${if (isMedia) "media" else "card"}=${buttons.joinToString(" ") { it.id }}" }.orEmpty()
    }

    @Test fun `the stories`() {
        val texts = of("facts", 1).associate { it[0] to it[1] } + of("bad", 1).associate { "!" + it[0] to it[1] }
        for ((story, steps) in of("play", 60).groupBy { it[0] }) {
            val told = ArrayList<String>()
            val v = Viewer(screen(tell = { d, c -> told += "$d ${c.what} ${c.value}" }, tellPhone = { told += it }), all = story != "only the windows are native")
            steps.forEachIndexed { i, (_, what, tells, shows) ->
                val (verb, rest) = "$what ".split(' ', limit = 2).map { it.trim() }
                val a = rest.split(' ')
                when (verb) {
                    "facts" -> v.facts(a[0].toLong(), ViewerFacts.read(texts.getValue(rest.substringAfter('@'))))
                    "page" -> v.page(a[0].toLong(), a[1].toInt(), a[2].toBoolean())
                    "found" -> v.found(a[0].toLong(), a[1].toInt(), a[2], a[3].toInt(), a[4].toInt())
                    "tapped" -> v.tapped(rest.toLong()); "key" -> v.key(a[0].toLong(), a[1])
                    "closed" -> v.closed(); "started" -> v.started(); "leave" -> v.leave()
                    "card" -> v.tap(a[0].toLong(), CardButton.entries.first { it.id == a[1] }); "menu" -> v.openMenu(); "row" -> v.tap(ViewerRow.entries.first { it.id == rest }); "name" -> v.name(rest); "goTo" -> v.goTo(rest.toInt())
                    "answer" -> v.answer(a[0].toLong(), Ask.Answer.entries.first { it.id == a[1] }); "back" -> if (!v.back()) told += "false"
                    "openFind" -> v.openFind(); "typing" -> v.typing(rest.toBoolean()); "type" -> v.type(rest); "search" -> v.search(); "enter" -> v.enter()
                    else -> error("unknown step: $what")
                }
                assertEquals("$tells\n$shows", told.joinToString("; ") + "\n" + shows(v.state), "$story, step ${i + 1}: $what")
                told.clear()
            }
        }
    }
}
