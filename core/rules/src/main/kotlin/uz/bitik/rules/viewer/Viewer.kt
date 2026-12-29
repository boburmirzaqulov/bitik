package uz.bitik.rules.viewer

import uz.bitik.rules.Family

/** One window at a time lies over the document. */
sealed interface Window {
    data object Menu : Window
    data object GoToPage : Window
    /** What a favourite is called; [adds]: it becomes one with that. */
    data class Name(val adds: Boolean) : Window
    /** "Fayl haqida". [rows] null: the page has not answered; [isLate]: do not wait for it, say what the facts say. */
    data class About(val rows: List<Pair<String, String>>?, val isLate: Boolean = false) : Window
    data class Question(val ask: Ask) : Window
}

/**
 * The find bar. [seq] is the question whose answer counts, [asked] what it was about. [calls]: how often the bar was asked for; each time the field gets the focus, and its text is
 * selected.
 */
data class FindBar(val seq: Int, val asked: String, val found: Found?, val calls: Int = 1)
data class Found(val state: State, val at: Int, val all: Int) {
    /** [MORE]: there are more than are counted. */
    enum class State(val id: String) { BUSY("busy"), DONE("done"), MORE("more") }
}

/** "7 / 12". Each time [moves] is another one, it is to be seen again for a while. [no] may come before the page knows how many there are; it is within them as soon as they are known. */
data class PageCount(val no: Int, val moves: Int)
/** [no] tells one from the next with the same words. */
data class Toast(val no: Long, val said: Said, val hasUndo: Boolean, val ms: Int, val isWide: Boolean)

/** What the page said and nobody can use, for the journal: a code, never the text. [FACTS]: they cannot be read. [WORDS]: a toast that is not in the dictionary. */
enum class Odd { FACTS, WORDS }

/**
 * The card that stands where the document goes. Everything on it is of the document [d]: it may stay on the screen while the bars have the next one already, until the page has drawn
 * what comes, and must show nothing of that and do nothing to it.
 */
data class ShownCard(val d: Long, val tag: String, val family: Family, val name: String, val isMedia: Boolean, val says: List<Said>, val size: String, val buttons: List<CardButton>)

/**
 * What the bars show. [d] 0: there is no document. [facts] null with a [d]: nothing is known of it, and only "Orqaga" is there. [card] null: what the page has
 * there is seen.
 */
data class ViewerState(
    val d: Long = 0, val facts: ViewerFacts? = null, val rows: List<ViewerRow> = emptyList(), val page: PageCount = PageCount(1, 0), val isLandscape: Boolean = false,
    val window: Window? = null, val find: FindBar? = null, val isTyping: Boolean = false, val hasSizes: Boolean = false, val toast: Toast? = null, val card: ShownCard? = null,
) {
    /** What stands in the bar. */
    val title: String get() = facts?.run { title.ifEmpty { name } }.orEmpty()
    /** The bar at the bottom, where it is to be seen: not in full screen, and a workbook with one sheet has nothing to choose from. */
    val foot: Foot? get() = facts?.takeIf { !it.isFull }?.foot?.takeIf { it !is Foot.Sheets || it.names.size > 1 }
    /** The reading buttons, where they are to be seen: not in full screen, and not while the find field has the focus ([isTyping]): the keyboard leaves little enough of the document. */
    val reading: Reading? get() = facts?.takeIf { !it.isFull && !isTyping }?.reading
    fun isOn(row: ViewerRow) = if (row == ViewerRow.LANDSCAPE) isLandscape else facts?.on?.contains(row) == true
}

/**
 * The bars over an open document: what they show, and what a tap on them does. The document itself is the page's. The page speaks late, twice, or no more at all, and
 * another document may be open by then; so every message has the document's number, [ViewerState.d], and what does not belong to the one that is shown ends here.
 * There is no Android in it, so every order can be tried (ViewerTest). On the main thread only.
 *
 * The rule: nothing of one document (name, file, window, question, command) ever meets another one.
 *
 * [F] is a file as the phone knows it. It is looked up when the facts that name it are accepted and kept with them, so that what is shared is what the bar says.
 *
 * [all]: every bar is native. Otherwise only the windows and the toasts are, and the bars, the find bar too, are the page's (a file that another app sent).
 */
