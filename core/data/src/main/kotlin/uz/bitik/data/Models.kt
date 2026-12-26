package uz.bitik.data

import uz.bitik.rules.Favourite
import uz.bitik.rules.ReadingPosition
import uz.bitik.rules.RecentFile
import uz.bitik.rules.Thumbnail

/** A setting that only the page interprets so far; null when the user never touched it. */
enum class WebSetting(val key: String) {
    LANGUAGE("bitik.lang"),               // uz | uzc | kaa | ru | en; none: the phone's language
    THEME("bitik.theme"),                 // system | light | dark; none: system
    NIGHT_READING("bitik.night"),         // "1" | "0"; none: off
    KEEP_AWAKE("bitik.awake"),            // "1" | "0"; none: off
    FILE_PICTURES("bitik.thumbs"),        // "0": off; none: on
    WORD_VIEW("bitik.read"),              // read | page; none: by the width of the screen
    READING_TEXT_SIZE("bitik.readsize"),  // 85 | 100 | 115 | 130 | 150 (%); none: 100
    FULL_SCREEN_HINT_SHOWN("bitik.fullHint"),   // "1"
}

/* The rows as the screens see them; null for a record that can be neither shown nor opened. */

internal fun RecentRow.toModel(): RecentFile? =
    if (uri == null || name == null) null
    else RecentFile(uri, name, ext, mime.orEmpty(), size?.takeIf { it >= 0 }, openedAt, fileKey.orEmpty())

internal fun FavouriteRow.toModel(): Favourite? =
    if (uri == null || name == null) null
    else Favourite(favId, uri, src, name, title, ext, mime.orEmpty(), size?.takeIf { it >= 0 }, addedAt ?: 0, copied, fileKey.orEmpty())

internal fun PositionRow.toModel() = ReadingPosition(y ?: 0.0, page, pageOffset ?: 0.0, pageCount, savedAt ?: 0)

internal fun ThumbnailRow.toModel(): Thumbnail? = thumbId?.let { Thumbnail(it, kind == "p", width ?: 0, height ?: 0) }
