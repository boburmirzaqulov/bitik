package uz.bitik.muharrir

import android.app.AlertDialog
import android.content.Context
import android.content.pm.ActivityInfo
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.FrameLayout.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
import java.util.concurrent.Executors
import uz.bitik.data.LibraryEdits
import uz.bitik.data.WebSetting
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import uz.bitik.rules.viewer.Ask
import uz.bitik.rules.viewer.Command
import uz.bitik.rules.viewer.Edit
import uz.bitik.rules.viewer.Odd
import uz.bitik.rules.viewer.ShownCard
import uz.bitik.rules.viewer.Viewer
import uz.bitik.rules.viewer.ViewerFacts
import uz.bitik.rules.viewer.ViewerState
import uz.bitik.rules.viewer.Window
import uz.bitik.rules.viewer.saidOf
import uz.bitik.viewer.ViewerPanels

/**
 * The native bars over the document of a screen: joins what :feature:viewer shows and what the rules of [Viewer] decide with the page, the files and the settings of this app.
 *
 * The state is there from the beginning and needs no Compose. The views ([panels]) are made later: with the WebView where every bar is native ([all]), and otherwise when the first window or
 * toast is wanted. Whoever opens a file from Telegram, reads it and goes back never pays for Compose.
 */
internal class PhoneViewer(private val screen: MainActivity, private val root: BarsRoom, private val all: Boolean) : NativeViewer, Viewer.Screen<AppFiles.FileRef> {
    private companion object { val WORK by lazy { Executors.newSingleThreadExecutor { Thread(it, "bitik-viewer").apply { isDaemon = true } } } }

    private val viewer = Viewer(this, all)
    private val order get() = screen.order
    @Volatile private var isBroken = false
    override val mode get() = if (isBroken) "" else if (all) "all" else "parts"

    private var panels: ViewerPanels? = null
    private var top: WebRoom? = null
    private var bottom: BarsRoom.Low? = null
    private var isSeen = !all          // without a home page nothing ever lies over it
    private val margins = IntArray(4)

    // ---------------------------------------------------------------- the page speaks

    /** The WebView is the one of now, and it is not on its way to the editor: Android says that a page begins when it is asked for, and until it comes the document's page goes on speaking.
     *  Its facts would be taken for those of a new document, and the bars would stand over the editor. */
    private fun counts(from: PageQueue.Page) = screen.host.page.isCurrent(from) && !screen.isOnEditor
    private fun heard(from: PageQueue.Page, what: () -> Unit) = order.say { if (counts(from)) what() }

    override fun facts(from: PageQueue.Page, d: Long, json: String?) {
        val facts = json?.let(ViewerFacts::read)          // here, on the page's own thread: a large workbook has a lot to say
        order.newest { if (counts(from)) atOnce { viewer.facts(d, facts) } }
    }
    override fun page(from: PageQueue.Page, d: Long, no: Int, moving: Boolean) = heard(from) { viewer.page(d, no, moving) }
    override fun found(from: PageQueue.Page, d: Long, seq: Int, state: String?, at: Int, all: Int) = heard(from) { viewer.found(d, seq, state.orEmpty(), at, all) }
    override fun tapped(from: PageQueue.Page, d: Long) = heard(from) { viewer.tapped(d) }
    override fun key(from: PageQueue.Page, d: Long, key: String?) = heard(from) { viewer.key(d, key.orEmpty()) }
    override fun say(from: PageQueue.Page, no: Long, key: String?, vars: String?, action: String?, ms: Int, wide: Boolean) {
        val said = saidOf(key.orEmpty(), vars.orEmpty())
        heard(from) { viewer.say(no, said, action.orEmpty(), ms, wide) }
    }

    override fun ready() = viewer.ready()
    override fun closed() = viewer.closed()
    override fun started() { wantsKeyboard = false; viewer.started() }
    override fun goBack() = viewer.back()

    // ---------------------------------------------------------------- what is shown

    /** One message of the page may change the state twice (another document, then what is known of it): between the two nothing is shown, or the phone's bars would come and go. */
    private var isAtOnce = false
    private fun atOnce(what: () -> Unit) { isAtOnce = true; try { what() } finally { isAtOnce = false }; draw() }

