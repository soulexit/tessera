package tessera.camera

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraSystemBars
import tessera.core.TesseraTheme

// A recording's red dot is red whatever the accent. tessera-check: allow hard-coded-color
private val Recording = Color(0xFFE51400)

/**
 * Lumia Camera on a portrait screen: the viewfinder from the top, flash and front camera over it,
 * the pro controls (white balance, focus, ISO, shutter, exposure) on a row that opens Lumia's half
 * dial, and the camera roll, photo and video buttons along the bottom. Icons turn with the phone.
 * Always dark. [viewfinder] draws the camera's picture (a still in renders).
 */
@Composable
fun CameraScreen(ui: CameraUi, actions: CameraActions, viewfinder: @Composable (Modifier) -> Unit) {
    TesseraTheme(darkTheme = true) {
        TesseraSystemBars(dark = true)
        val colors = TesseraTheme.colors
        val scrim = colors.background.copy(alpha = 0.55f)
        val angle by animateFloatAsState(ui.iconAngle, tween(250), label = "icons")
        Box(Modifier.fillMaxSize().background(colors.background)) {
            Viewfinder(
                ui = ui,
                actions = actions,
                modifier = Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .aspectRatio(ui.settings.aspect.portrait)
                    .align(Alignment.TopCenter),
                viewfinder = viewfinder,
            )

            TopBar(ui, actions, angle, Modifier.align(Alignment.TopCenter))

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                val dial = ui.dial
                AnimatedVisibility(dial != null, enter = fadeIn(tween(120)), exit = fadeOut(tween(120))) {
                    // Remembers the last dial while it fades out.
                    val shown = remember { arrayOfNulls<Pro>(1) }
                    if (dial != null) shown[0] = dial
                    shown[0]?.let { pro ->
                        ProDial(
                            steps = ProDials.steps(pro, ui.caps),
                            selected = ui.pro.indexOf(pro, ui.caps),
                            onSelect = { actions.setPro(pro, it) },
                        )
                    }
                }
                if (ui.settings.proControls) {
                    val available = ProDials.available(ui.caps)
                    if (available.isNotEmpty()) ProRow(ui, available, scrim) { ui.dial = if (ui.dial == it) null else it }
                }
                BottomBar(ui, actions, angle, scrim)
            }
        }
    }
}

@Composable
private fun Viewfinder(ui: CameraUi, actions: CameraActions, modifier: Modifier, viewfinder: @Composable (Modifier) -> Unit) {
    val colors = TesseraTheme.colors
    Box(modifier.clipToBounds()) {
        viewfinder(Modifier.fillMaxSize())

        if (ui.settings.grid != GridLines.None) {
            val line = colors.textPrimary.copy(alpha = 0.45f)
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 1.dp.toPx()
                when (ui.settings.grid) {
                    GridLines.Thirds -> for (i in 1..2) {
                        drawLine(line, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), stroke)
                        drawLine(line, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), stroke)
                    }
                    GridLines.Crosshair -> {
                        val arm = 24.dp.toPx()
                        drawLine(line, center - Offset(arm, 0f), center + Offset(arm, 0f), stroke)
                        drawLine(line, center - Offset(0f, arm), center + Offset(0f, arm), stroke)
                    }
                    GridLines.None -> Unit
                }
            }
        }

        ui.focusPoint?.let { FocusBrackets(it) }

        // No shutter sound: the viewfinder blinks instead.
        val blink = remember { Animatable(0f) }
        LaunchedEffect(ui.shots) {
            if (ui.shots == 0) return@LaunchedEffect
            blink.snapTo(0.8f)
            blink.animateTo(0f, tween(220))
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = blink.value }.background(colors.background))

        if (ui.zooming) {
            Text(
                text = String.format(java.util.Locale.getDefault(), "%.1f×", ui.zoom),
                fontFamily = TesseraFontFamily,
                fontSize = 28.sp,
                fontWeight = FontWeight.Light,
                color = colors.textPrimary,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // Taps focus (or shoot); two fingers zoom.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { ui.dial = null; actions.tap(it) } }
                .pointerInput(Unit) { detectTransformGestures { _, _, zoom, _ -> if (zoom != 1f) actions.pinch(zoom) } },
        )
    }
}

