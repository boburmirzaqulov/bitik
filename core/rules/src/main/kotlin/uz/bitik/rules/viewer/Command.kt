package uz.bitik.rules.viewer

import kotlin.math.roundToInt

/** What the page is told: `window.bitikViewer(d, what, value)`. [value] is JavaScript. An example of each stands in tests/fixtures/viewer.tsv. */
sealed class Command(val what: String, val value: String = "null") {
    /** The room that the bars take, in CSS pixels. For the page and not for a document: d is 0. [read]: what the reading buttons are higher than their usual line. */
    data class Room(val top: Double, val find: Double, val foot: Double, val read: Double) :
        Command("room", """{"top":${short(top)},"find":${short(find)},"foot":${short(foot)},"read":${short(read)}}""")
    data class Full(val on: Boolean) : Command("full", "$on")
    /** Opens the strip of the find bar in the page too, also with "" for nothing to look for yet; [FindEnd] closes it. */
    data class Find(val seq: Int, val text: String) : Command("find", """{"seq":$seq,"text":${Json.quote(text)}}""")
    data class Step(val by: Int) : Command("step", "$by")
    data object FindEnd : Command("findEnd")
    data class Page(val no: Int) : Command("page", "$no")
    /** "rot", "save", "edit", "unfav"; "find" where the page has its own find bar. */
    data class Row(val id: String) : Command("row", Json.quote(id))
    /** "Tungi öqiş", while the lists have not moved to this side: the page is the one that keeps the setting then, and hears of no change that is made here. */
    data class Night(val on: Boolean) : Command("night", "$on")
    data class Name(val adds: Boolean, val text: String) : Command("name", """{"as":"${if (adds) "add" else "rename"}","text":${Json.quote(text)}}""")
    data class FootTap(val button: FootButton) : Command("foot", Json.quote(button.id))
    data class Sheet(val at: Int) : Command("tab", "$at")
    data class Mode(val mode: ReadMode) : Command("read", """{"mode":"${mode.id}"}""")
    data class Size(val by: Int) : Command("read", """{"step":$by}""")
    data class Zoom(val by: Int) : Command("zoom", "$by")
    data class Answer(val no: Long, val answer: Ask.Answer) : Command("answer", """{"no":$no,"value":"${answer.id}"}""")
    /** "Qaytariş" of a toast. It outlives its document, so d is 0. */
    data class Undo(val no: Long) : Command("undo", "$no")
    /** The page returns the rows of "Fayl haqida": [readAbout]. */
    data object About : Command("facts")
    /** "Orqaga" in the bar: a folder up in an archive, or the document is closed. */
    data object Leave : Command("leave")

    /** Its value is what the page returns: false if [d] is not what it shows, and also from a page that has none of this. */
    fun script(d: Long): String = "window.bitikViewer?window.bitikViewer($d,\"$what\",$value):false"
}

/** Hundredths of a pixel, and never 1.0E-5. */
private fun short(px: Double): String {
    val n = if (px.isFinite()) (px.coerceIn(0.0, 10_000.0) * 100).roundToInt() else 0
    return if (n % 100 == 0) "${n / 100}" else "${n / 100}.${"${n % 100}".padStart(2, '0').trimEnd('0')}"
}
