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
         * The language the user chose ([saved], a [code]; null: none), else the phone's ([systemLocaleTag], BCP 47, see [phone]), else Uzbek.
         * [saved] must be the user's own choice: the Android preference "lang" is not, it holds the language in effect.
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

        /**
         * The phone's language as Bitik takes it, for [pick]. [page]: what a page heard from the WebView (navigator.language; null: no page was asked),
         * [list]: the first of the phone's own list. They differ in one thing: Chromium leaves the script out, so a phone in Uzbek Cyrillic
         * tells the page "uz-UZ". Bitik has been in Latin letters there since its first version, and an update must not change that: the
         * script counts only where Bitik was installed new since 3.14 ([newInstall]).
         */
        fun phone(page: String?, list: String?, newInstall: Boolean): String? {
            val inCyrillic = list.orEmpty().startsWith(CYRILLIC, ignoreCase = true)
            return if (inCyrillic && newInstall) list else page ?: if (inCyrillic) "uz" + list.orEmpty().drop(CYRILLIC.length) else list
        }

        private const val CYRILLIC = "uz-Cyrl"
    }
}
