package uz.bitik.i18n

import java.math.BigDecimal

/**
 * The words of the interface: T() of web/i18n-core.js. The key is the Uzbek text itself, as in web/i18n-dict.js.
 * Each language's table is built when that language is first asked for and never changes after that.
 */
object Words {
    private val tables = Lang.entries.map { lang -> lazy { table(lang) } }

    /**
     * [source] in [lang], its {placeholders} filled from [vars]; one without a value stays as it is written.
     * A text that is not in the dictionary comes back in Uzbek (for [Lang.UZC]: in Cyrillic).
     */
    fun t(source: String, lang: Lang, vars: Map<String, Any?> = emptyMap()): String {
        if (lang == Lang.UZ) return fill(source, vars)
        val text = tables[lang.ordinal].value[source] ?: if (lang == Lang.UZC) UzbekCyrillic.of(source) else source
        val filled = fill(text, vars)
        return if (lang == Lang.EN) singular(filled) else filled
    }

    /** Every key of the dictionary, in its order. */
    internal fun keys(): List<String> = Dictionary.uz().asList()

    private fun table(lang: Lang): Map<String, String> {
        val keys = Dictionary.uz()
        val texts = when (lang) {
            Lang.UZ -> keys
            Lang.EN -> Dictionary.en()
            Lang.RU -> Dictionary.ru()
            Lang.KAA -> Dictionary.kaa()
            Lang.UZC -> {
                val byHand = Dictionary.cyrillicKeys().zip(Dictionary.cyrillicTexts()).toMap()
                Array(keys.size) { byHand[keys[it]] ?: UzbekCyrillic.of(keys[it]) }
            }
        }
        val table = HashMap<String, String>(keys.size * 2)
        for (i in keys.indices) table[keys[i]] = texts[i]
        return table
    }

    private fun fill(text: String, vars: Map<String, Any?>): String {
        if (vars.isEmpty() || '{' !in text) return text
        val out = StringBuilder(text.length + 16)
        var i = 0
        while (i < text.length) {
            val end = placeholderEnd(text, i)
            val value = if (end < 0) null else vars[text.substring(i + 1, end - 1)]
            if (value == null) out.append(text[i++]) else { out.append(shown(value)); i = end }
        }
        return out.toString()
    }

    /** Numbers as JavaScript writes them: 2.0 is "2" and 12345678.0 has no exponent (it would have one from 1e21 up). */
    private fun shown(value: Any): String = when {
        value is Double && value.isFinite() || value is Float && value.isFinite() ->
            BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
        else -> value.toString()
    }

    private val COUNTED = arrayOf("page", "file", "row", "sheet", "slide", "word", "character", "paragraph", "column", "record", "JSON record")

    /** "1 pages" -> "1 page"; not in "11 pages", "2,1 pages" or "1 pagesize". */
    private fun singular(text: String): String {
        var out: StringBuilder? = null
        var copied = 0
        var one = text.indexOf("1 ")
        while (one >= 0) {
            if (one == 0 || text[one - 1] !in "0123456789.,") {
                val noun = COUNTED.firstOrNull { text.startsWith(it, one + 2) && isPluralEnd(text, one + 2 + it.length) }
                if (noun != null) {
                    val s = one + 2 + noun.length
                    out = (out ?: StringBuilder(text.length)).append(text, copied, s)
                    copied = s + 1
                }
            }
            one = text.indexOf("1 ", one + 1)
        }
        return out?.append(text, copied, text.length)?.toString() ?: text
    }

    private fun isPluralEnd(text: String, at: Int) =
        at < text.length && text[at] == 's' && (at + 1 == text.length || !isWordChar(text[at + 1]))
}