class Viewer<F : Any>(private val screen: Screen<F>, private val all: Boolean = true) {
    interface Screen<F> {
        fun show(state: ViewerState)
        /** To the page: [Command.script]. What it returns is of use for [Command.About] alone. */
        fun tell(d: Long, command: Command)
        /** The file that was handed to this very screen under [token]; null: there is none. */
        fun file(token: String): F?
        fun share(file: F)
        fun openWith(file: F)
        /** The phone's player, a screen of its own. */
        fun play(file: F)
        fun landscape(on: Boolean)
        /** Writes the setting. The page hears of it as ever and says so in its facts; where it would not, it is told ([Command.Night]). */
        fun night(on: Boolean)
        /** Escape in the page: whatever Back does on this screen. */
        fun back()
        /** For the journal. Once for a document or a page, not for every message. */
        fun odd(what: Odd)
    }

    var state = ViewerState()
        private set(value) { if (value != field) { field = value; screen.show(value) } }

    /** What is searched for; it is still there in the next document. */
    var word = ""
        private set

    /** Documents before this one are over. */
    private var least = 1L
    private var file: F? = null
    private var answered = 0L
    private var toasted = 0L
    private var seq = 0
    /** Back has asked the page to leave full screen, and it has not said yet that it did. */
    private var isLeavingFull = false
    private var room: Command.Room? = null
    /** The document whose facts could not be read, and whether an unknown toast has come: each is told once. */
    private var oddFacts = 0L
    private var hasOddWords = false

    private fun tell(command: Command) = screen.tell(state.d, command)

    // ---------------------------------------------------------------- the page speaks

    /** [facts]: from [ViewerFacts.read], which may take a while with a large workbook and is therefore called on the thread of the bridge. null: they could not be read. */
    fun facts(d: Long, facts: ViewerFacts?) {
        if (d < least || d > NUMBER_MAX) return
        if (facts == null && d != oddFacts) { oddFacts = d; screen.odd(Odd.FACTS) }
        val isNew = d != state.d
        if (isNew) next(d) else if (facts == null) return          // the last good ones are of the same document
        if (facts == null) return
        val before = state.facts
        if (before?.token != facts.token) file = facts.token.ifEmpty { null }?.let(screen::file)
        if (!facts.isFull) isLeavingFull = false
        val rows = rowsOf(facts)
        val find = state.find?.takeIf { ViewerRow.FIND in rows }
        if (find == null && state.find != null) tell(Command.FindEnd)
        state = state.copy(
            facts = facts, rows = rows, find = find, isTyping = state.isTyping && find != null, window = window(facts, rows), page = state.page.copy(no = pageOf(state.page.no, facts)),
            hasSizes = facts.reading != null && (state.hasSizes || facts.reading.preview > 0), card = card(facts),
        )
    }

    /** A button that could do nothing is not there: a file inside an archive has no address at the phone, and only that can be shared. A media card is there to be played. */
    private fun card(facts: ViewerFacts): ShownCard? {
        val card = (facts.place as? Place.Card)?.takeIf { all } ?: return null
        val buttons = card.buttons.filter { if (it == CardButton.SAVE) ViewerRow.SAVE in facts.rows else file != null }
        return if (card.isMedia && CardButton.PLAY !in buttons) null else ShownCard(state.d, facts.tag, facts.family, facts.name, card.isMedia, card.says, card.size, buttons)
    }

    /** Another document, of which nothing is known yet. The toast stays: it may be about the one before ("Qaytariş"). */
    private fun next(d: Long) {
        val hadLandscape = state.isLandscape
        least = d; file = null; isLeavingFull = false
        state = ViewerState(d, toast = state.toast)
        if (hadLandscape) screen.landscape(false)
    }

    private fun rowsOf(facts: ViewerFacts) = ViewerRow.entries.filter {
        when (it) {
            ViewerRow.PAGE -> facts.pages > 0
            ViewerRow.SHARE, ViewerRow.OPEN_WITH -> file != null
            ViewerRow.EDIT -> facts.edit != Edit.NONE
            ViewerRow.ABOUT -> true
            else -> it in facts.rows
        }
    }

