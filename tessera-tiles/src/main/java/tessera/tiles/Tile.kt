package tessera.tiles

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import tessera.core.TesseraTheme
import kotlinx.coroutines.delay

fun tileHasLiveContent(data: TileData) = data.liveContent != null && data.size != TileSize.Small

// Tiles don't all animate at once: each waits its own 4–7 s, derived from its id.
internal fun liveTileDelayMs(tileId: String) = 4000L + (tileId.hashCode().toLong() and 0xFFF) % 3000L
internal const val FLIP_MS = 600
internal const val PEEK_MS = 700
private val REFERENCE_CELL = 64.6.dp

private const val TILT_DEGREES = 8f
private const val PRESS_SCALE = 0.97f

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tile(
    data: TileData,
    cellSize: Dp,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = TesseraTheme.colors
    val typography = TesseraTheme.typography
    val tileColor = data.accentOverride ?: colors.tileBackground
    val tileWidth = cellSize * data.size.columns
    val tileHeight = cellSize * data.size.rows
    val gap = 6.dp
    val scope = rememberCoroutineScope()

    val offsetY = remember { Animatable(80f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(data.id) {
        offsetY.animateTo(0f, animationSpec = tween(durationMillis = 350, delayMillis = 50))
    }
    LaunchedEffect(data.id) {
        alpha.animateTo(1f, animationSpec = tween(durationMillis = 300, delayMillis = 50))
    }

    val hasLiveContent = tileHasLiveContent(data)
    val animation = if (hasLiveContent) data.animation else TileAnimation.None

    val flipRotation = remember { Animatable(0f) }
    val peek = remember { Animatable(0f) }

    // Restarts whenever the style changes, so a tile never gets stuck half-way through the old one.
    LaunchedEffect(data.id, animation) {
        flipRotation.snapTo(0f)
        peek.snapTo(0f)
        if (animation == TileAnimation.None) return@LaunchedEffect
        val baseDelay = liveTileDelayMs(data.id)
        var showBack = false
        while (true) {
            delay(baseDelay)
            when (animation) {
                TileAnimation.Flip -> flipRotation.animateTo(if (showBack) 0f else 180f, tween(FLIP_MS))
                TileAnimation.Peek -> peek.animateTo(if (showBack) 0f else 1f, tween(PEEK_MS))
                TileAnimation.None -> Unit
            }
            showBack = !showBack
        }
    }

    // Where the tile sits on screen, read while drawing, so a photo behind the tiles stays put as they move.
    val backdrop = LocalTileBackdrop.current
    var tileInRoot by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }

    // Which face a flip shows changes only at its halfway point; reading the angle itself here would
    // rebuild the tile on every frame of the flip.
    val showingBack by remember { derivedStateOf { flipRotation.value >= 90f } }

    // Windows Phone tilt: the pressed point sinks into the screen and the tile shrinks a little.
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val pressScale = remember { Animatable(1f) }

    Box(
        modifier = modifier
            .size(width = tileWidth - gap, height = tileHeight - gap)
            .graphicsLayer {
                translationY = offsetY.value
                this.alpha = alpha.value
                rotationX = flipRotation.value + tiltX.value
                rotationY = tiltY.value
                scaleX = pressScale.value
                scaleY = pressScale.value
                cameraDistance = 12f * density
            }
            .onGloballyPositioned { tileInRoot = it.positionInRoot(); rootSize = it.findRootCoordinates().size }
            .clipToBounds()
            .then(tileBackground(tileColor, showsPhoto = data.photoThrough ?: (data.accentOverride == null), backdrop, { tileInRoot }, { rootSize }))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val dx = (down.position.x / size.width - 0.5f) * 2f
                    val dy = (down.position.y / size.height - 0.5f) * 2f
                    scope.launch { tiltX.animateTo(dy * TILT_DEGREES, tween(100)) }
                    scope.launch { tiltY.animateTo(-dx * TILT_DEGREES, tween(100)) }
                    scope.launch { pressScale.animateTo(PRESS_SCALE, tween(100)) }
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                    } while (event.changes.any { it.pressed })
                    scope.launch { tiltX.animateTo(0f, tween(150)) }
                    scope.launch { tiltY.animateTo(0f, tween(150)) }
                    scope.launch { pressScale.animateTo(1f, tween(150)) }
                }
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (animation == TileAnimation.Peek) {
            // The front slides up out of the tile while the back rises in from below.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = -peek.value * size.height },
            ) {
                TileFront(data, colors, typography, cellSize)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = (1f - peek.value) * size.height },
            ) {
                TileBack(data, colors)
            }
        } else if (!showingBack) {
            TileFront(data, colors, typography, cellSize)
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationX = 180f },
            ) {
                TileBack(data, colors)
            }
        }
    }
}

