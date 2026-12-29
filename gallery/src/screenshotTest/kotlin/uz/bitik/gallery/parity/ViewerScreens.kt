package uz.bitik.gallery.parity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.gallery.behaviour.Living
import uz.bitik.i18n.Lang
import uz.bitik.rules.viewer.Command
import uz.bitik.rules.viewer.Look
import uz.bitik.rules.viewer.Odd
import uz.bitik.rules.viewer.Viewer
import uz.bitik.rules.viewer.ViewerFacts
import uz.bitik.rules.viewer.ViewerRow
import uz.bitik.rules.viewer.ViewerState
import uz.bitik.rules.viewer.saidOf
import uz.bitik.viewer.BarRoom
import uz.bitik.viewer.ViewerBottom
import uz.bitik.viewer.ViewerCard
import uz.bitik.viewer.ViewerTop

// The viewer as a whole: everything that lies over a document, without the document. What is seen is what :core:rules makes of the same messages that the page sends
// (tests/fixtures/viewer.tsv), so this also compares the two sides' ideas of what belongs together. The pieces are compared by themselves in ViewerChrome.kt and its neighbours.
// The menu is not here: it slides in, and a preview has only the first frame of that. ViewerScreenBehaviour opens it.

private class Deaf : Viewer.Screen<String> {
    override fun show(state: ViewerState) {}
    override fun tell(d: Long, command: Command) {}
    override fun file(token: String) = token
    override fun share(file: String) {}
    override fun openWith(file: String) {}
    override fun play(file: String) {}
    override fun landscape(on: Boolean) {}
    override fun night(on: Boolean) {}
    override fun back() {}
    override fun odd(what: Odd) { error("$what cannot be read") }
}

private const val PDF = """{"look":"bar","token":"t1","full":false,"tag":"PDF","fam":"pdf","name":"qidiruv.pdf","title":"","meta":["PDF","2,4 KB",["{n} sahifa",{"n":3}]],"edit":"","rows":["find","rot","fav"],"on":[],"pages":3}"""
private const val TXT = """{"look":"bar","token":"t2","full":false,"tag":"TXT","fam":"text","name":"qidiruv.txt","title":"","meta":[["Matn",{}],"4,2 KB","UTF-8",["{n} qator",{"n":"202"}]],"edit":"open","rows":["find","fav"],"on":[],"pages":0,"foot":{"seg":[["wrap",true],["copy",false]]}}"""
private const val SCAN = """{"look":"bar","token":"t3","full":false,"tag":"PDF","fam":"pdf","name":"skaner.pdf","title":"","meta":["PDF","1,3 KB",["{n} sahifa",{"n":1}]],"edit":"","rows":["find","rot","fav"],"on":[],"pages":1}"""
private const val JSON = """{"look":"bar","token":"t5","full":false,"tag":"JSON","fam":"text","name":"data.json","title":"","meta":[["Matn",{}],"64 B","UTF-8",["{n} qator",{"n":"10"}],"JSON"],"edit":"","rows":["find","fav"],"on":[],"pages":0,"foot":{"seg":[["pretty",true],["raw",false],["wrap",false],["copy",false]]}}"""
private const val HTML = """{"look":"bar","token":"t6","full":false,"tag":"HTML","fam":"text","name":"brick.html","title":"","meta":[["Matn",{}],"276 B","UTF-8"],"edit":"open","rows":["fav"],"on":[],"pages":0,"foot":{"seg":[["view",true],["src",false]]}}"""
private const val BOOK = """{"look":"bar","token":"t7","full":false,"tag":"XLSX","fam":"sheet","name":"varaqlar.xlsx","title":"","meta":["Excel","7,1 KB",["{n} varaq",{"n":6}],["{n} qator",{"n":1}]],"edit":"cells","rows":["find","fav"],"on":[],"pages":0,"foot":{"tabs":["Yanvar","Fevral","Birinçi çorak yakunlari (2026)","Aprel","Hisob-kitob va jami xarajatlar","Izoh"],"at":0}}"""
private const val WORD = """{"look":"bar","token":"t8","full":false,"tag":"DOCX","fam":"word","name":"oqish.docx","title":"","meta":["Word","40 KB",["{n} sahifa",{"n":4}]],"edit":"open","rows":["find","land","fav"],"on":[],"pages":0,"read":{"mode":"read","size":100,"modes":true,"busy":false,"preview":0}}"""
private const val PHOTO = """{"look":"photo","token":"t4","full":false,"tag":"JPG","fam":"image","name":"foto-kichik.jpg","title":"","meta":[["Rasm",{}],"105 KB"],"edit":"","rows":["rot","fav"],"on":[],"pages":0}"""

