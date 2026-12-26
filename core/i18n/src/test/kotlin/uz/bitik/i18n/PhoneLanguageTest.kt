package uz.bitik.i18n

import kotlin.test.assertEquals
import kotlin.test.Test

/** Which language a phone speaks, as Bitik takes it: a phone in Uzbek Cyrillic is one thing for a new user and another for whoever had Bitik in Latin letters there. */
class PhoneLanguageTest {
    private fun starts(page: String?, list: String?, new: Boolean, saved: String? = null) = Lang.pick(saved, Lang.phone(page, list, new))

    @Test fun `Uzbek Cyrillic counts only where Bitik was installed new`() {
        for (list in listOf("uz-Cyrl-UZ", "uz-Cyrl", "uz-cyrl-UZ", "uz-Cyrl-KZ-u-ca-gregory")) for (page in listOf("uz-UZ", "uz", null)) {
            assertEquals(Lang.UZC, starts(page, list, true), "$page, $list")
            assertEquals(Lang.UZ, starts(page, list, false), "$page, $list: as it always was")
        }
    }

    @Test fun `what the user chose wins, on every phone`() {
        for (l in Lang.entries) for (new in listOf(true, false)) assertEquals(l, starts("uz-UZ", "uz-Cyrl-UZ", new, l.code))
    }

    @Test fun `every other phone speaks what its page hears, and the same where no page is asked`() {
        for ((tag, lang) in listOf("uz-UZ" to Lang.UZ, "uz-Latn-UZ" to Lang.UZ, "ru-RU" to Lang.RU, "kaa-UZ" to Lang.KAA, "en-US" to Lang.EN, "de-DE" to Lang.UZ, "kk-Cyrl-KZ" to Lang.UZ, "" to Lang.UZ)) for (new in listOf(true, false)) {
            assertEquals(lang, starts(tag, tag, new), tag); assertEquals(lang, starts(null, tag, new), tag)
            assertEquals(Lang.RU, starts("ru-RU", tag, new), "the page's word goes before the list")
        }
        assertEquals(Lang.UZ, starts(null, null, true)); assertEquals(Lang.UZ, starts(null, null, false))
    }
}
