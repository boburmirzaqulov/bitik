package uz.bitik.i18n

import java.util.Locale

/**
 * The languages of the interface, in the order of the picker.
 * [code] is what is stored (localStorage "bitik.lang" on the web side), [label] and [short] are what the picker and
 * its button show, [tag] is the BCP 47 tag of texts in this language.
 */
enum class Lang(val code: String, val label: String, val short: String, val tag: String) {
    UZ("uz", "Özbekça", "ÖZ", "uz"),
    UZC("uzc", "Ўзбекча", "ЎЗ", "uz-Cyrl"),
    KAA("kaa", "Qaraqalpaqsha", "QQ", "kaa"),
    RU("ru", "Русский", "RU", "ru"),
    EN("en", "English", "EN", "en");

    companion object {
        fun ofCode(code: String?): Lang? = entries.firstOrNull { it.code == code }

        /** The language the user chose ([saved], a [code]), else the phone's ([systemLocaleTag], BCP 47), else Uzbek. */
        fun pick(saved: String?, systemLocaleTag: String?): Lang {
            ofCode(saved)?.let { return it }
            val tag = systemLocaleTag.orEmpty().lowercase(Locale.ROOT)
            return when {
                tag.startsWith("uz-cyrl") -> UZC
                tag.startsWith("kaa") -> KAA
                tag.startsWith("ru") -> RU
                tag.startsWith("en") -> EN
                else -> UZ
            }
        }
    }
}