@Composable
private fun TileFront(
    data: TileData,
    colors: tessera.core.TesseraColorScheme,
    typography: tessera.core.TesseraTypography,
    cellSize: Dp,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Live images fill the front; the name and badge sit on top of them.
        if (data.images.isNotEmpty()) {
            TileImages(data, cellSize)
            LabelShade()
        }
        // On an icon front the count sits beside the icon (see IconWithCount); elsewhere in the corner.
        val iconFront = data.images.isEmpty() && data.frontTitle == null && (data.iconMask != null || data.iconDrawable != null || data.iconRes != 0)
        if (data.badge > 0 && !iconFront) {
            Text(
                text = data.badge.toString(),
                style = typography.badge,
                color = colors.textOnAccent,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            )
        }

        // Android app icons carry their own padding, so they're drawn larger than Tessera glyphs.
        val appIconSize = when (data.size) {
            TileSize.Small -> 48.dp
            TileSize.Medium -> 72.dp
            TileSize.Wide -> 88.dp
            TileSize.Large -> 128.dp
        } * (cellSize / REFERENCE_CELL)
        val glyphSize = when (data.size) {
            TileSize.Small -> 24.dp
            TileSize.Medium, TileSize.Wide -> 40.dp
            TileSize.Large -> 64.dp
        } * (cellSize / REFERENCE_CELL)

        if (data.images.isNotEmpty()) {
            // The pictures are the content.
        } else if (data.frontTitle != null) {
            val small = data.size == TileSize.Small
            // Sizes were tuned on a 64.6dp grid cell (a 6-column grid on a 412dp-wide phone);
            // scale with the real cell so narrower screens don't clip the number.
            val k = (cellSize / REFERENCE_CELL) * if (data.size == TileSize.Large) 1.7f else 1f
            val fullTitleSize = if (small) 34.sp else 76.sp * k
            // Longer titles (a time like 09:08) shrink to fit the tile's width; Selawik's light
            // digits are about 0.56 em wide.
            val fitted = with(LocalDensity.current) {
                ((cellSize * data.size.columns - 6.dp - 16.dp) / ((data.frontTitleSizeLike ?: data.frontTitle).length * 0.56f)).toSp()
            }
            // A front icon sits above the number on small and medium tiles, so the number is smaller there.
            val withIcon = data.frontIcon != 0 && data.badge == 0
            val iconAbove = withIcon && (small || data.size == TileSize.Medium)
            val cap = when {
                !iconAbove -> fullTitleSize
                small -> 22.sp
                else -> 46.sp * k
            }
            val subtitleSize = if (small) 12.sp else 18.sp * k
            // Both sit just above the label (small tiles have none), positioned independently
            // so the big number can't squeeze the subtitle out of the tile.
            val subtitleBottom = if (small) 6.dp else 29.dp
            val subtitleHeight = if (data.frontSubtitle != null) (if (small) 13.dp else 20.dp * k) else 0.dp
            // The label keeps its size on small cells (the smallest view size), so the number gets
            // what's left of the tile's height; its line box is about 1.1 em with the top gap.
            val tall = with(LocalDensity.current) {
                ((cellSize * data.size.rows - subtitleBottom - subtitleHeight - (if (iconAbove) glyphSize + 8.dp else 4.dp)) / 1.1f).toSp()
            }
            val titleSize = listOf(fitted, fullTitleSize, cap, tall).minBy { it.value }
            // The number's line box has empty descender space; let the subtitle overlap it. With no
            // subtitle, keep that space as a gap above the label instead (a time sits clear of it).
            // Digits have no descenders, so the overlap follows the number's size.
            val descender = if (data.frontSubtitle == null && !small) 0.dp else with(LocalDensity.current) { (titleSize * 0.1f).toDp() }
            Text(
                text = data.frontTitle,
                fontFamily = tessera.core.TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = titleSize,
                lineHeight = titleSize,
                color = colors.textOnAccent,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, bottom = (subtitleBottom + subtitleHeight - descender).coerceAtLeast(0.dp))
                    // The line box is taller than the digits; let its empty top overflow the tile.
                    .wrapContentHeight(align = Alignment.Bottom, unbounded = true),
            )
            if (withIcon) {
                val frontIconSize = when (data.size) {
                    TileSize.Small -> 20.dp
                    TileSize.Medium -> 30.dp
                    TileSize.Wide -> 40.dp
                    TileSize.Large -> 64.dp
                } * (cellSize / REFERENCE_CELL)
                Icon(
                    painter = painterResource(data.frontIcon),
                    contentDescription = null,
                    tint = colors.textOnAccent,
                    modifier = Modifier
                        .align(if (iconAbove) Alignment.TopStart else Alignment.TopEnd)
                        .padding(if (small) 6.dp else 10.dp)
                        .size(frontIconSize),
                )
            }
            if (data.frontSubtitle != null) {
                Text(
                    text = data.frontSubtitle,
                    fontFamily = tessera.core.TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = subtitleSize,
                    lineHeight = subtitleSize,
                    color = colors.textOnAccent,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = subtitleBottom),
                )
            }
        } else if (data.iconMask != null) {
            IconWithCount(data.badge, glyphSize, data.size, cellSize) { modifier ->
                Icon(
                    bitmap = data.iconMask,
                    contentDescription = data.label,
                    tint = colors.textOnAccent,
                    modifier = modifier.size(glyphSize),
                )
            }
        } else if (data.iconDrawable != null) {
            // Converted once, not on every redraw (dragging and flips redraw many times a second).
            val bitmap = remember(data.iconDrawable) { data.iconDrawable.toBitmap(128, 128).asImageBitmap() }
            IconWithCount(data.badge, appIconSize, data.size, cellSize) { modifier ->
                androidx.compose.foundation.Image(
                    bitmap = bitmap,
                    contentDescription = data.label,
                    modifier = modifier.size(appIconSize),
                )
            }
        } else if (data.iconRes != 0) {
            IconWithCount(data.badge, glyphSize, data.size, cellSize) { modifier ->
                Icon(
                    painter = painterResource(data.iconRes),
                    contentDescription = data.label,
                    tint = colors.textOnAccent,
                    modifier = modifier.size(glyphSize),
                )
            }
        }

        if (data.size != TileSize.Small) {
            Text(
                text = data.label,
                style = typography.body.copy(fontWeight = FontWeight.Light),
                color = colors.textOnAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
            )
        }
    }
}

