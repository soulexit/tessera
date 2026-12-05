package tessera.core

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One volume in a [TesseraVolumeBar]: what it is ([label]), [level] out of [max], and an optional vibrate toggle. */
data class TesseraVolumeLevel(
    val label: String,
    val level: Int,
    val max: Int,
    val onLevel: (Int) -> Unit,
    /** Null: no vibrate toggle on this row. */
    val vibrate: Boolean? = null,
    val onVibrate: (Boolean) -> Unit = {},
)

/** What's playing, for the volume bar's media row. */
data class TesseraNowPlaying(
    val title: String,
    val artist: String? = null,
    val artwork: ImageBitmap? = null,
    val playing: Boolean = false,
)

/**
 * Windows Phone's volume bar: a strip across the top. The first of [levels] is what the keys
 * change; the expand glyph unrolls the others (e.g. media + apps under ringer + notifications).
 * With [nowPlaying], a row with the artwork, title and media controls follows. [onTouch] runs on
 * any touch, to keep it on screen while it's used.
 */
@Composable
fun TesseraVolumeBar(
    levels: List<TesseraVolumeLevel>,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    onExpand: (Boolean) -> Unit = {},
    nowPlaying: TesseraNowPlaying? = null,
    onPrevious: () -> Unit = {},
    onPlayPause: () -> Unit = {},
    onNext: () -> Unit = {},
    onTouch: () -> Unit = {},
) {
    val colors = TesseraTheme.colors
    val turn by animateFloatAsState(if (expanded) 180f else 0f, tween(180), label = "expand")
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.chrome)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        val first = levels.firstOrNull() ?: return@Column
        // Every row keeps room for a vibrate toggle and the expand glyph, so the bars line up.
        val vibrateSlot = levels.any { it.vibrate != null }
        LevelRow(first, vibrateSlot, onTouch) {
            if (levels.size == 1) Spacer(Modifier.size(0.dp)) else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clickable { onTouch(); onExpand(!expanded) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(TesseraIcons.Expand),
                        contentDescription = stringResource(if (expanded) R.string.tessera_volume_fewer else R.string.tessera_volume_more),
                        tint = colors.textPrimary,
                        modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = turn },
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(180), expandFrom = Alignment.Top) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(140), shrinkTowards = Alignment.Top) + fadeOut(tween(100)),
        ) {
            Column {
                levels.drop(1).forEach { level ->
                    // The same width as the expand glyph, so every bar ends at one line.
                    LevelRow(level, vibrateSlot, onTouch, Modifier.padding(top = 12.dp)) { Spacer(Modifier.size(44.dp)) }
                }
            }
        }
        if (nowPlaying != null) {
            MediaRow(nowPlaying, onTouch, onPrevious, onPlayPause, onNext)
        }
    }
}

@Composable
private fun LevelRow(level: TesseraVolumeLevel, vibrateSlot: Boolean, onTouch: () -> Unit, modifier: Modifier = Modifier, end: @Composable () -> Unit) {
    val colors = TesseraTheme.colors
    val muted = level.level == 0
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                    text = level.label,
                    fontFamily = TesseraFontFamily,
                    fontSize = 16.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                )
                Text(
                    text = if (muted) stringResource(R.string.tessera_volume_off) else level.level.toString(),
                    fontFamily = TesseraFontFamily,
                    fontSize = 16.sp,
                    color = colors.textSecondary,
                )
            }
            TesseraLevelBar(level.level, level.max, level.onLevel, Modifier.padding(top = 10.dp), onTouch)
        }
        val vibrate = level.vibrate
        if (vibrate != null) {
            // A Metro round button, as the app bar's. tessera-check: allow rounded-corners
            val shape = androidx.compose.foundation.shape.CircleShape
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(if (vibrate) colors.accent else colors.chrome, shape)
                    .border(2.dp, if (vibrate) colors.accent else colors.textPrimary, shape)
                    .clickable { onTouch(); level.onVibrate(!vibrate) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(TesseraIcons.Vibrate),
                    contentDescription = stringResource(if (vibrate) R.string.tessera_vibrate_on else R.string.tessera_vibrate_off),
                    tint = if (vibrate) colors.textOnAccent else colors.textPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        if (vibrate == null && vibrateSlot) Spacer(Modifier.size(44.dp))
        end()
    }
}

// Artwork (or the music glyph on the accent), title and artist, then previous, play/pause, next.
@Composable
private fun MediaRow(
    media: TesseraNowPlaying,
    onTouch: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    val colors = TesseraTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val art = media.artwork
        if (art != null) {
            Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp))
        } else {
            Box(Modifier.size(48.dp).background(colors.accent), contentAlignment = Alignment.Center) {
                Icon(painterResource(TesseraIcons.Music), null, tint = colors.textOnAccent, modifier = Modifier.size(24.dp))
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                text = media.title,
                fontFamily = TesseraFontFamily,
                fontSize = 16.sp,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!media.artist.isNullOrBlank()) {
                Text(
                    text = media.artist,
                    fontFamily = TesseraFontFamily,
                    fontSize = 14.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        MediaButton(TesseraIcons.Previous, stringResource(R.string.tessera_media_previous)) { onTouch(); onPrevious() }
        MediaButton(if (media.playing) TesseraIcons.Pause else TesseraIcons.Play, stringResource(if (media.playing) R.string.tessera_media_pause else R.string.tessera_media_play)) { onTouch(); onPlayPause() }
        MediaButton(TesseraIcons.Next, stringResource(R.string.tessera_media_next)) { onTouch(); onNext() }
    }
}

@Composable
private fun MediaButton(icon: Int, description: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), description, tint = TesseraTheme.colors.textPrimary, modifier = Modifier.size(22.dp))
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
