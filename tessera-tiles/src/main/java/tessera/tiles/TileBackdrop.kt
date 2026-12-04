package tessera.tiles

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap

/**
 * A photo behind the start screen, provided around a [TileGrid] with [LocalTileBackdrop].
 *
 * - [throughTiles] (Windows Phone 8.1): accent tiles show the part of the photo behind them, as if
 *   the tiles were windows onto it; tiles with their own colour keep it.
 * - Otherwise (Windows 10 Mobile): the photo is drawn behind the grid by the screen itself, and every
 *   tile's colour is see-through by [tileAlpha].
 */
@Immutable
class TileBackdrop(
    val image: ImageBitmap,
    val throughTiles: Boolean,
    val tileAlpha: Float = 0.75f,
    /** Black laid over the photo inside tiles (photo through tiles), 0 to 1. */
    val shade: Float = 0.2f,
)

val LocalTileBackdrop = staticCompositionLocalOf<TileBackdrop?> { null }
