package uz.bitik.gallery.behaviour

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.gallery.largetext.Unseen
import uz.bitik.i18n.Lang
import uz.bitik.rules.player.Engine
import uz.bitik.rules.player.Media
import uz.bitik.rules.player.MediaKind
import uz.bitik.rules.player.Player
import uz.bitik.rules.player.PlayerError
import uz.bitik.rules.player.PlayerState
import uz.bitik.rules.player.PlayerStatus
import uz.bitik.viewer.Played
import uz.bitik.viewer.PlayerKeys
import uz.bitik.viewer.PlayerScreen

/** A player without a file: it notes what it is told and arrives wherever it is sent. */
private class Stage(kind: MediaKind) : Engine, Player.Phone {
    val told = ArrayList<String>()
    var looks = 0
    override var position = 0L
        get() { looks++; return field }
    override fun play() { told += "play" }
    override fun pause() { told += "pause" }
    override fun seek(to: Long, exact: Boolean) { told += "seek ${to / 1000}" + if (exact) "" else " roughly"; position = to }
    override fun quiet(on: Boolean) {}
    var state by mutableStateOf(PlayerState())
    /** Out of sight nothing is composed: what the screen has is of before. */
    var isSeen = true
    var refuses = false
    override fun show(state: PlayerState) { if (isSeen) this.state = state }
    override fun takeSound() = !refuses
    override fun leaveSound() {}
    val file = Played(if (kind == MediaKind.VIDEO) "a.mp4" else "a.mp3", kind)
    val player = Player(kind, this, this).also { state = it.state }
}

/**
 * The player alive: a finger, a key and a screen reader each do what the rules have for them, and its buttons go by themselves only from over a picture that plays. The rules are
 * `PlayerTest`'s; here is what lies between them and a person. A real engine, headphones and calls are for a device.
 */
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun PlayerBehaves() = Behaves("PlayerBehaves", MediaKind.VIDEO) { video() }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun PlayerKeysBehave() = Behaves("PlayerKeysBehave", MediaKind.VIDEO) { keys() }
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun PlayerSoundBehaves() = Behaves("PlayerSoundBehaves", MediaKind.SOUND) { sound() }

@Composable private fun Behaves(name: String, kind: MediaKind, part: Fingers.() -> Unit) {
    val view = LocalView.current
    Unseen({
        val on = Stage(kind)
        val wrong = ArrayList<String>()
        val hand = Fingers(on, wrong)
        val screen = Living(view, 945, 2100, around = { PlayerKeys(it, on.player) }) {
            val isPreview = LocalInspectionMode.current
            CompositionLocalProvider(LocalInspectionMode provides true) { BitikTheme(dark = false) {
                CompositionLocalProvider(LocalInspectionMode provides isPreview) { PlayerScreen(on.state, on.file, Lang.UZ, on.player, { on.told += "back" }, { on.told += "open with" }) }
            } }
        }
        screen.use { hand.screen = this; hand.part() }
        check(wrong.isEmpty()) { "${wrong.size} things are wrong:\n${wrong.joinToString("\n")}".also { System.err.println("$name: $it") } }
    }) {}
}

private class Fingers(val on: Stage, val wrong: MutableList<String>) {
    lateinit var screen: Living
    val player get() = on.player
    fun <T> same(what: String, right: T, is_: T) { if (is_ != right) wrong += "$what: $is_, not $right" }
    /** What the engine is told when [act] is done. Whatever it is sent to, it has reached a frame later. */
    fun said(what: String, vararg right: String, ms: Int = 64, act: () -> Any?) { on.told.clear(); act(); repeat(ms / 16) { screen.frame(); player.sought() }; same(what, right.toList(), on.told.toList()) }
    fun tapped(text: String, vararg right: String) = said("a tap on «$text»", *right) { screen.place(text)?.let { screen.tap(it.center) } ?: run { wrong += "«$text» is not there" } }
    fun begin(length: Long = 200_000, hasPicture: Boolean = true) { player.front(true); player.prepared(Media(length, hasPicture = hasPicture)); screen.run(64) }
    fun slider() = screen.find("Ijro joyi").first()
    val isShown get() = screen.find("Ijro joyi").isNotEmpty()

