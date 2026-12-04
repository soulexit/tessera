package tessera.core

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp

/** Which signal a glyph shows. */
enum class SignalKind { Wifi, Cellular }

/** A signal and its strength, 0 (none) to 4 (full). */
data class Signal(val kind: SignalKind, val level: Int)

/**
 * Windows Phone's signal glyphs: four rising bars for the mobile network, a dot and three arcs for
 * Wi-Fi. [level] runs 0–4 and may be in between while it animates; the unlit parts stay faint.
 */
@Composable
fun SignalGlyph(kind: SignalKind, level: Float, ink: Color, modifier: Modifier) {
    val faint = ink.copy(alpha = 0.3f)
    Canvas(modifier) {
        when (kind) {
            SignalKind.Cellular -> {
                val bars = 4
                val gap = size.width * 0.08f
                val barWidth = (size.width - gap * (bars - 1)) / bars
                for (i in 0 until bars) {
                    val barHeight = size.height * (i + 1) / bars
                    drawRect(
                        color = lerp(faint, ink, (level - i).coerceIn(0f, 1f)),
                        topLeft = Offset(i * (barWidth + gap), size.height - barHeight),
                        size = Size(barWidth, barHeight),
                    )
                }
            }
            SignalKind.Wifi -> {
                // Levels 0–4 light 0–3 arcs; the dot means connected.
                val arcs = level.coerceIn(0f, 3f)
                val center = Offset(size.width / 2, size.height)
                val stroke = size.height * 0.14f
                drawCircle(ink, radius = stroke * 0.9f, center = Offset(center.x, center.y - stroke * 0.9f))
                for (ring in 1..3) {
                    val radius = size.height * (0.32f + 0.22f * (ring - 1))
                    arc(center, radius, stroke, lerp(faint, ink, (arcs - (ring - 1)).coerceIn(0f, 1f)))
                }
            }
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
