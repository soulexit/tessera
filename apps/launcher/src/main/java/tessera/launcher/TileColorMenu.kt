package tessera.launcher

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraAccents
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme

/** A tile's background, as chosen in edit mode. */
sealed interface TileBackgroundChoice {
    /** The start photo shows through the tile. */
    data object Photo : TileBackgroundChoice

    /** The theme's accent colour, solid. */
    data object Accent : TileBackgroundChoice

    /** One of the accent colours, solid. */
    data class Fixed(val argb: Int) : TileBackgroundChoice

    /** Live images: photos for a Photos tile, contacts' photos for a People tile. */
    data object LiveImages : TileBackgroundChoice
}

/**
 * The tile's background choices, as a Windows Phone context menu: a full-width panel under the tile
 * (opened by its background button in edit mode). The start photo is offered only while the start
 * screen shows its photo through tiles; otherwise the accent colour or one of the accent colours.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TileColorMenu(
    current: TileBackgroundChoice?,
    photoThroughTiles: Boolean,
    onChoose: (TileBackgroundChoice) -> Unit,
    /** What live images this tile can show (photos, contacts), or null if none. */
    liveImages: LiveImageKind? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(TesseraTheme.colors.chrome)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (photoThroughTiles) {
            // "default": the start photo shows through, as accent tiles do in this mode.
            MenuItem(stringResource(R.string.tile_default), current == TileBackgroundChoice.Photo) { onChoose(TileBackgroundChoice.Photo) }
        }
        if (liveImages != null) {
            val label = stringResource(if (liveImages == LiveImageKind.Photos) R.string.live_your_photos else R.string.live_contact_photos)
            MenuItem(label, current == TileBackgroundChoice.LiveImages) { onChoose(TileBackgroundChoice.LiveImages) }
        }
        MenuItem(stringResource(R.string.accent_color), current == TileBackgroundChoice.Accent) { onChoose(TileBackgroundChoice.Accent) }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp)) {
            val gap = 6.dp
            val perRow = 8
            val square = (maxWidth - gap * (perRow - 1)) / perRow
            FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                TesseraAccents.all.forEach { accent ->
                    val argb = accent.color.toArgb()
                    val chosen = (current as? TileBackgroundChoice.Fixed)?.argb == argb
                    Box(
                        modifier = Modifier
                            .size(square)
                            .background(accent.color)
                            .then(if (chosen) Modifier.border(3.dp, TesseraTheme.colors.textPrimary) else Modifier)
                            .clickable { onChoose(TileBackgroundChoice.Fixed(argb)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 20.sp,
        color = if (selected) TesseraTheme.colors.accent else TesseraTheme.colors.textPrimary,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
    )
}