private const val SOUND = """{"look":"bar","token":"t9","full":false,"tag":"MP3","fam":"audio","name":"ovoz.mp3","title":"","meta":[["Audio",{}],"453 B"],"edit":"","rows":["fav"],"on":[],"pages":0,"place":{"is":"card","says":[["Bu audio yoki videoni içki pleyer öqiy olmadi.",{}]],"size":"453 B","acts":["play","with","share"]}}"""
private const val VIDEO = """{"look":"bar","token":"t10","full":false,"tag":"MP4","fam":"video","name":"video.mp4","title":"","meta":[["Video",{}],"141 KB"],"edit":"","rows":["fav"],"on":[],"pages":0,"place":{"is":"media","says":[["telefon pleyerida oçiladi",{}]],"size":"141 KB","acts":["play"]}}"""

/** The document [facts], and what then happens to it. */
@Composable
private fun Bars(facts: String, then: Viewer<String>.() -> Unit = {}) = Screen {
    val state = remember { Viewer(Deaf()).apply { facts(1, ViewerFacts.read(facts)); then() } }
    val lang = checkNotNull(Lang.ofCode(parityLang()))
    val colors = BitikTheme.colors
    Box(Modifier.fillMaxSize().background(if (state.state.facts!!.look == Look.PHOTO) colors.photoBackground else colors.desk))
    val room = remember { BarRoom(state) }
    ViewerCard(state.state.card, state.state.facts!!.isFull, lang, state, room = room)
    ViewerTop(state.state, lang, state, room = room)
    ViewerBottom(state.state, lang, state)
}

/**
 * [content] some frames after it began ([Living]), drawn over the whole preview. The bar that searches asks for the focus by itself, and what is
 * seen of it, the browser's small cross too, comes a frame later: a preview has only the first one. As large as a [Screen]: the preview's own
 * room is counted at another density for the owner's phone ([OnThePhone]).
 */
@Composable
private fun Later(content: @Composable () -> Unit) = OnThePhone {
    val view = LocalView.current
    val phone = LocalConfiguration.current
    Spacer(Modifier.requiredSize(screenWidth(), screenHeight()).drawBehind {
        Living(view, size.width.toInt(), size.height.toInt()) { CompositionLocalProvider(LocalConfiguration provides phone, content = content) }.use { run(480); drawImage(picture().asImageBitmap()) }
    })
}

/** A PDF just opened: the counter is there for a while. */
@PreviewTest @ParityScreen @ParityScreenLanguages
@Composable
fun ScreenViewer() = Bars(PDF) { page(1, 1, true) }

@PreviewTest @ParityScreen @ParityScreenLanguages
@Composable
fun ScreenViewerFind() = Bars(TXT) { openFind() }

@PreviewTest @ParityScreen
@Composable
fun ScreenViewerText() = Bars(JSON)

@PreviewTest @ParityScreen
@Composable
fun ScreenViewerHtml() = Bars(HTML)

@PreviewTest @ParityScreen
@Composable
fun ScreenViewerSheets() = Bars(BOOK)

@PreviewTest @ParityScreen @ParityScreenLanguages
@Composable
fun ScreenViewerReader() = Bars(WORD)

/** Nothing can be found in a scanned document, and the page says why. The bar was opened again with the last word: it has the focus, and the word is selected. */
@PreviewTest @ParityScreen
@Composable
fun ScreenViewerNotext() = Later {
    Bars(SCAN) { type("zzzz"); openFind(); found(1, 1, "done", 0, 0); say(1, saidOf("Bu PDF skanerlangan: unda qidiriladigan matn yöq.", "{}"), "", 60_000, false) }
}

@PreviewTest @ParityScreen
@Composable
fun ScreenViewerPhoto() = Bars(PHOTO)

/** In the document's place. How high the bar over it is is heard a frame later, as in the app, and a preview has only the first one. */
@PreviewTest @ParityScreen @ParityScreenLanguages
@Composable
fun ScreenViewerCard() = Later { Bars(SOUND) }

@PreviewTest @ParityScreen
@Composable
fun ScreenViewerMedia() = Later { Bars(VIDEO) }

@PreviewTest @ParityScreen
@Composable
fun ScreenViewerPage() = Bars(PDF) { openPage() }

@PreviewTest @ParityScreen
@Composable
fun ScreenViewerName() = Bars(PDF) { openMenu(); tap(ViewerRow.FAVOURITE) }

@PreviewTest @ParityScreen @ParityScreenLanguages
@Composable
fun ScreenViewerAbout() {
    val rows = listOf(words("Nomi") to "qidiruv.pdf", words("Turi") to "PDF", words("Hajmi") to "2,4 KB", words("Sahifalar") to "3")
    Bars(PDF) { openMenu(); tap(ViewerRow.ABOUT); about(1, rows.joinToString(",", "[", "]") { (name, value) -> "[\"$name\",\"$value\"]" }) }
}