@Composable
private fun TileBack(
    data: TileData,
    colors: tessera.core.TesseraColorScheme,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
    ) {
        val large = data.size == TileSize.Large
        Text(
            text = data.liveContent ?: "",
            fontFamily = tessera.core.TesseraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = if (large) 20.sp else 14.sp,
            lineHeight = if (large) 26.sp else 18.sp,
            color = colors.textOnAccent,
            maxLines = if (large) 10 else 4,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = data.label,
            fontFamily = tessera.core.TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 14.sp,
            color = colors.textOnAccent,
        )
    }
}

// The tile's own colour, or a window onto the start screen's photo (see TileBackdrop).
private fun tileBackground(
    color: Color,
    showsPhoto: Boolean,
    backdrop: TileBackdrop?,
    position: () -> Offset,
    root: () -> IntSize,
): Modifier = when {
    backdrop == null -> Modifier.background(color)
    !backdrop.throughTiles -> Modifier.background(color.copy(alpha = color.alpha * backdrop.tileAlpha))
    !showsPhoto -> Modifier.background(color)
    else -> Modifier.drawBehind {
        val image = backdrop.image
        val screen = root()
        if (screen.width == 0 || screen.height == 0) {
            drawRect(color)
            return@drawBehind
        }
        // The photo covers the screen (cropped to fill it); draw the part that lies under this tile.
        val scale = maxOf(screen.width.toFloat() / image.width, screen.height.toFloat() / image.height)
        val cropLeft = (image.width * scale - screen.width) / 2
        val cropTop = (image.height * scale - screen.height) / 2
        val at = position()
        val srcLeft = ((at.x + cropLeft) / scale).toInt().coerceIn(0, image.width - 1)
        val srcTop = ((at.y + cropTop) / scale).toInt().coerceIn(0, image.height - 1)
        val srcWidth = (size.width / scale).toInt().coerceIn(1, image.width - srcLeft)
        val srcHeight = (size.height / scale).toInt().coerceIn(1, image.height - srcTop)
        drawImage(
            image,
            srcOffset = IntOffset(srcLeft, srcTop),
            srcSize = IntSize(srcWidth, srcHeight),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        )
        // A light shade keeps white text readable on bright photos, in either theme. tessera-check: allow hard-coded-color
        drawRect(Color.Black.copy(alpha = backdrop.shade))
    }
}

