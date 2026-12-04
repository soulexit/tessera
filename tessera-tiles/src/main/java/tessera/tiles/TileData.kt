package tessera.tiles

import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color

data class TileData(
    val id: String,
    val label: String,
    val size: TileSize = TileSize.Medium,
    @DrawableRes val iconRes: Int = 0,
    val iconDrawable: Drawable? = null,
    val accentOverride: Color? = null,
    val badge: Int = 0,
    val liveContent: String? = null,
    val packageName: String? = null,
    // When set, the front shows this big text (with frontSubtitle under it) instead of the icon.
    val frontTitle: String? = null,
    val frontSubtitle: String? = null,
    val animation: TileAnimation = TileAnimation.Flip,
    /**
     * Whether the start photo shows through this tile (with a [TileBackdrop] that's [TileBackdrop.throughTiles]):
     * true always, false never (a solid colour), null the default (accent tiles do, own-colour tiles don't).
     */
    val photoThrough: Boolean? = null,
)

// How a tile with live content alternates between its front and back.
enum class TileAnimation(val label: String) {
    Flip("flip"),
    Peek("peek"),
    None("none"),
}