@Composable
private fun FocusBrackets(point: Offset) {
    val ink = TesseraTheme.colors.textPrimary
    val grow = remember(point) { Animatable(1.25f) }
    LaunchedEffect(point) { grow.animateTo(1f, tween(200)) }
    Canvas(Modifier.fillMaxSize()) {
        val half = 36.dp.toPx() * grow.value
        val arm = 12.dp.toPx()
        val stroke = 2.dp.toPx()
        val l = point.x - half
        val t = point.y - half
        val r = point.x + half
        val b = point.y + half
        // Square corner brackets, as Lumia drew them.
        for ((corner, dx, dy) in listOf(Triple(Offset(l, t), 1, 1), Triple(Offset(r, t), -1, 1), Triple(Offset(l, b), 1, -1), Triple(Offset(r, b), -1, -1))) {
            drawLine(ink, corner, corner + Offset(arm * dx, 0f), stroke)
            drawLine(ink, corner, corner + Offset(0f, arm * dy), stroke)
        }
    }
}

@Composable
private fun TopBar(ui: CameraUi, actions: CameraActions, angle: Float, modifier: Modifier) {
    val colors = TesseraTheme.colors
    Row(
        modifier = modifier
            .statusBarsPadding()
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ui.caps.hasFlash && ui.lens == Lens.Back) {
            val (icon, label) = when (ui.flash) {
                FlashMode.Auto -> TesseraIcons.FlashAuto to stringResource(R.string.flash_auto)
                FlashMode.On -> TesseraIcons.Flash to stringResource(R.string.flash_on)
                FlashMode.Off -> TesseraIcons.FlashOff to stringResource(R.string.flash_off)
            }
            GlyphButton(icon, label, angle, actions.cycleFlash)
        }
        if (ui.caps.hasFront && !ui.recording) {
            GlyphButton(TesseraIcons.CameraSwitch, if (ui.lens == Lens.Back) stringResource(R.string.front_camera) else stringResource(R.string.main_camera), angle, actions.switchLens)
        }
        Spacer(Modifier.weight(1f))
        if (ui.recording) {
            Box(Modifier.size(10.dp).background(Recording, CircleShape)) // A dot. tessera-check: allow rounded-corners
            Text(
                text = recordingTime(ui.recordedMs),
                fontFamily = TesseraFontFamily,
                fontSize = 18.sp,
                color = colors.textPrimary,
                modifier = Modifier.padding(start = 8.dp, end = 12.dp),
            )
        } else if (!ui.forResult) {
            Box(
                Modifier
                    .size(48.dp)
                    .description(stringResource(R.string.settings))
                    .clickable { actions.openSettings() },
                contentAlignment = Alignment.Center,
            ) {
                Text("•••", fontFamily = TesseraFontFamily, fontSize = 14.sp, color = colors.textPrimary, modifier = Modifier.rotate(angle))
            }
        }
    }
}

internal fun recordingTime(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun GlyphButton(icon: Int, label: String, angle: Float, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = TesseraTheme.colors.textPrimary, modifier = Modifier.size(22.dp).rotate(angle))
    }
}

