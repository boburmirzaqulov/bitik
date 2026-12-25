package uz.bitik.rules

import java.util.Locale

/** What a file is to the user: its colour and its [label] (a key of the dictionary, FAM in web/index.html). */
enum class Family(val code: String, val label: String) {
    ARCHIVE("archive", "Arxiv"), WORD("word", "Word"), SHEET("sheet", "Excel"), SLIDE("slide", "PowerPoint"), PDF("pdf", "PDF"),
    TEXT("text", "Matn"), IMAGE("image", "Rasm"), VIDEO("video", "Video"), AUDIO("audio", "Audio"), OTHER("other", "Fayl"),
}

/** Which viewer opens it, and the extensions by which it is known: reg() in web/index.html (where "ts" is written twice, and video wins). */
enum class Kind(val code: String, val family: Family, extensions: String) {
    DOCX("docx", Family.WORD, "docx docm dotx dotm"),
    DOC("doc", Family.WORD, "doc dot wbk"),
    RTF("rtf", Family.WORD, "rtf"),
    ODT("odt", Family.WORD, "odt ott fodt"),
    SHEET("sheet", Family.SHEET, "xlsx xlsm xlsb xls xltx xltm xlt xla ods ots fods numbers slk dif"),
    CSV("csv", Family.SHEET, "csv tsv"),
    PPTX("pptx", Family.SLIDE, "pptx pptm ppsx ppsm potx potm"),
    PPT("ppt", Family.SLIDE, "ppt pps pot"),
    ODP("odp", Family.SLIDE, "odp otp"),
    PDF("pdf", Family.PDF, "pdf"),
    TEXT("text", Family.TEXT, "txt text log md markdown json jsonl ndjson geojson har xml xsd xsl svgz yaml yml ini cfg conf toml env properties sql " +
        "js mjs cjs tsx jsx java kt kts groovy gradle py rb go rs c h cc cpp hpp cs php pl sh bash zsh bat cmd ps1 css scss less lua r swift dart vb " +
        "srt vtt sub ass eml ics vcf plist tex bib gitignore dockerfile makefile lock"),
    HTML("html", Family.TEXT, "html htm xhtml mht"),
    IMAGE("image", Family.IMAGE, "jpg jpeg jpe jfif png gif webp bmp ico svg avif heic heif"),
    VIDEO("video", Family.VIDEO, "mp4 m4v webm mkv 3gp 3g2 mov ts mts"),
    AUDIO("audio", Family.AUDIO, "mp3 m4a aac wav ogg oga opus flac amr mid midi weba"),
    VSDX("vsdx", Family.OTHER, "vsdx vsdm vssx vstx"),
    XPS("xps", Family.OTHER, "xps oxps"),
    ARCHIVE("archive", Family.ARCHIVE, "zip zipx rar 7z tar tgz gz tbz tbz2 bz2 txz xz iso cab lzh lha"),
    OFFICE("office", Family.OTHER, "vsd vss vst mpp mpt one onetoc2 onepkg pub accdb accde mdb msg oft pst ost xsn"),
    UNKNOWN("unknown", Family.OTHER, "");

    internal val extensions: List<String> = extensions.split(' ').filter { it.isNotEmpty() }
}

private val BY_EXTENSION: Map<String, Kind> = buildMap {
    for (kind in Kind.entries) for (ext in kind.extensions) check(put(ext, kind) == null) { "$ext belongs to two kinds" }
}

/** For a name that says nothing. Asked in this order, as MIME in web/index.html; case counts there, so it does here. */
private val BY_MIME: List<Pair<Kind, (String) -> Boolean>> = listOf(
    Kind.ARCHIVE to has("zip", "rar", "7z", "x-tar", "gzip", "x-bzip", "x-xz", "x-compress"),
    Kind.DOCX to has("wordprocessingml"), Kind.DOC to has("msword"), Kind.RTF to has("rtf"), Kind.ODT to has("opendocument.text"),
    Kind.SHEET to has("spreadsheetml", "ms-excel", "opendocument.spreadsheet"), Kind.CSV to has("text/csv", "text/tab-separated"),
    Kind.PPTX to has("presentationml"), Kind.PPT to has("ms-powerpoint"), Kind.ODP to has("opendocument.presentation"),
    Kind.PDF to has("pdf"), Kind.HTML to has("text/html"), Kind.TEXT to has("json", "xml", "text/"),
    Kind.IMAGE to { m -> m.startsWith("image/") }, Kind.VIDEO to { m -> m.startsWith("video/") }, Kind.AUDIO to { m -> m.startsWith("audio/") },
)

private fun has(vararg parts: String): (String) -> Boolean = { mime -> parts.any { it in mime } }

/** extOf() of web/index.html: the extension in lower case without the dot, "" for none or for one that is not plain letters and digits. */
fun extensionOf(name: String?): String {
    val dot = name?.lastIndexOf('.') ?: return ""
    val ext = if (dot < 0) "" else name.substring(dot + 1)
    return if (ext.isNotEmpty() && ext.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }) ext.lowercase(Locale.ROOT) else ""
}

/** detect() of web/index.html. */
data class FileType(val kind: Kind, val ext: String) {
    val family: Family get() = kind.family

    /** What stands on the tile and the cover: "PDF", "MARKD", "RASM". In every language the same. */
    val tag: String get() = ext.ifEmpty { family.label }.uppercase(Locale.ROOT).take(5)

    companion object {
        fun of(name: String, mime: String): FileType {
            val ext = extensionOf(name)
            return FileType(BY_EXTENSION[ext] ?: BY_MIME.firstOrNull { (_, isIt) -> isIt(mime) }?.first ?: Kind.UNKNOWN, ext)
        }
    }
}