    /** A question comes before everything else; what is open goes when the document does not have it any more. */
    private fun window(facts: ViewerFacts, rows: List<ViewerRow>): Window? {
        facts.ask?.takeIf { it.no > answered }?.let { return Window.Question(it) }
        return when (val w = state.window) {
            Window.GoToPage -> w.takeIf { ViewerRow.PAGE in rows }
            is Window.Name -> w.takeIf { if (w.adds) canAdd(facts) else ViewerRow.NAME in rows }
            is Window.Question -> null          // the page has taken it back
            Window.Menu, is Window.About, null -> w
        }
    }

    private fun canAdd(facts: ViewerFacts) = ViewerRow.FAVOURITE in facts.rows && ViewerRow.FAVOURITE !in facts.on

    fun page(d: Long, no: Int, moving: Boolean) {
        if (d != state.d || d == 0L) return
        state = state.copy(page = PageCount(pageOf(no, state.facts), state.page.moves + if (moving) 1 else 0))
    }

    /** The place where the reader was is said at once, the number of pages with the next facts: until then any page is possible. */
    private fun pageOf(no: Int, facts: ViewerFacts?) = no.coerceIn(1, facts?.pages?.takeIf { it > 0 } ?: PAGES_MAX)

    /** The page may answer one question more than once: it searches again by itself when the text has changed. */
    fun found(d: Long, seq: Int, state: String, at: Int, all: Int) {
        val find = this.state.find ?: return
        val how = Found.State.entries.find { it.id == state } ?: return
        if (d != this.state.d || seq != find.seq) return
        val count = all.coerceIn(0, FOUND_MAX)
        this.state = this.state.copy(find = find.copy(found = Found(how, at.coerceIn(0, count), count)))
    }

    /** A single tap on an empty place of the document. The page has waited for a second one, and cannot see what was opened meanwhile. */
    fun tapped(d: Long) {
        val facts = state.facts ?: return
        if (d != state.d || state.window != null || state.find != null) return
        isLeavingFull = false
        tell(Command.Full(!facts.isFull))
    }

    fun key(d: Long, key: String) {
        if (d != state.d || d == 0L) return
        when (key) {
            "find" -> if (all) openFind()
            "escape" -> screen.back()
            "menu" -> openMenu()
            "page" -> openPage()
        }
    }

    /**
     * A toast has no document, it may be about the one before. [said]: from [saidOf]; null: it is not in the dictionary, and nobody else's text is shown as the app's own.
     * With [all] and no document, Home is in front and has toasts of its own: this one would only be seen later, over a document that it has nothing to do with.
     */
    fun say(no: Long, said: Said?, action: String, ms: Int, wide: Boolean) {
        if (no <= toasted) return
        toasted = no
        if (said == null) { if (!hasOddWords) { hasOddWords = true; screen.odd(Odd.WORDS) }; return }
        if (all && state.d == 0L) return
        state = state.copy(toast = Toast(no, said, action == "undo", ms.coerceIn(TOAST_MS_MIN, TOAST_MS_MAX), wide))
    }

    /** The answer to [Command.About], as the page returns it. */
    fun about(d: Long, json: String?) {
        val w = state.window as? Window.About ?: return
        if (d != state.d) return
        val rows = json?.let(::readAbout)
        state = state.copy(window = if (rows == null) w.copy(isLate = true) else Window.About(rows))
    }

    // ---------------------------------------------------------------- the page comes and goes

    /**
     * The document is closed. What the page still says of it is late.
     *
     * Only when the page itself has said that it shows none (`homeIsWanted`), never because the user has asked for it: a table with unsaved changes stays open then, under the same number,
     * and its next question would be thrown away here.
     */
    fun closed() { if (state.d != 0L) least = state.d + 1; empty() }

    /** The page is gone, or it begins anew; its numbers begin anew as well, and possibly lower: somebody may have set the clock back. */
    fun started() { empty(); least = 1; answered = 0; toasted = 0; oddFacts = 0; hasOddWords = false }