// Windows Phone's live images: a slideshow (Photos) or a mosaic of small pictures (People).
@Composable
private fun TileImages(data: TileData, cellSize: Dp) {
    val images = data.images
    when (data.imageStyle) {
        TileImageStyle.Slideshow -> {
            var shown by remember(images) { mutableStateOf(0) }
            val slide = remember { Animatable(0f) }
            LaunchedEffect(images) {
                if (images.size < 2) return@LaunchedEffect
                delay(liveTileDelayMs(data.id))
                while (true) {
                    delay(SLIDESHOW_MS)
                    slide.snapTo(0f)
                    slide.animateTo(1f, tween(SLIDE_MS))
                    shown = (shown + 1) % images.size
                    slide.snapTo(0f)
                }
            }
            Box(Modifier.fillMaxSize()) {
                TileImage(images[shown % images.size], Modifier.fillMaxSize())
                if (images.size > 1 && slide.value > 0f) {
                    // The next picture slides up from below, over the current one.
                    TileImage(
                        images[(shown + 1) % images.size],
                        Modifier.fillMaxSize().graphicsLayer { translationY = (1f - slide.value) * size.height },
                    )
                }
            }
        }
        TileImageStyle.Mosaic -> {
            // About three squares per two grid cells, as Windows Phone's People tile.
            val columns = (data.size.columns * 3 / 2).coerceAtLeast(1)
            val rows = (data.size.rows * 3 / 2).coerceAtLeast(1)
            val count = columns * rows
            // Mixed starting pictures, so rows and columns don't repeat one another.
            val picks = remember(images, count) { mutableStateListOf(*Array(count) { (it * 7 + it / columns) % images.size }) }
            val turning = remember(images, count) { mutableStateOf(-1) }
            val turn = remember { Animatable(0f) }
            LaunchedEffect(images, count) {
                if (images.size < 2) return@LaunchedEffect
                delay(liveTileDelayMs(data.id))
                var next = count % images.size
                while (true) {
                    delay(MOSAIC_MS)
                    val square = (0 until count).random()
                    turning.value = square
                    turn.snapTo(0f)
                    turn.animateTo(0.5f, tween(MOSAIC_TURN_MS / 2))
                    picks[square] = next
                    next = (next + 1) % images.size
                    turn.animateTo(1f, tween(MOSAIC_TURN_MS / 2))
                    turning.value = -1
                }
            }
            Column(Modifier.fillMaxSize()) {
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        for (c in 0 until columns) {
                            val index = r * columns + c
                            val angle = if (turning.value == index) (turn.value * 180f).let { if (it > 90f) it - 180f else it } else 0f
                            TileImage(
                                images[picks[index] % images.size],
                                Modifier.weight(1f).fillMaxSize().graphicsLayer { rotationX = angle },
                            )
                        }
                    }
                }
            }
        }
    }
}

