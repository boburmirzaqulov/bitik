package uz.bitik.data

/** What has to be written to turn one key's old content into its new one. A list that is null stays as it is. */
internal data class ContentChange(
    val key: String,
    /** null: the key is gone. */
    val value: ValueRow?,
    val parts: List<PartRow> = emptyList(),
    val recent: List<RecentRow>? = null,
    val favourites: List<FavouriteRow>? = null,
    val putPositions: List<PositionRow> = emptyList(),
    val dropPositions: List<String> = emptyList(),
    val putThumbnails: List<ThumbnailRow> = emptyList(),
    val dropThumbnails: List<String> = emptyList(),
) {
    companion object {
        /**
         * null if there is nothing to write. The two lists are short and every new entry goes to their front, which moves
         * all others: they are written whole. The reading positions are saved at every pause in scrolling, usually one
         * record of up to 150: only what changed is written.
         */
        fun between(key: String, old: WebContent?, new: WebContent?): ContentChange? {
            if (old == new) return null
            val text = new?.text
            var change = ContentChange(
                key = key,
                value = when {
                    new == null -> null
                    text == null -> ValueRow(key, ValueRow.IN_ROWS, null, false)
                    text.parts.size == 1 -> ValueRow(key, ValueRow.INLINE, text.parts[0], text.quoted)
                    else -> ValueRow(key, ValueRow.IN_PARTS, null, text.quoted)
                },
                parts = if (text == null || text.parts.size == 1) emptyList() else text.parts.mapIndexed { i, s -> PartRow(key, i, s) },
            )
            val was = old?.rows
            val now = new?.rows
            if (was == now) return change
            when (key) {
                WebKeys.RECENT -> change = change.copy(recent = (now as Rows.Recent?)?.rows.orEmpty())
                WebKeys.FAVOURITES -> change = change.copy(favourites = (now as Rows.Favourites?)?.rows.orEmpty())
                WebKeys.POSITIONS -> {
                    val a = (was as Rows.Positions?)?.rows.orEmpty()
                    val b = (now as Rows.Positions?)?.rows.orEmpty()
                    change = change.copy(putPositions = added(a, b), dropPositions = gone(a, b) { it.fileKey })
                }
                WebKeys.THUMBNAILS -> {
                    val a = (was as Rows.Thumbnails?)?.rows.orEmpty()
                    val b = (now as Rows.Thumbnails?)?.rows.orEmpty()
                    change = change.copy(putThumbnails = added(a, b), dropThumbnails = gone(a, b) { it.fileKey })
                }
            }
            return change
        }

        private fun <R> added(old: List<R>, new: List<R>): List<R> { val had = old.toHashSet(); return new.filter { it !in had } }
        private fun <R> gone(old: List<R>, new: List<R>, key: (R) -> String): List<String> {
            val has = new.mapTo(HashSet(), key)
            return old.map(key).filter { it !in has }
        }
    }
}