    private fun empty() {
        val hadLandscape = state.isLandscape
        file = null; isLeavingFull = false
        state = ViewerState()
        if (hadLandscape) screen.landscape(false)
    }

    /** The page can be told something. It does not know yet how high the bars are. */
    fun ready() { room?.let { screen.tell(0, it) } }

    /** The bars were measured. */
    fun room(room: Command.Room) { if (!all || room == this.room) return; this.room = room; ready() }

    // ---------------------------------------------------------------- the user

    /** Back. false: nothing of this was open, now the page is asked (a folder up, or the document is closed). */
    fun back(): Boolean {
        when {
            state.window != null -> close(state.window!!)
            !all -> return false
            state.find != null -> closeFind()
            state.facts?.isFull == true && !isLeavingFull -> { isLeavingFull = true; tell(Command.Full(false)) }
            else -> return false
        }
        return true
    }

    /** "Orqaga" in the bar. */
    fun leave() { if (state.d != 0L) tell(Command.Leave) }

    fun openMenu() = open(Window.Menu, state.rows.isNotEmpty())
    fun openPage() = open(Window.GoToPage, ViewerRow.PAGE in state.rows)

    private fun open(window: Window, isThere: Boolean) { if (isThere && state.window !is Window.Question) state = state.copy(window = window) }

    /**
     * Back, a tap beside it, "Bekor qiliş". [seen] is the window in which that was done: another one may have taken its place since it was drawn, and stays.
     * A question is answered with that, or the page would wait for ever.
     */
    fun close(seen: Window) {
        val now = state.window
        when {
            seen is Window.Question -> answer(seen.ask.no, Ask.Answer.KEEP)
            now == seen || now is Window.About && seen is Window.About -> state = state.copy(window = null)          // its rows may have come meanwhile
        }
    }

    /** [no]: the question that was read. The same tap means something else in the next one, where "without it" may give up a whole table. */
    fun answer(no: Long, answer: Ask.Answer) {
        val ask = (state.window as? Window.Question)?.ask ?: return
        if (ask.no != no || answer !in ask.about.answers) return
        answered = ask.no
        state = state.copy(window = null)
        tell(Command.Answer(ask.no, answer))
    }

    /** A row of the menu. */
    fun tap(row: ViewerRow) {
        val facts = state.facts ?: return
        if (state.window != Window.Menu || row !in state.rows) return
        if (!row.stays) state = state.copy(window = null)
        when (row) {
            ViewerRow.FIND -> openFind()
            ViewerRow.PAGE -> openPage()
            ViewerRow.TURN, ViewerRow.SAVE, ViewerRow.EDIT -> tell(Command.Row(row.id))
            ViewerRow.LANDSCAPE -> { state = state.copy(isLandscape = !state.isLandscape); screen.landscape(state.isLandscape) }
            ViewerRow.NIGHT -> screen.night(row !in facts.on)
            ViewerRow.FAVOURITE -> if (row in facts.on) tell(Command.Row("unfav")) else open(Window.Name(adds = true), true)
            ViewerRow.NAME -> open(Window.Name(adds = false), true)
            ViewerRow.SHARE -> file?.let(screen::share)
            ViewerRow.OPEN_WITH -> file?.let(screen::openWith)
            ViewerRow.ABOUT -> { state = state.copy(window = Window.About(null)); tell(Command.About) }
        }
    }

    /** A button of the card of document [d]: [ShownCard.d]. */
    fun tap(d: Long, button: CardButton) {
        if (d != state.d || state.window != null || button !in state.card?.buttons.orEmpty()) return
        when (button) {
            CardButton.SAVE -> tell(Command.Row(ViewerRow.SAVE.id))
            CardButton.PLAY -> file?.let(screen::play)
            CardButton.OPEN_WITH -> file?.let(screen::openWith)
            CardButton.SHARE -> file?.let(screen::share)
        }
    }

    /** The button in the bar. */
    fun edit() { if (state.window == null && ViewerRow.EDIT in state.rows) tell(Command.Row(ViewerRow.EDIT.id)) }

    fun name(text: String) {
        val w = state.window as? Window.Name ?: return
        state = state.copy(window = null)
        tell(Command.Name(w.adds, cut(text, SHOWN_NAME_MAX)))
    }

