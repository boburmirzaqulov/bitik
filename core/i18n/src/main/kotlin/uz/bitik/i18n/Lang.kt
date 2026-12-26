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

        /**
         * The language the user chose ([saved], a [code]), else the phone's ([systemLocaleTag], BCP 47), else Uzbek.
         *
         * Two things are open until the first native screen calls this:
         * - [saved] must be the user's EXPLICIT choice, null when there is none. The web side keeps that only in
         *   localStorage "bitik.lang". The Android preference "lang" is NOT it: the page rewrites it at every start
         *   with the language in effect, so passing it here would ignore every later change of the phone's language.
         * - [systemLocaleTag] must be derived the way the WebView derives `navigator.language`. The two differ: a
         *   phone set to Uzbek Cyrillic tells the page "uz-UZ" (Chromium leaves the script out) while its list of languages starts with "uz-Cyrl-UZ", and
         *   then the native screen would be in Cyrillic and the page in Latin.
         */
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
