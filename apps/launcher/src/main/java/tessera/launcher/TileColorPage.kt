package tessera.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.controls.TesseraPage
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
}

/**
 * Windows Phone-style page for one tile's background: the accent colour or a colour from the accent
 * palette, plus the start photo when the start screen shows its photo through tiles.
 * [current] is the tile's choice, or null if it has none yet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TileColorPage(
    tileLabel: String,
    current: TileBackgroundChoice?,
    photoThroughTiles: Boolean,
    onChoose: (TileBackgroundChoice?) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    TesseraPage(appTitle = tileLabel.uppercase(), title = "tile color") {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            if (photoThroughTiles) {
                Choice("photo", "the start photo shows through this tile", current == TileBackgroundChoice.Photo) {
                    onChoose(TileBackgroundChoice.Photo)
                }
            }
            Choice("accent color", "follows your accent color", current == TileBackgroundChoice.Accent) {
                onChoose(TileBackgroundChoice.Accent)
            }

            Text(
                text = "colors",
                fontFamily = TesseraFontFamily,
                fontSize = 14.sp,
                color = TesseraTheme.colors.textSecondary,
                modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gap = 8.dp
                val square = (maxWidth - gap * 3) / 4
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
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Choice(label: String, hint: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 24.sp,
            color = if (selected) TesseraTheme.colors.accent else TesseraTheme.colors.textPrimary,
        )
        Text(text = hint, fontFamily = TesseraFontFamily, fontSize = 14.sp, color = TesseraTheme.colors.textTertiary)
    }
}