    fun goTo(no: Int) {
        val facts = state.facts ?: return
        if (state.window != Window.GoToPage) return
        state = state.copy(window = null)
        tell(Command.Page(no.coerceIn(1, facts.pages)))
    }

    /** "Fayl haqida" has waited long enough. */
    fun aboutIsLate() { val w = state.window as? Window.About ?: return; if (w.rows == null) state = state.copy(window = w.copy(isLate = true)) }

    /** Another language: what the page wrote is in the old one. */
    fun language() { if (state.window is Window.About) tell(Command.About) }

    fun undo(no: Long) {
        if (state.toast?.no != no || state.toast?.hasUndo != true) return
        state = state.copy(toast = null)
        screen.tell(0, Command.Undo(no))
    }
    fun toastIsOver(no: Long) { if (state.toast?.no == no) state = state.copy(toast = null) }

    // ---------------------------------------------------------------- find

    /**
     * From the menu, or Ctrl+F. Also with the bar open: then what is in it is looked for again. In full screen the bar would not be seen, so that ends first; the web opens it unseen.
     */
    fun openFind() {
        if (ViewerRow.FIND !in state.rows || state.window is Window.Question) return
        if (!all) return tell(Command.Row(ViewerRow.FIND.id))
        state = state.copy(window = null)
        if (state.facts?.isFull == true && !isLeavingFull) { isLeavingFull = true; tell(Command.Full(false)) }
        val find = state.find ?: return ask()
        state = state.copy(find = find.copy(calls = find.calls + 1))
        if (word.isNotBlank()) ask()
    }

    /** Every letter; [search] follows when the fingers rest. By then a window may have been opened over the bar, and it stays: a question above all, for which the page waits. */
    fun type(text: String) { word = cut(text, WORD_MAX) }
    fun search() { if (state.find != null) ask() }

    /** Enter: the next hit, or what was typed since. */
    fun enter(back: Boolean = false) { val find = state.find ?: return; if (find.asked == word && find.found != null) step(if (back) -1 else 1) else ask() }

    /** Also to the only hit: the reader may have scrolled away from it. The two buttons are off then, Enter is not. */
    fun step(by: Int) { if ((state.find?.found?.all ?: 0) > 0) tell(Command.Step(if (by < 0) -1 else 1)) }

    fun closeFind() { if (state.find == null) return; state = state.copy(find = null, isTyping = false); tell(Command.FindEnd) }

    /** The find field has the focus, or not any more. */
    fun typing(on: Boolean) { if (!on || state.find != null) state = state.copy(isTyping = on) }

    private fun ask() { state = state.copy(find = FindBar(++seq, word, null, state.find?.calls ?: 1)); tell(Command.Find(seq, word)) }

    // ---------------------------------------------------------------- the bar at the bottom, the reading view

    fun tap(button: FootButton) { if ((state.facts?.foot as? Foot.Buttons)?.buttons?.any { it.first == button } == true) tell(Command.FootTap(button)) }
    fun sheet(at: Int) { if (at in (state.facts?.foot as? Foot.Sheets)?.names.orEmpty().indices) tell(Command.Sheet(at)) }
    fun mode(mode: ReadMode) { if (state.facts?.reading?.hasModes == true) tell(Command.Mode(mode)) }

    /** "Aa". The size is a thing of the reading view. */
    fun sizes() {
        val reading = state.facts?.reading ?: return
        if (!state.hasSizes && reading.mode != ReadMode.READ) tell(Command.Mode(ReadMode.READ))
        state = state.copy(hasSizes = !state.hasSizes)
    }
    fun size(by: Int) {
        val i = READ_SIZES.indexOf((state.facts?.reading ?: return).size) + by
        if (state.hasSizes && i in READ_SIZES.indices) tell(Command.Size(by))
    }

    /** A finger was put down beside the sizes. */
    fun touched() { state = state.copy(hasSizes = false) }

    /** + − 0 on a keyboard, with the focus in a bar. */
    fun zoom(by: Int) { if (state.facts != null) tell(Command.Zoom(by.coerceIn(-1, 1))) }
}