    override fun show(state: ViewerState) { if (!isAtOnce) draw() }

    /** What was drawn last. */
    private var drawn = ViewerState()
    private var fullWaits = false
    private var emptyWaits = false

    private fun draw() {
        if (isBroken) return withoutPanels()
        val now = viewer.state
        // The document is left, for the editor or for Home, and still on the screen: its bars go when the page has drawn what comes. They answer nothing any more
        if (all && isSeen && now.d == 0L && drawn.d != 0L && screen.host.isThere) {
            fullWaits = false
            if (emptyWaits) return
            emptyWaits = true
            panels?.show(drawn.copy(window = null, toast = null))
            screen.host.whenDrawn { if (emptyWaits) { emptyWaits = false; put(viewer.state, isPageDrawn = true) } }
            return
        }
        emptyWaits = false
        val isFull = now.facts?.isFull == true
        val goesFull = all && isFull && isSeen && now.d == drawn.d && drawn.facts?.isFull == false
        // On the way into full screen the bars stay until the page has drawn itself without the room for them; on the way back they are there at once. So nobody sees that room empty
        if (goesFull && !fullWaits) { fullWaits = true; screen.host.whenDrawn { if (fullWaits) { fullWaits = false; put(viewer.state) } } }
        if (!goesFull) fullWaits = false
        put(if (goesFull) now.copy(facts = now.facts?.copy(isFull = false)) else now)
    }

    private fun put(state: ViewerState, isPageDrawn: Boolean = false) {
        val was = drawn
        drawn = state
        if (panels == null && !all && (state.window != null || state.toast != null)) { make(); if (isBroken) return withoutPanels() }
        if (all) {
            val full = state.facts?.isFull == true
            if (screen.immersive != full) { screen.immersive = full; screen.applyImmersive() }
            if (was.find != null && state.find == null) leaveField()
        }
        // a window lies over the home page too, and a toast is counted from when it is seen
        panels?.show(if (isSeen) state else state.copy(window = null, toast = null))
        place()
        if (all) card.put(state.card, isHidden = !isSeen || isPageDrawn || !screen.host.isThere)
    }

    // ---------------------------------------------------------------- the card in the document's place

    private var cardRoom: WebRoom? = null
    private var isCardBroken = false
    /** Is the page under it kept from the finger, the keys and the screen reader? */
    private var isCovered = false
    private val card = CardPlace({ screen.host.whenDrawn(it) }, ::showCard)

    private fun showCard(card: ShownCard?) {
        val panels = panels ?: return
        panels.showCard(card, drawn.facts?.isFull == true)          // first: a view that is made now begins with it
        if (card != null && cardRoom == null) makeCard(panels)
        val room = cardRoom ?: return
        if (isCovered == (card != null)) return
        isCovered = card != null
        if (isCovered) {
            room.visibility = View.VISIBLE
            if (screen.host.setCovered(true)) focusDocument()
        } else {
            val had = room.hasFocus()
            screen.host.setCovered(false)
            if (had) focusDocument()          // before it is out of sight: Android would give the focus to the bar above
            room.visibility = View.INVISIBLE
        }
    }

