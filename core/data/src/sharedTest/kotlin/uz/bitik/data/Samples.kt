package uz.bitik.data

/** Stored texts as the page writes them (JSON.stringify), taken from the code that writes them. No real files.
 *  Shared by the tests on the JVM (src/test) and on a phone (src/androidTest). */
internal object Samples {
    /** addRecent(): the second is from a source that did not say how big the file is. */
    const val RECENT = """[{"uri":"content://docs/document/primary%3ADownload%2Fhisobot.pdf","name":"Hisobot 2026.PDF","mime":"application/pdf","size":123456,"t":1766500000000},{"uri":"content://media/external/file/42","name":"rasm.jpg","mime":"image/jpeg","size":-1,"t":1766400000000}]"""

    /** addFav(): with a title, a private copy, one from inside an archive; then one without the newer fields. */
    const val FAVOURITES = """[{"id":"fmabc1234","uri":"content://uz.bitik.muharrir.fav/0123456789abcdef/2_5287.pdf","src":"content://org.telegram.messenger.provider/media/2_5287.pdf","name":"2_5287.pdf","mime":"application/pdf","size":5000,"t":1766500000001,"copied":true,"title":"Ijara şartnomasi"},{"id":"fmabc5678","uri":"content://uz.bitik.muharrir.fav/00/ichki.docx","src":"arc:arxiv.zip/papka/ichki.docx","name":"ichki.docx","mime":"","size":0,"t":1766500000002,"copied":true},{"id":"fold","uri":"content://docs/document/7","name":"eski.doc"}]"""

    /** savePos(): a PDF, a sheet, a Word page in the reading view, a turned photo, and a record of the first version (no page count). */
    const val POSITIONS = """{"Hisobot 2026.PDF|123456":{"t":1766500000000,"y":0.51234,"x":0,"z":1.25,"p":6,"f":0.0312,"n":12},"arxiv.zip/papka/jadval.xlsx|900":{"t":1766500000001,"y":0.1,"x":0.25,"z":1,"s":2},"ichki.docx|0":{"t":1766500000002,"y":0.75,"x":0,"z":1,"a":{"i":14,"o":0.5}},"rasm.jpg|77":{"t":1766500000003,"y":0,"x":0,"z":2.5,"r":90},"eski.pdf|5":{"t":1,"y":0.2,"x":0,"z":1,"p":1}}"""

    /** web/thumbs.js store(). */
    const val THUMBNAILS = """{"2_5287.pdf|5000":{"id":"0123456789abcdef01234567","t":1766500000000,"k":"c","w":258,"h":336},"rasm.jpg|77":{"id":"fedcba9876543210fedcba98","t":1766500000001,"k":"p","w":192,"h":144}}"""

    /** What none of the app's code writes, but a store may hold after a bug, an old version or a half-written file. */
    val ODD: List<String> = listOf(
        "", " ", "null", "0", "\"\"", "[]", "{}", "[ ]", "{ }", "[null,5,\"x\",true,[],{}]", "[{}]", """{"":{}}""", """{"a|1":null,"b|2":[1],"c|3":"x"}""",
        "{broken", "[1,2", "[1,]", "[1] x", "undefined", "NaN", "[01]", "[1.]", "['a']", "[\"a\tb\"]", "[\"\\x\"]",
        """ [ {"uri" : "a", "name" : "b"} ] """, """[{"uri":"a","name":"b","uri":"c"}]""", """{"a|1":{"t":1},"a|1":{"t":2}}""",
        """[{"uri":7,"name":{"x":1},"size":"12","t":"kecha","copied":"yes"}]""", """[{"name":"faqat nom"},{"uri":"faqat manzil"}]""",
        """[{"uri":"a","name":"b","size":1e3,"t":1.5e12},{"uri":"a","name":"b","size":123456789012345678901234567890}]""",
        """{"a|1":{"t":1,"y":1E400,"p":99999999999,"z":-0.0}}""", """{"a|1":{"id":"../../x","k":"z","w":1.5}}""",
        """[{"uri":"a","name":"kesik \ud83d","title":"\u0000\u0007\n\"\\ \/ \u00e7 😀"}]""", "[{\"uri\":\"a\",\"name\":\"xom \uD83D\"}]", "nol \u0000 ichida",
        """{"kesik \ud83d|1":{"t":1},"kesik \ud83c|1":{"t":2}}""", """{"\u0061|1":{"t":1}}""", "\uFEFF[]", "\uFFFEx", "o\uFFFFrta \uFFFE \uFEFF", "[{\"uri\":\"a\",\"name\":\"o\uFFFFrta\"}]", "{\"a\uFFFF|1\":{\"t\":1}}", "o\uFFFFrta \uFFFE \uFEFF", "[{\"uri\":\"a\",\"name\":\"o\uFFFFrta\"}]", "{\"a\uFFFF|1\":{\"t\":1}}", "[{\"uri\":\"\uFEFFa\",\"name\":\"\uFEFFb\"}]", "{\"\uFEFFa|1\":{\"t\":1}}", "\uFEFF".repeat(200_005),
        "[".repeat(5000) + "]".repeat(5000),
        "[" + "[".repeat(150) + "]".repeat(150) + "]", """[{"uri":"a","name":"${"n".repeat(300_000)}"},{"uri":"b","name":"c"}]""", "[" + "0,".repeat(6000) + "0]",
        """{"${"k".repeat(10_000)}|1":{"t":1},"b|2":{"t":2}}""", "😀".repeat(200_001), "a" + "😀".repeat(100_000), "\u0001".repeat(70_000) + "\u0000",
        // right to left, marks that combine, both ways to write one letter, joined emoji
        """[{"uri":"a","name":"תיק ملف.pdf","title":"e\u0301 \u00e9 o\u0304\u0301 👨\u200d👩\u200d👧 \u202Eteskari\u202C"}]""", "[{\"uri\":\"a\",\"name\":\"e\u0301 é 👨\u200D👩\u200D👧 \u202Eملف\u202C\"}]",
    )
}
