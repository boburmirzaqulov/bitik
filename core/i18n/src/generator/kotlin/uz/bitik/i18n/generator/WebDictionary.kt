package uz.bitik.i18n.generator

/** One line of the dictionary: the Uzbek source text (the key) and its translations. */
data class Row(val uz: String, val en: String, val ru: String, val kaa: String)

class DictionaryError(line: Int, message: String) : Exception("web/i18n-dict.js:$line: $message")

/** The rows, and the Uzbek Cyrillic texts that are written by hand instead of being derived ([cyrillic]). */
class WebDictionary(val rows: List<Row>, val cyrillic: Map<String, String>)

// The code around the rows, compared word by word. If it changes, the web side may mean something else by the same
// rows, so the build stops and a person looks.
private const val HEAD = "(function(){ const R = ["
private const val MIDDLE = """; const D = { en: {}, ru: {}, kaa: {} };
    for (const [uz, en, ru, kaa] of R) { D.en[uz] = en; D.ru[uz] = ru; D.kaa[uz] = kaa; }
    D.uzc = {"""
private const val TAIL = "; window.BITIK_DICT = D; })();"

/** Reads web/i18n-dict.js without running it. Accepts only the shape the file has; the rest is a [DictionaryError]. */
fun parseDictionary(source: String): WebDictionary = Parser(tokens(source)).file()

private class Parser(private val tokens: List<Token>) {
    private var at = 0
    private val here get() = tokens[at]

    fun file(): WebDictionary {
        code(HEAD)
        val rows = LinkedHashMap<String, Row>()
        list("]") {
            val line = here.line
            val row = row()
            if (rows.put(row.uz, row) != null) throw DictionaryError(line, "the key '${row.uz}' is there twice")
        }
        if (rows.isEmpty()) throw DictionaryError(here.line, "the dictionary has no rows")
        code(MIDDLE)
        val cyrillic = LinkedHashMap<String, String>()
        list("}") {
            val line = here.line
            val key = text()
            code(":")
            // the web side finds overrides by dictionary key: one without a row would never be shown
            if (key !in rows) throw DictionaryError(line, "a Cyrillic override for '$key', which is not in the dictionary")
            if (cyrillic.put(key, text()) != null) throw DictionaryError(line, "two Cyrillic overrides for '$key'")
        }
        code(TAIL)
        if (here.kind != Kind.END) throw DictionaryError(here.line, "$here after the end of the dictionary")
        return WebDictionary(rows.values.toList(), cyrillic)
    }

    private fun row(): Row {
        val line = here.line
        code("[")
        val cells = ArrayList<String>()
        list("]") { cells += text() }
        if (cells.size != 4) throw DictionaryError(line, "a row has ${cells.size} texts instead of 4: $cells")
        return Row(cells[0], cells[1], cells[2], cells[3])
    }

    /** Items with commas between them (one after the last is allowed, as in JavaScript), up to and including [close]. */
    private fun list(close: String, item: () -> Unit) {
        while (!here.isCode(close)) {
            item()
            if (here.isCode(",")) at++
            else if (!here.isCode(close)) throw DictionaryError(here.line, "expected ',' or '$close', found $here")
        }
        at++
    }

    private fun text(): String {
        if (here.kind != Kind.TEXT) throw DictionaryError(here.line, "expected a quoted text, found $here")
        if (here.value.isBlank()) throw DictionaryError(here.line, "an empty text")
        return tokens[at++].value
    }

    private fun code(expected: String) {
        for (e in tokens(expected)) {
            if (e.kind == Kind.END) return
            if (!here.isCode(e.value)) throw DictionaryError(here.line, "expected '${e.value}', found $here")
            at++
        }
    }
}