    /** Only when a file needs it: a start does not wait for it. If it fails, the page's own card is there and only that is lost. */
    private fun makeCard(panels: ViewerPanels) {
        if (isCardBroken) return
        val look = ViewerLook.of(screen)
        try {
            look.comesUp()
            val made = panels.makeCard(screen)
            val room = WebRoom(screen).apply { addView(made); visibility = View.INVISIBLE }
            cardRoom = room
            root.addView(room, 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))          // over the WebView, under the bars
            root.readInOrder(*listOfNotNull(top, room, root.getChildAt(0), bottom).toTypedArray())
            worksOnceDrawn(made, look)
            room.setSeen(isSeen)
            setMargins(margins[0], margins[1], margins[2], margins[3])
        } catch (e: Throwable) {
            Journal.log("viewer.card", e)
            isCardBroken = true
            look.works()          // the bars do
            cardRoom?.let(root::removeView)
            cardRoom = null
            root.readInOrder(*listOfNotNull(top, root.getChildAt(0), bottom).toTypedArray())
        }
    }

    private fun worksOnceDrawn(view: View, look: ViewerLook) = view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            view.viewTreeObserver.removeOnPreDrawListener(this)
            root.post(look::works)
            return true
        }
    })

    override fun focusDocument() { if (isCovered) panels?.focusCard() else screen.host.focusPage() }

    /** Over the editor, the licences, and until the page has a document there is no bar; but under the home page one is drawn without words, so that the first document does not wait for it. */
    private fun place() {
        val isThere = !all || !isSeen || drawn.d != 0L
        for (room in listOf(top, bottom)) room?.visibility = if (isThere) View.VISIBLE else View.INVISIBLE
    }

    override fun comesUp() { if (all && panels == null && !isBroken) make() }

    private fun make() {
        val look = ViewerLook.of(screen)
        try {
            look.comesUp()
            val made = ViewerPanels(screen, viewer, all, lang())
            val low = BarsRoom.Low(screen).apply { addView(made.bottom) }
            val high = made.top?.let { WebRoom(screen).apply { addView(it) } }
            panels = made; bottom = low; top = high
            // over the WebView, which is the first, and under everything else
            root.addView(low, 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            if (high != null) root.addView(high, 1, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            root.readInOrder(*listOfNotNull(high, root.getChildAt(0), low).toTypedArray())
            worksOnceDrawn(made.top ?: made.bottom, look)
            for (room in listOfNotNull(high, low)) room.setSeen(isSeen)
            setMargins(margins[0], margins[1], margins[2], margins[3])
            look()
            Log.i("Bitik", "viewer: native ${if (all) "bars" else "windows"}")
        } catch (e: Throwable) {          // Throwable: also a class that an old Android cannot load
            Journal.log("viewer.make", e)
            isBroken = true
            look.broken()
            for (room in listOfNotNull(top, bottom)) root.removeView(room)
            panels = null; top = null; bottom = null
            root.readInOrder()
        }
    }

    /** What is asked with [plain]; 0: nothing. */
    private var plainNo = 0L
    private var plain: AlertDialog? = null

    /**
     * The windows could not be made. A page that is told so before it begins has its own, and with [all] every page is. This one has given them away: it begins anew, but never while a
     * table is being changed, or what is in no file yet would be lost. Until then its questions are asked with Android's own window, and nothing else opens.
     */
    private fun withoutPanels() {
        if (all) return
        val state = viewer.state
        val ask = (state.window as? Window.Question)?.ask
        if (plainNo != (ask?.no ?: 0)) { plainNo = ask?.no ?: 0; plain?.dismiss(); plain = ask?.let(::askPlainly) }
        if (ask != null) return
        if (state.facts?.edit == Edit.SAVE || screen.pendingBytes != null) { state.window?.let(viewer::close); return }
        if (state.window != null || state.toast != null) screen.recreate()
    }

    private fun askPlainly(ask: Ask): AlertDialog {
        fun say(uz: String) = Words.t(uz, lang())
        fun answer(a: Ask.Answer) = viewer.answer(ask.no, a)
        val b = AlertDialog.Builder(screen).setOnCancelListener { answer(Ask.Answer.KEEP) }
        when (ask.about) {
            Ask.About.FORMULA -> b.setMessage(say("Formula oxirigaça yozilmagan.")).setPositiveButton(say("Tahrirlaş")) { _, _ -> answer(Ask.Answer.EDIT) }
                .setNegativeButton(say("Formulasiz davom etiş")) { _, _ -> answer(Ask.Answer.DROP) }
            else -> b.setMessage(say(if (ask.about == Ask.About.EDIT_END) "Özgarişlar saqlanmagan." else "Jadvaldagi özgarişlar saqlanmagan."))
                .setPositiveButton(say("Saqlaş")) { _, _ -> answer(Ask.Answer.SAVE) }.setNeutralButton(say("Bekor qiliş")) { _, _ -> answer(Ask.Answer.KEEP) }
                .setNegativeButton(say(if (ask.about == Ask.About.EDIT_END) "Saqlamasdan tugatiş" else "Saqlamasdan çiqiş")) { _, _ -> answer(Ask.Answer.DROP) }
        }
        return b.show()
    }

    override fun setSeen(on: Boolean) {
        if (isSeen == on) return
        isSeen = on
        top?.setSeen(on); bottom?.setSeen(on); cardRoom?.setSeen(on)
        draw()
    }

    override fun setMargins(l: Int, t: Int, r: Int, b: Int) {
        margins[0] = l; margins[1] = t; margins[2] = r; margins[3] = b
        fun put(room: View?, bottom: Int) {
            val p = room?.layoutParams as? FrameLayout.LayoutParams ?: return
            if (p.leftMargin == l && p.topMargin == t && p.rightMargin == r && p.bottomMargin == bottom) return
            p.setMargins(l, t, r, bottom); room.layoutParams = p
        }
        put(top, 0); put(bottom, b); put(cardRoom, b)
    }

    private fun lang() = Lang.ofCode(I18n.lang(screen)) ?: Lang.UZ
    override fun look() { panels?.look(lang(), screen.night(), TextSizes.of(screen).used) }

    override fun touch(e: MotionEvent) {
        val isSecond = e.actionMasked == MotionEvent.ACTION_POINTER_DOWN
        if (isSecond) bottom?.secondFinger()
        // here every finger is seen, also one on the page's text or in the bar above; the page would tell of a tap 320 ms later, and of a drag never
        if (isSecond || e.actionMasked == MotionEvent.ACTION_DOWN) panels?.fingerAt(e.getX(e.actionIndex), e.getY(e.actionIndex))
    }

    // ---------------------------------------------------------------- the keyboard

    /** The cell of a table is to be typed in again, but the window with the question still has the focus. */
    private var wantsKeyboard = false
    /** Not before both have happened: the page has given the cell the focus, and the window of the document has it again. Then once the main thread is free: Android tells the keyboard whom it serves in between. */
    override fun windowIsBack() { if (wantsKeyboard && root.hasWindowFocus()) { wantsKeyboard = false; root.post(screen.host::typeInPage) } }

    /** The find bar is closed, or something else in the bars is used. */
    private fun leaveField() {
        // Android does not always take the keyboard away with the field, or with its focus
        (screen.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(root.windowToken, 0)
        if (isSeen) focusDocument()          // + and − go to the document again
    }

    // ---------------------------------------------------------------- Viewer.Screen

    override fun tell(d: Long, command: Command) {
        val script = command.script(d)
        // a tap on the page's own bar at the bottom took the focus from the find field, and with it the keyboard, which covers half of what was asked for
        if ((command is Command.FootTap || command is Command.Sheet) && viewer.state.isTyping) leaveField()
        if (command == Command.About) { screen.host.page.ask(script) { viewer.about(d, it) }; return }
        if (command is Command.Answer && command.answer == Ask.Answer.EDIT) { screen.host.page.ask(script) { if (it == "true") { wantsKeyboard = true; windowIsBack() } }; return }
        screen.host.page.tell(script)
    }

    override fun file(token: String): AppFiles.FileRef? = screen.files.get(token)
    override fun share(file: AppFiles.FileRef) = screen.share(file)
    override fun openWith(file: AppFiles.FileRef) = screen.openWith(file)
    override fun play(file: AppFiles.FileRef) = screen.play(file)
    override fun landscape(on: Boolean) { screen.requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    /**
     * The page hears of a setting from the store ([uz.bitik.data.LibraryStore.onChange]), but only once the lists have moved there. Until then (a slow disk, a database that cannot be read) the
     * setting would be kept here and nothing would be seen of it. So the page is asked instead: it keeps the setting itself, as before there was a store, and passes it on.
     */
    override fun night(on: Boolean) {
        val d = viewer.state.d
        WORK.execute {
            try {
                val library = StoreHost.library(screen)
                if (!library.library.value.moved) root.post { tell(d, Command.Night(on)) }
                else if (!LibraryEdits(library).set(WebSetting.NIGHT_READING, if (on) "1" else "0")) Journal.note("viewer.night", "not kept", "")
            } catch (e: Exception) { Journal.note("viewer.night", e.javaClass.name, "") }
        }
    }
    override fun back() { screen.handleBack() }
    override fun odd(what: Odd) { Journal.note("viewer", "odd ${what.name.lowercase()}", ""); Log.i("Bitik", "viewer: odd ${what.name.lowercase()}") }
}
