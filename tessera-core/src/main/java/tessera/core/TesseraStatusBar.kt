package tessera.core

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * What the status bar shows. Levels run 0–4; null hides that icon (no SIM, Wi-Fi off).
 * [notificationIcons] are the small icons of waiting notifications, newest first.
 */
@Immutable
data class StatusBarState(
    val time: String = "",
    val batteryPercent: Int = 100,
    val charging: Boolean = false,
    val cellLevel: Int? = null,
    val wifiLevel: Int? = null,
    val notificationIcons: List<ImageBitmap> = emptyList(),
)

/** A camera hole or notch across the status bar, from [start] to [end] measured from the left edge. */
@Immutable
data class StatusBarCutout(val start: Dp, val end: Dp)

/**
 * Windows Phone's status bar: signal, Wi-Fi and notifications on the left; battery and time on the
 * right, in the theme's colours (white on black, or black on white in the light theme). The glyphs are drawn here (square bars, plain arcs), not taken from an icon set.
 *
 * [cutouts] are the screen's camera holes: icons start after one at the left or right edge, and the
 * left group stops before one in the middle.
 */
@Composable
fun TesseraStatusBar(
    state: StatusBarState,
    modifier: Modifier = Modifier,
    height: Dp = 24.dp,
    cutouts: List<StatusBarCutout> = emptyList(),
    battery: BatteryStyle = BatteryStyle.Icon,
) {
    val ink = TesseraTheme.colors.textPrimary
    val paper = TesseraTheme.colors.background
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(paper),
    ) {
        var startPad = EDGE
        var endPad = EDGE
        var leftLimit = maxWidth
        cutouts.forEach { cutout ->
            when {
                cutout.start <= EDGE -> startPad = maxOf(startPad, cutout.end + GAP)
                cutout.end >= maxWidth - EDGE -> endPad = maxOf(endPad, maxWidth - cutout.start + GAP)
                else -> leftLimit = minOf(leftLimit, cutout.start - GAP)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = startPad, end = endPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GAP),
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = (leftLimit - startPad).coerceAtLeast(0.dp))
                    .clipToBounds(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GAP),
            ) {
                state.cellLevel?.let { CellSignal(it, ink) }
                state.wifiLevel?.let { WifiSignal(it, ink) }
                state.notificationIcons.take(MAX_NOTIFICATION_ICONS).forEach {
                    Icon(bitmap = it, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            if (battery != BatteryStyle.Icon) {
                Text(
                    text = "${state.batteryPercent}%",
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    color = if (state.batteryPercent <= LOW_BATTERY && !state.charging) LowBattery else ink,
                )
            }
            if (battery != BatteryStyle.Percent) Battery(state.batteryPercent, state.charging, ink, paper)
            Text(
                text = state.time,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                color = ink,
            )
        }
    }
}

private val EDGE = 12.dp
private val GAP = 8.dp

private const val MAX_NOTIFICATION_ICONS = 4
private fun Color.dim() = copy(alpha = 0.3f)

// Four square bars of rising height; the lit ones show the level.
@Composable
private fun CellSignal(level: Int, ink: Color) {
    Canvas(Modifier.size(width = 15.dp, height = 12.dp)) {
        val bars = 4
        val gap = size.width * 0.08f
        val barWidth = (size.width - gap * (bars - 1)) / bars
        for (i in 0 until bars) {
            val barHeight = size.height * (i + 1) / bars
            drawRect(
                color = if (i < level) ink else ink.dim(),
                topLeft = Offset(i * (barWidth + gap), size.height - barHeight),
                size = Size(barWidth, barHeight),
            )
        }
    }
}

// A dot and three arcs fanning up; the lit ones show the level.
@Composable
private fun WifiSignal(level: Int, ink: Color) {
    Canvas(Modifier.size(width = 16.dp, height = 12.dp)) {
        // Levels 0–4 light 0–3 arcs; the dot means connected.
        val litArcs = level.coerceIn(0, 3)
        val center = Offset(size.width / 2, size.height)
        val stroke = size.height * 0.14f
        drawCircle(ink, radius = stroke * 0.9f, center = Offset(center.x, center.y - stroke * 0.9f))
        for (ring in 1..3) {
            val radius = size.height * (0.32f + 0.22f * (ring - 1))
            arc(center, radius, stroke, if (ring <= litArcs) ink else ink.dim())
        }
    }
}

private fun DrawScope.arc(center: Offset, radius: Float, stroke: Float, color: Color) {
    drawArc(
        color = color,
        startAngle = 225f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(width = stroke),
    )
}

// An outlined battery filled to the charge, with a bolt while charging.
@Composable
private fun Battery(percent: Int, charging: Boolean, ink: Color, paper: Color) {
    Canvas(Modifier.size(width = 24.dp, height = 11.dp)) {
        val nub = size.width * 0.08f
        val body = Size(size.width - nub, size.height)
        val line = size.height * 0.1f
        drawRect(ink, size = body, style = Stroke(width = line))
        drawRect(ink, topLeft = Offset(body.width, size.height * 0.3f), size = Size(nub, size.height * 0.4f))
        val inset = line * 2
        val fill = (body.width - inset * 2) * percent.coerceIn(0, 100) / 100f
        drawRect(
            color = if (percent <= LOW_BATTERY && !charging) LowBattery else ink,
            topLeft = Offset(inset, inset),
            size = Size(fill, body.height - inset * 2),
        )
        if (charging) {
            // The bolt is cut out of the fill so it shows on any charge.
            val w = body.width
            val h = body.height
            val bolt = Path().apply {
                moveTo(w * 0.55f, h * 0.08f)
                lineTo(w * 0.36f, h * 0.55f)
                lineTo(w * 0.5f, h * 0.55f)
                lineTo(w * 0.44f, h * 0.92f)
                lineTo(w * 0.66f, h * 0.42f)
                lineTo(w * 0.52f, h * 0.42f)
                close()
            }
            drawPath(bolt, paper)
            drawPath(bolt, ink, style = Stroke(width = line * 0.8f))
        }
    }
}

private const val LOW_BATTERY = 15
// Windows Phone's red, in both themes. tessera-check: allow hard-coded-color
private val LowBattery = Color(0xFFE51400)
