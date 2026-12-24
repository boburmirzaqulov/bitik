package uz.bitik.design.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme

/** Where a [SectionTitle] stands: the web gives the same caption different room. */
enum class SectionTitlePlace(internal val top: Dp, internal val bottom: Dp) {
    /** `.h-cap`: nothing above it but the search field. */
    First(BitikDimens.Home.captionPaddingTop, BitikDimens.Home.captionPaddingBottom),
    /** `.rgrp+.rgrp .h-cap,#favSec:not([hidden])+#recent .h-cap`: under the favourites or another day. */
    Next(BitikDimens.Home.captionPaddingTopNext, BitikDimens.Home.captionPaddingBottom),
    /** `.sh-cap .h-cap`: over the favourites, in a row with "Hammasi"; the row (at least 32 dp high) is the caller's. */
    Shelf(BitikDimens.Home.shelfCaptionPaddingV, BitikDimens.Home.shelfCaptionPaddingV),
}

/**
 * The caption over a group of the home page (`.h-cap`): "Bugun", "Keça", "Tanlanganlar". It takes the whole width it is given
 * (the gutter is the caller's) and is a heading for a screen reader, like the web's `<h2>`. A long one wraps.
 */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, place: SectionTitlePlace = SectionTitlePlace.Next) = BitikText(
    text,
    BitikTheme.type.caption.withNearestLine(),
    modifier.semantics { heading() }.fillMaxWidth()
        .padding(start = BitikDimens.Home.captionPaddingH, top = place.top, end = BitikDimens.Home.captionPaddingH, bottom = place.bottom),
    color = BitikTheme.colors.muted,
)