    fun video() {
        same("before it is prepared", listOf("Orqaga"), screen.buttons()); same("not a word at once", 0, screen.find("Oçilmoqda…").size)
        screen.run(480); same("it takes a while", 1, screen.find("Oçilmoqda…").size)
        begin(); same("then there is no such word", 0, screen.find("Oçilmoqda…").size)
        same("the buttons", listOf("Orqaga", "10 soniya orqaga", "Pauza", "10 soniya oldinga"), screen.buttons()); same("the name", 1, screen.find("a.mp4").size)

        tapped("Pauza", "pause"); same("the button after that", 0, screen.find("Pauza").size); tapped("Ijro etiş", "play")
        tapped("10 soniya oldinga", "seek 10"); tapped("10 soniya oldinga", "seek 20"); tapped("10 soniya orqaga", "seek 10"); tapped("Orqaga", "back")

        // the time goes on by itself
        on.position = 65_000; screen.run(320); same("the times", 1, screen.find("1:05, jami 3:20").size)

        // the slider: a tap, a finger that takes it along, and one that only passes over it
        val at = slider().boundsInRoot
        said("a tap in the middle of the slider", "pause", "seek 100 roughly", "play", "seek 100") { screen.tap(at.center) }
        on.told.clear(); screen.drag(at.center, at.center + Offset(at.width / 4, 0f)); repeat(4) { screen.frame(); player.sought() }
        same("held it is still and let go it plays, there", listOf("pause", "play", "seek 153"), on.told.filter { "roughly" !in it }); same("and on the way it was elsewhere", true, on.told.any { "roughly" in it })
        said("a finger that goes up over the slider") { screen.drag(at.center, at.center - Offset(0f, 300f)) }

        // what a screen reader has of it: where it is, and a way to another place
        player.pause(); screen.run(32)
        same("where it is", "2:33, jami 3:20", slider().config.getOrNull(SemanticsProperties.StateDescription)); same("as a part", true, slider().config[SemanticsProperties.ProgressBarRangeInfo].let { it.range == 0f..1f && it != ProgressBarRangeInfo.Indeterminate && it.current in .76f..(.77f) })
        said("its own step", "seek 50 roughly", "seek 50") { slider().config[SemanticsActions.SetProgress].action!!(.25f) }; same("and it hears of that", "0:50, jami 3:20", slider().config[SemanticsProperties.StateDescription])

        // its step is one from where it is now, not from where it was when that was last said
        player.play(); on.position = 31_000; player.tick(); screen.run(64); player.used(); screen.run(64); on.position = 51_000; screen.run(320)
        val last = slider().config[SemanticsProperties.ProgressBarRangeInfo].current; same("said last", .155f, last)
        said("a step on", "pause", "seek 61 roughly", "play", "seek 61") { slider().config[SemanticsActions.SetProgress].action!!(last + 1f / 20) }
        said("and one back", "pause", "seek 51 roughly", "play", "seek 51") { slider().config.let { it[SemanticsActions.SetProgress].action!!(it[SemanticsProperties.ProgressBarRangeInfo].current - 1f / 20) } }
        player.pause(); screen.run(32); slider().config[SemanticsActions.SetProgress].action!!(.25f); repeat(4) { screen.frame(); player.sought() }

        // it hears nothing new every second while it plays
        player.play(); screen.run(64); on.position = 51_000; screen.run(320); val heard = slider().config[SemanticsProperties.StateDescription]
        on.position = 57_000; screen.run(320); same("said again while it plays", heard, slider().config[SemanticsProperties.StateDescription]); same("the times all the same", 1, screen.find("0:57, jami 3:20").size)

        // the buttons go by themselves, a tap brings them back, and they are gone at once for whoever does not see them
        val middle = { screen.picture().getPixel(472, 1050 - 70) ushr 24 }; val full = middle(); player.used(); screen.run(3_200); same("before their time is over", true, isShown); var left = 25; while (isShown && left-- > 0) screen.frame()
        same("when it is over", false, isShown); val now = middle(); same("they fade from what they are, not from a half of it: $now of $full", true, now > full * 8 / 10); screen.run(400)
        same("what is there then", listOf("Tugmalarni körsatiş"), screen.buttons()); screen.run(400)
        said("a tap where a button was, now it is hidden") { screen.tap(Offset(472f, 1050f)) }; same("the buttons after a tap", true, isShown)
        screen.run(400); screen.tap(Offset(472f, 500f)); screen.run(48); same("the buttons after another one", false, isShown); screen.run(400)
        screen.click("Tugmalarni körsatiş"); screen.run(48); same("as a screen reader does it", true, isShown)
        player.pause(); screen.run(6_000); same("paused they stay", true, isShown)
        screen.tap(Offset(472f, 500f)); screen.run(400); same("until a tap", false, isShown); screen.run(6_000); same("and do not come by themselves", false, isShown); screen.tap(Offset(472f, 500f)); screen.run(400); same("but with another one", true, isShown)

        // a call: the button does nothing, and that is said
        val busy = "Hozir ijro etib bölmaydi: ovoz band. Qönğiroq tugagaç, qayta bosing."
        on.refuses = true; tapped("Ijro etiş"); same("why it does not play", 1, screen.find(busy).size); on.refuses = false; tapped("Ijro etiş", "play"); same("no more of that", 0, screen.find(busy).size)

        // out of sight nobody looks at the engine, though the screen does not know of it yet; and in sight again somebody does
        on.isSeen = false; player.front(false); on.looks = 0; screen.run(1_600); same("how often it is looked at out of sight", 0, on.looks); on.isSeen = true; player.front(true); screen.run(640); same("and in sight", true, on.looks > 0)

        // half of a screen on its side: everything is there, and nothing lies on anything else
        screen.turn(1680, 472); screen.run(400); val places = listOf("Orqaga", "10 soniya orqaga", "Pauza", "10 soniya oldinga", "Ijro joyi").map { it to screen.place(it)!! }
        for ((a, at_) in places) { if (at_.height < 115 || a != "Ijro joyi" && kotlin.math.abs(at_.width - at_.height) > 1.5f || at_.top < 0 || at_.bottom > 472) wrong += "$a in a low window: $at_"; for ((b, other) in places) if (a < b && at_.overlaps(other)) wrong += "$a lies on $b in a low window: $at_, $other" }
        tapped("Pauza", "pause"); tapped("Ijro etiş", "play"); screen.turn(945, 2100); screen.run(400)
        player.play(); player.reader(true); screen.run(6_000); same("and with a screen reader", true, isShown); player.reader(false)

        player.failed(PlayerError.DAMAGED); screen.run(64); same("an error", listOf("Orqaga", "Boşqa ilovada oçiş"), screen.buttons()); same("what it says", 1, screen.find("Video buzilgan: uni ijro etib bölmaydi.").size)
        same("no slider under it", false, isShown); tapped("Boşqa ilovada oçiş", "open with"); tapped("Orqaga", "back")
    }

