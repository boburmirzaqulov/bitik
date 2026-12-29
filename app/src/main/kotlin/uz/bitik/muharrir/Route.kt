package uz.bitik.muharrir

/**
 * What an address of the app's own origin stands for. An opened document chooses such addresses too (`<img src="/__file/photo">`), so a path is hostile input: only what has exactly
 * the form that AppFiles gives out is a file, a picture made of one, or a small picture. And whatever goes wrong while it is served, the page gets a 404: WebView throws
 * on the main thread what leaves shouldInterceptRequest, and the app would end. No Android in it, so every path can be tested (RouteTest).
 */
internal object Route {
    interface Shelf<T> {
        /** By its name in assets/; there may be none of that name. */
        fun asset(name: String): T
        fun thumb(id: String): T
        fun file(token: String): T
        /** A picture that only Android can read, as one that the page can. */
        fun photo(token: String): T
        fun missing(): T
    }

    private val FILE = Regex("/__file/([0-9a-f]{16})(/photo)?")          // AppFiles.register
    private val THUMB = Regex("/__thumb/([0-9a-f]{24})")                  // AppFiles.THUMB_ID

    /** [path]: decoded, as Uri.getPath() has it; null for an address without one. */
    @JvmStatic
    fun <T> serve(path: String?, from: Shelf<T>): T = try {
        val file = path?.let(FILE::matchEntire)
        val thumb = path?.let(THUMB::matchEntire)
        when {
            path.isNullOrEmpty() || path == "/" -> from.asset("index.html")
            file != null -> if (file.groups[2] == null) from.file(file.groupValues[1]) else from.photo(file.groupValues[1])
            thumb != null -> from.thumb(thumb.groupValues[1])
            path.startsWith("/__") -> from.missing()
            else -> from.asset(path.removePrefix("/"))
        }
    } catch (e: Throwable) {
        Journal.log("intercept", e)
        from.missing()
    }
}
