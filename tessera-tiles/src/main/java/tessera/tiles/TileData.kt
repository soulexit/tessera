package tessera.tiles

import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

data class TileData(
    val id: String,
    val label: String,
    val size: TileSize = TileSize.Medium,
    @DrawableRes val iconRes: Int = 0,
    val iconDrawable: Drawable? = null,
    /**
     * A one-colour icon (its shape is the picture's opacity), drawn like a glyph in the tile's text
     * colour: e.g. an app's own icon without its colours. Wins over [iconRes] and [iconDrawable].
     */
    val iconMask: ImageBitmap? = null,
    val accentOverride: Color? = null,
    val badge: Int = 0,
    val liveContent: String? = null,
    val packageName: String? = null,
    // When set, the front shows this big text (with frontSubtitle under it) instead of the icon.
    val frontTitle: String? = null,
    val frontSubtitle: String? = null,
    /**
     * Size [frontTitle] as if it were this text, so tiles showing different numbers match (e.g. the
     * calendar's "4" and the clock's "22:09" both sized as "00:00"). Null: sized to its own length.
     */
    val frontTitleSizeLike: String? = null,
    /** A glyph in the front's top corner next to [frontTitle], e.g. the weather's (not with a badge). */
    @DrawableRes val frontIcon: Int = 0,
    val animation: TileAnimation = TileAnimation.Flip,
    /**
     * Whether the start photo shows through this tile (with a [TileBackdrop] that's [TileBackdrop.throughTiles]):
     * true always, false never (a solid colour), null the default (accent tiles do, own-colour tiles don't).
     */
    val photoThrough: Boolean? = null,
    /** Pictures the tile shows on its front (Windows Phone's live images), in [imageStyle]. */
    val images: List<ImageBitmap> = emptyList(),
    val imageStyle: TileImageStyle = TileImageStyle.Slideshow,
)

/** How a tile shows its [TileData.images]. */
enum class TileImageStyle {
    /** One picture at a time, the next sliding up into place (Windows Phone's Photos tile). */
    Slideshow,

    /** A grid of small pictures, one square changing at a time (Windows Phone's People tile). */
    Mosaic,
}

// How a tile with live content alternates between its front and back.
enum class TileAnimation(@StringRes val label: Int) {
    Flip(R.string.tessera_anim_flip),
    Peek(R.string.tessera_anim_peek),
    None(R.string.tessera_anim_none),
}
