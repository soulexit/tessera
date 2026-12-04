package tessera.core

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Windows Phone's volume bar: a strip across the top with what the keys change ([label], e.g.
 * "ringer + notifications"), the [level] out of [max] as a number and a flat bar (tap or drag it),
 * and, when [vibrate] isn't null, a round vibrate toggle. [onTouch] runs on any touch, to keep it
 * on screen while it's used.
 */
@Composable
fun TesseraVolumeBar(
    label: String,
    level: Int,
    max: Int,
    onLevel: (Int) -> Unit,
    modifier: Modifier = Modifier,
    vibrate: Boolean? = null,
    onVibrate: (Boolean) -> Unit = {},
    onTouch: () -> Unit = {},
) {
    val colors = TesseraTheme.colors
    val muted = level == 0
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.chrome)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(if (muted) TesseraIcons.Mute else TesseraIcons.Speaker),
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = label,
                    fontFamily = TesseraFontFamily,
                    fontSize = 16.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                )
                Text(
                    text = if (muted) "off" else level.toString(),
                    fontFamily = TesseraFontFamily,
                    fontSize = 16.sp,
                    color = colors.textSecondary,
                )
            }
            TesseraLevelBar(level, max, onLevel, Modifier.padding(top = 10.dp), onTouch)
        }
        if (vibrate != null) {
            // A Metro round button, as the app bar's. tessera-check: allow rounded-corners
            val shape = androidx.compose.foundation.shape.CircleShape
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(if (vibrate) colors.accent else colors.chrome, shape)
                    .border(2.dp, if (vibrate) colors.accent else colors.textPrimary, shape)
                    .clickable { onTouch(); onVibrate(!vibrate) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(TesseraIcons.Vibrate),
                    contentDescription = if (vibrate) "vibrate on" else "vibrate off",
                    tint = if (vibrate) colors.textOnAccent else colors.textPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** A flat track with the accent filled up to [level] of [max]; a tap or a drag sets it ([onTouch] on any touch). */
@Composable
fun TesseraLevelBar(level: Int, max: Int, onLevel: (Int) -> Unit, modifier: Modifier = Modifier, onTouch: () -> Unit = {}) {
    val colors = TesseraTheme.colors
    var width by remember { mutableIntStateOf(1) }
    val set by rememberUpdatedState { x: Float ->
        onTouch()
        onLevel(Math.round(x / width * max).coerceIn(0, max))
    }
    val fraction = if (max > 0) level.toFloat() / max else 0f
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) { detectTapGestures { set(it.x) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> set(change.position.x) } }
            .drawBehind {
                val track = 8.dp.toPx()
                val top = (size.height - track) / 2
                drawRect(colors.control, topLeft = androidx.compose.ui.geometry.Offset(0f, top), size = Size(size.width, track))
                drawRect(colors.accent, topLeft = androidx.compose.ui.geometry.Offset(0f, top), size = Size(size.width * fraction, track))
            },
    )
}
