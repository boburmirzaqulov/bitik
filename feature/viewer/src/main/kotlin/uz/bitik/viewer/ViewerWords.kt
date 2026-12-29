package uz.bitik.viewer

import uz.bitik.design.components.CardAction
import uz.bitik.design.components.Fact
import uz.bitik.design.components.FileFamily
import uz.bitik.design.components.FindCount
import uz.bitik.design.components.FindWords
import uz.bitik.design.components.MenuItem
import uz.bitik.design.components.NameDialogWords
import uz.bitik.design.components.PageDialogWords
import uz.bitik.design.components.QuestionWords
import uz.bitik.design.components.ReaderWords
import uz.bitik.design.components.TextFootWords
import uz.bitik.design.icons.BitikIcons
import uz.bitik.design.icons.BitikSvg
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import uz.bitik.rules.Family
import uz.bitik.rules.viewer.Ask
import uz.bitik.rules.viewer.CardButton
import uz.bitik.rules.viewer.Edit
import uz.bitik.rules.viewer.FindBar
import uz.bitik.rules.viewer.Found
import uz.bitik.rules.viewer.ShownCard
import uz.bitik.rules.viewer.ViewerFacts
import uz.bitik.rules.viewer.ViewerRow
import uz.bitik.rules.viewer.ViewerState
import uz.bitik.rules.viewer.Window

// What the state says, in the words, icons and colours of the pieces: web/index.html has the same in menuRows(), setFindCount(), fileFacts(), askUnsaved() and askFormula().

/** Every text of this module is asked for here, by its key: ViewerWordsTest looks for each of them in the dictionary. */
internal fun Lang.say(source: String, vararg vars: Pair<String, Any>): String = Words.t(source, this, vars.toMap())

/** The line under the name: "PDF · 2,4 KB · 3 sahifa". */
internal fun ViewerFacts.line(lang: Lang) = meta.joinToString(" · ") { it.text(lang) }

internal val Family.look: FileFamily get() = when (this) {
    Family.ARCHIVE -> FileFamily.Archive
    Family.WORD -> FileFamily.Word
    Family.SHEET -> FileFamily.Sheet
    Family.SLIDE -> FileFamily.Slide
    Family.PDF -> FileFamily.Pdf
    Family.TEXT -> FileFamily.Text
    Family.IMAGE -> FileFamily.Image
    Family.VIDEO -> FileFamily.Video
    Family.AUDIO -> FileFamily.Audio
    Family.OTHER -> FileFamily.Other
}

/** The counter of the find bar. [first]: the question with which it was opened. */
internal fun countOf(find: FindBar, first: Int): FindCount {
    val found = find.found
    return when {
        find.asked.isBlank() -> if (find.seq == first) FindCount.Untouched else FindCount.Empty          // the page is asked too, but there is nothing to look for
        found == null -> FindCount.busy()
        found.state == Found.State.BUSY -> FindCount.busy(found.all.takeIf { it > 0 })          // the page's first word about a search is 0, and it shows "…" alone then
        else -> FindCount.found(found.at, found.all, more = found.state == Found.State.MORE)
    }
}

/**
 * The rows of ⋮. Every one says that it stays: a tap on another row closes the sheet and then does its work, for [MenuSheet][uz.bitik.design.components.MenuSheet], and by then the
 * state would have no menu any more, whose row could be tapped. So the state closes it, in the same step.
 */
internal fun menuOf(state: ViewerState, lang: Lang, tap: (ViewerRow) -> Unit): List<MenuItem> = state.rows.map { row ->
    val isOn = state.isOn(row)
    fun item(icon: BitikSvg, text: String, value: String? = null, checked: Boolean? = null) = MenuItem(row.id, icon, text, value, checked, stay = true) { tap(row) }
    when (row) {
        ViewerRow.FIND -> item(BitikIcons.Search, lang.say("Hujjatdan qidiriş"))
        ViewerRow.PAGE -> item(BitikIcons.Page, lang.say("Sahifaga ötiş"), value = pagesOf(state))
        ViewerRow.TURN -> item(BitikIcons.Rotl, lang.say("Çapga buriş"))
        ViewerRow.LANDSCAPE -> item(BitikIcons.Land, lang.say("Ekranni yotqiziş"), checked = isOn)
        ViewerRow.NIGHT -> item(BitikIcons.Moon, lang.say("Tungi öqiş"), checked = isOn)
        ViewerRow.FAVOURITE -> if (isOn) item(BitikIcons.StarFilled, lang.say("Tanlanganlardan olib taşlaş")) else item(BitikIcons.Star, lang.say("Tanlanganlarga qöşiş"))
        ViewerRow.NAME -> item(BitikIcons.Tag, lang.say("Nomini özgartiriş"))
        ViewerRow.SHARE -> item(BitikIcons.MenuShare, lang.say("Ulaşiş"))
        ViewerRow.OPEN_WITH -> item(BitikIcons.MenuExt, lang.say("Boşqa ilovada oçiş"))
        ViewerRow.SAVE -> item(BitikIcons.Down, lang.say("Qurilmaga saqlaş"))
        ViewerRow.EDIT -> item(BitikIcons.Edit, if (state.facts?.edit == Edit.OPEN) lang.say("Bitik muharririda tahrirlaş") else lang.say("Jadvalni tahrirlaş"))
        ViewerRow.ABOUT -> item(BitikIcons.Info, lang.say("Fayl haqida"))
    }
}