@Composable
private fun ProRow(ui: CameraUi, available: List<Pro>, scrim: Color, onOpen: (Pro) -> Unit) {
    val colors = TesseraTheme.colors
    Row(Modifier.fillMaxWidth().background(scrim).padding(vertical = 6.dp)) {
        for (pro in available) {
            val open = ui.dial == pro
            val step = ui.pro.step(pro, ui.caps)
            Column(
                Modifier.weight(1f).clickable { onOpen(pro) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(pro.label), fontFamily = TesseraFontFamily, fontSize = 12.sp, color = if (open) colors.accent else colors.textSecondary, maxLines = 1)
                Text(
                    text = step.text(LocalContext.current),
                    fontFamily = TesseraFontFamily,
                    fontSize = 15.sp,
                    color = if (open) colors.accent else colors.textPrimary,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Lumia Camera's half dial: the stops around an arc, the chosen one at the top. Drag sideways to
 * turn it, or tap a stop.
 */
@Composable
private fun ProDial(steps: List<Step>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = TesseraTheme.colors
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val context = LocalContext.current
    var position by remember(steps) { mutableFloatStateOf(selected.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(selected, dragging) { if (!dragging) position = selected.toFloat() }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val radius = minOf(maxWidth / 2 - 40.dp, 150.dp)
        val radiusPx = with(density) { radius.toPx() }
        // Stops sit far enough apart for their names: a tenth of the half circle at least.
        val widest = remember(steps) {
            steps.maxOf { measurer.measure(it.text(context), TextStyle(fontFamily = TesseraFontFamily, fontSize = 17.sp)).size.width }
        }
        val spacing = with(density) { ((widest + 12.dp.toPx()) / (radiusPx + 22.dp.toPx())) }.coerceIn((PI / 11).toFloat(), (PI / 4).toFloat())
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(radius + 44.dp)
                .description(stringResource(R.string.dial))
                .pointerInput(steps) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, dx ->
                        change.consume()
                        position = (position - dx / (radiusPx * spacing)).coerceIn(0f, steps.lastIndex.toFloat())
                        val near = position.roundToInt()
                        if (near != selected) onSelect(near)
                    }
                }
                .pointerInput(steps, selected) {
                    detectTapGestures { tap ->
                        val centre = Offset(size.width / 2f, size.height.toFloat())
                        val a = kotlin.math.atan2(tap.y - centre.y, tap.x - centre.x) // -π (left) to 0 (right)
                        val index = (selected + (a + PI / 2) / spacing).roundToInt()
                        if (index in steps.indices) onSelect(index)
                    }
                },
        ) {
            val centre = Offset(size.width / 2f, size.height)
            drawCircle(colors.background.copy(alpha = 0.45f), radiusPx + 40.dp.toPx(), centre)
            drawArc(
                color = colors.textSecondary,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = centre - Offset(radiusPx, radiusPx),
                size = Size(radiusPx * 2, radiusPx * 2),
                style = Stroke(1.5.dp.toPx()),
            )
            val near = position.roundToInt()
            steps.forEachIndexed { i, step ->
                val a = -PI / 2 + (i - position) * spacing
                if (a < -PI - 0.01 || a > 0.01) return@forEachIndexed
                val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
                val chosen = i == near
                val ink = if (chosen) colors.accent else colors.textPrimary
                // Fades towards the ends of the arc.
                val fade = (1f - abs((a + PI / 2) / (PI / 2)).toFloat() * 0.6f).coerceIn(0f, 1f)
                drawLine(ink.copy(alpha = fade), centre + dir * (radiusPx - 10.dp.toPx()), centre + dir * radiusPx, 2.dp.toPx())
                val text = measurer.measure(
                    step.text(context),
                    TextStyle(fontFamily = TesseraFontFamily, fontSize = if (chosen) 17.sp else 13.sp, color = ink.copy(alpha = fade)),
                )
                val at = centre + dir * (radiusPx + 22.dp.toPx())
                // Long names near the ends stay on screen.
                val left = (at.x - text.size.width / 2f).coerceIn(4.dp.toPx(), size.width - text.size.width - 4.dp.toPx())
                drawText(text, topLeft = Offset(left, at.y - text.size.height / 2f))
            }
            pointer(centre - Offset(0f, radiusPx - 14.dp.toPx()), colors.textPrimary)
        }
    }
}

// A small triangle under the chosen stop, pointing up at it.
private fun DrawScope.pointer(tip: Offset, ink: Color) {
    val w = 7.dp.toPx()
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(tip.x - w, tip.y + w * 1.4f)
        lineTo(tip.x + w, tip.y + w * 1.4f)
        close()
    }
    drawPath(path, ink)
}

@Composable
private fun BottomBar(ui: CameraUi, actions: CameraActions, angle: Float, scrim: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(scrim)
            .navigationBarsPadding()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        Box(Modifier.width(72.dp), contentAlignment = Alignment.Center) {
            val last = ui.captures.firstOrNull()
            if (!ui.forResult && !ui.recording && last != null) LastCapture(last, angle, actions.openRoll)
        }
        RoundButton(
            icon = TesseraIcons.Camera,
            label = stringResource(R.string.take_photo),
            size = 76.dp,
            iconSize = 32.dp,
            angle = angle,
            onClick = actions.shutter,
        )
        Box(Modifier.width(72.dp), contentAlignment = Alignment.Center) {
            if (!ui.forResult) {
                RoundButton(
                    icon = if (ui.recording) TesseraIcons.RecordStop else TesseraIcons.Video,
                    label = if (ui.recording) stringResource(R.string.stop_recording) else stringResource(R.string.record_video),
                    size = 52.dp,
                    iconSize = 22.dp,
                    angle = angle,
                    tint = if (ui.recording) Recording else null,
                    onClick = actions.toggleVideo,
                )
            }
        }
    }
}

/** Lumia's round camera buttons: an outline that fills while pressed. */
@Composable
private fun RoundButton(icon: Int, label: String, size: Dp, iconSize: Dp, angle: Float, tint: Color? = null, onClick: () -> Unit) {
    val colors = TesseraTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        Modifier
            .size(size)
            // Round, like Windows Phone's app bar buttons. tessera-check: allow rounded-corners
            .border(2.dp, colors.textPrimary, CircleShape)
            .background(if (pressed) colors.textPrimary else Color.Transparent, CircleShape) // tessera-check: allow rounded-corners
            .clickable(interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            label,
            tint = tint ?: if (pressed) colors.background else colors.textPrimary,
            modifier = Modifier.size(iconSize).rotate(angle),
        )
    }
}