    fun keys() {
        begin()          // a phone in a hand: no button can have the focus
        said("the button of the headphones", "pause") { screen.key(KeyEvent.KEYCODE_HEADSETHOOK) }; said("space", "play") { screen.key(KeyEvent.KEYCODE_SPACE) }
        tapped("Pauza", "pause"); said("the button of the headphones after a tap", "play") { screen.key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
        screen.touchMode(false)
        said("an arrow, with the focus nowhere", "seek 10") { screen.key(KeyEvent.KEYCODE_DPAD_RIGHT) }; said("and back", "seek 0") { screen.key(KeyEvent.KEYCODE_DPAD_LEFT) }
        said("one that is held", "seek 10") { screen.key(KeyEvent.KEYCODE_DPAD_RIGHT, repeat = 3) }
        said("space", "pause") { screen.key(KeyEvent.KEYCODE_SPACE) }; said("and again", "play") { screen.key(KeyEvent.KEYCODE_SPACE) }; said("held") { screen.key(KeyEvent.KEYCODE_SPACE, repeat = 1) }
        said("the button of the headphones", "pause") { screen.key(KeyEvent.KEYCODE_HEADSETHOOK) }; said("play", "play") { screen.key(KeyEvent.KEYCODE_MEDIA_PLAY) }; said("it plays already") { screen.key(KeyEvent.KEYCODE_MEDIA_PLAY) }

        screen.key(KeyEvent.KEYCODE_DPAD_DOWN); screen.frame()
        val order = ArrayList<String?>(); order += screen.focusedText(); repeat(4) { screen.key(KeyEvent.KEYCODE_TAB); screen.frame(); order += screen.focusedText() }
        same("Tab goes through it", listOf("Orqaga", "10 soniya orqaga", "Pauza", "10 soniya oldinga", "Ijro joyi"), order)
        said("an arrow on the slider", "seek 20") { screen.key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        same("and the focus stays", "Ijro joyi", screen.focusedText())

        // a finger takes over while a button has the focus, and then the buttons go
        same("a button has it", "Pauza", screen.key(KeyEvent.KEYCODE_TAB, shift = true).let { screen.frame(); screen.key(KeyEvent.KEYCODE_TAB, shift = true); screen.frame(); screen.focusedText() })
        screen.touchMode(true); player.used(); screen.run(4_000); same("they are gone", false, isShown)
        said("the button of the headphones finds the player", "pause") { screen.key(KeyEvent.KEYCODE_HEADSETHOOK) }; said("and again", "play") { screen.key(KeyEvent.KEYCODE_HEADSETHOOK) }
        screen.touchMode(false)

        player.used(); screen.run(4_000); same("they go under the keys too", false, isShown); same("and nothing has the focus", null, screen.focusedText())
        said("the keys go on: space", "pause") { screen.key(KeyEvent.KEYCODE_SPACE) }; said("and again", "play") { screen.key(KeyEvent.KEYCODE_SPACE) }; screen.run(4_000)
        said("the first key only brings them back") { screen.key(KeyEvent.KEYCODE_ENTER) }; same("there they are", true, isShown)
        screen.run(3_000); screen.key(KeyEvent.KEYCODE_TAB); screen.run(3_000); same("whoever goes through them keeps them", true, isShown)
        player.failed(PlayerError.UNREADABLE); screen.run(64); said("no arrow after an error") { screen.key(KeyEvent.KEYCODE_DPAD_RIGHT); screen.key(KeyEvent.KEYCODE_SPACE, repeat = 1) }
    }

    fun sound() {
        same("before it is prepared nothing jumps later", listOf("Orqaga", "10 soniya orqaga (off)", "Ijro etiş (off)", "10 soniya oldinga (off)"), screen.buttons()); val before = screen.place("Ijro etiş")
        begin(hasPicture = false); same("the buttons", listOf("Orqaga", "10 soniya orqaga", "Pauza", "10 soniya oldinga"), screen.buttons()); same("where they were", before, screen.place("Pauza"))
        screen.run(6_000); screen.tap(Offset(472f, 2000f)); screen.run(400); same("they stay", true, isShown)
        tapped("Pauza", "pause"); tapped("Ijro etiş", "play")
        player.ended(); screen.run(32); same("at the end", 1, screen.find("3:20, jami 3:20").size); tapped("Ijro etiş", "seek 0", "play")
        // half of a phone on its side: the buttons are under the edge, and a finger finds them
        screen.turn(2100, 520); screen.run(32); same("the button is under the edge", true, screen.place("Pauza")!!.center.y > 520)
        screen.drag(Offset(300f, 480f), Offset(300f, 180f)); same("and comes up", true, screen.place("Pauza")!!.center.y < 520); tapped("Pauza", "pause"); screen.turn(945, 2100); screen.run(32)
        player.failed(PlayerError.UNPLAYABLE); screen.run(32); same("its own words for an error", 1, screen.find("Bu telefon bu audioni ijro eta olmadi. Boşqa ilova oça olişi mumkin.").size); same("the name", 1, screen.find("a.mp3").size)
        same("nothing is on", PlayerStatus.FAILED, on.state.status)
    }
}