/** Why the file is not shown, and its size: `cardText()` of the page. */
internal fun textOf(card: ShownCard, lang: Lang): String {
    val says = card.says.joinToString(". ") { it.text(lang) }
    return listOf(card.size, says).filter { it.isNotEmpty() }.let { if (card.isMedia) it.joinToString(" · ") else it.reversed().joinToString("\n") }
}

/** What can be done with the file. The first is the one in colour. */
internal fun actionsOf(card: ShownCard, lang: Lang, tap: (CardButton) -> Unit): List<CardAction> = card.buttons.map { button ->
    when (button) {
        CardButton.SAVE -> CardAction(lang.say("Qurilmaga saqlaş"), BitikIcons.Down) { tap(button) }
        CardButton.PLAY -> CardAction(lang.say("Telefon pleyerida oçiş")) { tap(button) }
        CardButton.OPEN_WITH -> CardAction(lang.say("Boşqa ilovada oçiş"), BitikIcons.Ext) { tap(button) }
        CardButton.SHARE -> CardAction(lang.say("Ulaşiş"), BitikIcons.Share) { tap(button) }
    }
}

/** "7 / 12" */
internal fun pagesOf(state: ViewerState) = "${state.page.no} / ${state.facts?.pages ?: 0}"

/** What "Fayl haqida" shows; null: the page is still being asked. A page that does not answer is not waited for: what the bar knows is shown. */
internal fun aboutOf(about: Window.About, facts: ViewerFacts, lang: Lang): List<Fact>? =
    about.rows?.map { (name, value) -> Fact(name, value) }
        ?: if (about.isLate) listOf(Fact(lang.say("Nomi"), facts.title.ifEmpty { facts.name }), Fact(lang.say("Turi"), facts.line(lang))) else null

internal fun findWords(lang: Lang) =
    FindWords(lang.say("Qidiriş…"), lang.say("Hujjatdan qidiriş"), lang.say("Tozalaş"), lang.say("Oldingi"), lang.say("Keyingi"), lang.say("Yopiş"))

internal fun pageWords(pages: Int, lang: Lang) =
    PageDialogWords(lang.say("Sahifaga ötiş"), lang.say("Sahifa raqami") + " (1–$pages)", lang.say("1 dan {n} gaça raqam yozing.", "n" to pages), lang.say("Bekor qiliş"), lang.say("Ötiş"))

internal fun nameWords(adds: Boolean, lang: Lang) = NameDialogWords(
    if (adds) lang.say("Tanlanganlarga qöşiş") else lang.say("Nomini özgartiriş"), lang.say("Nomi"), lang.say("Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi."),
    lang.say("Tozalaş"), lang.say("Bekor qiliş"), lang.say("Saqlaş"),
)

internal fun footWords(lang: Lang) = TextFootWords(lang.say("Çiroyli"), lang.say("Asl"), lang.say("Qatorni öraş"), lang.say("Nusxa"))

internal fun readerWords(lang: Lang) =
    ReaderWords(lang.say("Öqiş"), lang.say("Sahifa"), lang.say("Hujjat körinişi"), lang.say("Matn ölçami"), lang.say("Kiçikroq matn"), lang.say("Kattaroq matn"))

/** A question of the page: its words, and what its first button answers. The second one is always "without it". */
internal fun questionOf(about: Ask.About, lang: Lang): Pair<QuestionWords, Ask.Answer> = when (about) {
    Ask.About.CLOSE, Ask.About.OPEN ->
        QuestionWords(lang.say("Jadvaldagi özgarişlar saqlanmagan."), lang.say("Saqlaş"), lang.say("Saqlamasdan çiqiş"), lang.say("Bekor qiliş")) to Ask.Answer.SAVE
    Ask.About.EDIT_END -> QuestionWords(lang.say("Özgarişlar saqlanmagan."), lang.say("Saqlaş"), lang.say("Saqlamasdan tugatiş"), lang.say("Bekor qiliş")) to Ask.Answer.SAVE
    Ask.About.FORMULA -> QuestionWords(lang.say("Formula oxirigaça yozilmagan."), lang.say("Tahrirlaş"), lang.say("Formulasiz davom etiş")) to Ask.Answer.EDIT
}