// A soft shade at the bottom keeps the tile's name readable over bright pictures.
@Composable
private fun LabelShade() {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0.55f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.45f), // tessera-check: allow hard-coded-color
                ),
            ),
    )
}

@Composable
private fun TileImage(image: ImageBitmap, modifier: Modifier) {
    androidx.compose.foundation.Image(
        bitmap = image,
        contentDescription = null,
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = modifier,
    )
}

private const val SLIDESHOW_MS = 6_000L
private const val SLIDE_MS = 600
private const val MOSAIC_MS = 2_000L
private const val MOSAIC_TURN_MS = 500

/**
 * The tile's icon, centred, with its notification count beside it as on Windows Phone: when a count
 * arrives the icon slides left to make room and the number fades in; a new number slides up.
 * Positions are read late (in `offset {}` / `graphicsLayer {}`), so only drawing reruns while it moves.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.IconWithCount(
    count: Int,
    iconSize: Dp,
    size: TileSize,
    cellSize: Dp,
    icon: @Composable (Modifier) -> Unit,
) {
    val colors = TesseraTheme.colors
    val density = LocalDensity.current
    val gapPx = with(density) { (if (size == TileSize.Small) 3.dp else 8.dp).toPx() }
    val iconHalfPx = with(density) { iconSize.toPx() } / 2
    // The last count stays on screen while it fades away.
    var shownCount by remember { mutableStateOf(count) }
    if (count > 0) shownCount = count
    var countWidth by remember { mutableStateOf(0) }
    val showing = count > 0
    val shift = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (showing) (countWidth + gapPx) / 2f else 0f,
        animationSpec = tween(350, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "iconShift",
    )
    val countAlpha = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (showing) 1f else 0f,
        animationSpec = tween(if (showing) 300 else 200, delayMillis = if (showing) 120 else 0),
        label = "countAlpha",
    )

    icon(Modifier.align(Alignment.Center).offset { IntOffset(-kotlin.math.round(shift.value).toInt(), 0) })

    val fontSize = when (size) {
        TileSize.Small -> 18.sp
        TileSize.Large -> 48.sp
        else -> 32.sp
    } * (cellSize / REFERENCE_CELL)
    androidx.compose.animation.AnimatedContent(
        targetState = shownCount,
        transitionSpec = {
            (androidx.compose.animation.slideInVertically(tween(250)) { it / 2 } + androidx.compose.animation.fadeIn(tween(250))) togetherWith
                (androidx.compose.animation.slideOutVertically(tween(200)) { -it / 2 } + androidx.compose.animation.fadeOut(tween(200)))
        },
        label = "count",
        modifier = Modifier
            .align(Alignment.Center)
            .onSizeChanged { countWidth = it.width }
            .offset { IntOffset(kotlin.math.round(iconHalfPx + gapPx + countWidth / 2f - shift.value).toInt(), 0) }
            .graphicsLayer { alpha = countAlpha.value },
    ) { value ->
        Text(
            text = value.toString(),
            fontFamily = tessera.core.TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = fontSize,
            lineHeight = fontSize,
            color = colors.textOnAccent,
            maxLines = 1,
        )
    }
}