@Composable
private fun LastCapture(capture: Capture, angle: Float, onClick: () -> Unit) {
    val images = LocalCaptureImages.current
    val px = with(LocalDensity.current) { 52.dp.roundToPx() }
    val image by produceState<ImageBitmap?>(null, capture.uri) {
        value = withContext(Dispatchers.IO) { runCatching { images.thumbnail(capture, px) }.getOrNull() }
    }
    Box(
        Modifier
            .size(52.dp)
            .rotate(angle)
            .border(1.dp, TesseraTheme.colors.textSecondary)
            .description(stringResource(R.string.camera_roll))
            .clickable(onClick = onClick),
    ) {
        image?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

/** Shown until Android lets the camera in. */
@Composable
fun AskCamera(denied: Boolean, onAsk: () -> Unit) {
    TesseraTheme(darkTheme = true) {
        TesseraSystemBars(dark = true)
        tessera.controls.TesseraPage(appTitle = stringResource(R.string.app_title), title = stringResource(R.string.camera)) {
            Text(
                text = if (denied) stringResource(R.string.camera_denied)
                else stringResource(R.string.camera_ask),
                fontFamily = TesseraFontFamily,
                fontSize = 18.sp,
                color = TesseraTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            tessera.controls.TesseraButton(if (denied) stringResource(R.string.open_settings) else stringResource(R.string.allow_camera), onAsk, Modifier.padding(horizontal = 16.dp))
        }
    }
}


/** Names a control for TalkBack; the text is read in composition, where resources are at hand. */
private fun Modifier.description(text: String) = semantics { contentDescription = text }
