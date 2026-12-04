package tessera.weather

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import tessera.core.TesseraTheme

/** One loop of every scene; each movement repeats a whole number of times in it, so it never jumps. */
private const val LOOP_MS = 24_000

/**
 * The weather as a moving picture in flat Metro shapes: a sun with slowly turning rays, drifting
 * clouds, falling rain lines and snow squares, a flash of lightning, sliding fog. Fills its box;
 * draws nothing behind itself. [animate] false shows a still frame.
 */
@Composable
fun WeatherScene(kind: WeatherKind, isDay: Boolean, modifier: Modifier = Modifier, animate: Boolean = true) {
    val colors = TesseraTheme.colors
    val palette = ScenePalette(
        sun = colors.accent,
        cloud = colors.textPrimary,
        backCloud = colors.textPrimary.copy(alpha = 0.45f),
        drop = colors.textPrimary.copy(alpha = 0.7f),
        bolt = colors.accent,
        moon = colors.textPrimary,
        fog = colors.textPrimary.copy(alpha = 0.3f),
    )
    val time: State<Float> = if (animate) {
        rememberInfiniteTransition(label = "weather").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(LOOP_MS, easing = LinearEasing), RepeatMode.Restart),
            label = "loop",
        )
    } else {
        remember { mutableFloatStateOf(0.3f) }
    }
    val particles = remember { Particles() }
    // Read late: only the drawing reruns each frame.
    Canvas(modifier) { drawScene(kind, isDay, time.value, palette, particles) }
}

private class ScenePalette(
    val sun: Color,
    val cloud: Color,
    val backCloud: Color,
    val drop: Color,
    val bolt: Color,
    val moon: Color,
    val fog: Color,
)

// Fixed scatter for drops, flakes and stars, the same every time.
private class Particles {
    private val random = java.util.Random(7)
    val x = FloatArray(48) { random.nextFloat() }
    val phase = FloatArray(48) { random.nextFloat() }
    val speed = IntArray(48) { 10 + random.nextInt(6) }
    val starY = FloatArray(48) { random.nextFloat() }
}

private fun wave(t: Float, times: Int, phase: Float = 0f) = sin((t * times + phase) * 2 * PI).toFloat()

private fun DrawScope.drawScene(kind: WeatherKind, isDay: Boolean, t: Float, p: ScenePalette, particles: Particles) {
    val w = size.width
    val h = size.height
    val unit = min(w, h)
    val cloudCenter = Offset(w * 0.5f, h * 0.45f)
    val cloudSize = unit * 0.42f
    when (kind) {
        WeatherKind.Clear -> if (isDay) sun(Offset(w * 0.5f, h * 0.5f), unit * 0.2f, t, p) else night(t, p, particles, Offset(w * 0.5f, h * 0.5f), unit * 0.22f)
        WeatherKind.PartlyCloudy -> {
            if (isDay) sun(Offset(w * 0.6f, h * 0.36f), unit * 0.16f, t, p) else night(t, p, particles, Offset(w * 0.62f, h * 0.36f), unit * 0.16f)
            cloud(Offset(w * 0.42f + unit * 0.05f * wave(t, 2), h * 0.56f), cloudSize, p.cloud)
        }
        WeatherKind.Cloudy -> {
            cloud(Offset(w * 0.64f + unit * 0.06f * wave(t, 1, 0.5f), h * 0.36f), cloudSize * 0.7f, p.backCloud)
            cloud(Offset(w * 0.42f + unit * 0.05f * wave(t, 2), h * 0.55f), cloudSize, p.cloud)
        }
        WeatherKind.Fog -> fog(t, p)
        WeatherKind.Drizzle -> {
            falling(t, particles, count = 10, cloudCenter, cloudSize, p.drop, length = 0.04f, speedScale = 0.7f)
            cloud(cloudCenter + Offset(unit * 0.03f * wave(t, 2), 0f), cloudSize, p.cloud)
        }
        WeatherKind.Rain -> {
            falling(t, particles, count = 18, cloudCenter, cloudSize, p.drop, length = 0.08f, speedScale = 1f)
            cloud(cloudCenter + Offset(unit * 0.03f * wave(t, 2), 0f), cloudSize, p.cloud)
        }
        WeatherKind.HeavyRain -> {
            falling(t, particles, count = 34, cloudCenter, cloudSize, p.drop, length = 0.12f, speedScale = 1.6f)
            cloud(cloudCenter + Offset(unit * 0.02f * wave(t, 3), 0f), cloudSize, p.cloud)
        }
        WeatherKind.Thunder -> {
            falling(t, particles, count = 22, cloudCenter, cloudSize, p.drop, length = 0.1f, speedScale = 1.3f)
            bolt(t, cloudCenter, cloudSize, p)
            cloud(cloudCenter, cloudSize, p.cloud)
        }
        WeatherKind.Snow -> {
            snow(t, particles, count = 26, cloudCenter, cloudSize, p.cloud)
            cloud(cloudCenter + Offset(unit * 0.03f * wave(t, 1), 0f), cloudSize, p.cloud)
        }
        WeatherKind.Sleet -> {
            falling(t, particles, count = 12, cloudCenter, cloudSize, p.drop, length = 0.07f, speedScale = 1f)
            snow(t, particles, count = 12, cloudCenter, cloudSize, p.cloud, offset = 24)
            cloud(cloudCenter + Offset(unit * 0.03f * wave(t, 1), 0f), cloudSize, p.cloud)
        }
    }
}

// A flat disc with twelve short rays, turning once per loop.
private fun DrawScope.sun(center: Offset, radius: Float, t: Float, p: ScenePalette) {
    rotate(degrees = t * 30f, pivot = center) {
        repeat(12) { i ->
            rotate(degrees = i * 30f, pivot = center) {
                drawLine(
                    color = p.sun,
                    start = Offset(center.x, center.y - radius * 1.3f),
                    end = Offset(center.x, center.y - radius * 1.65f),
                    strokeWidth = radius * 0.16f,
                    cap = StrokeCap.Butt,
                )
            }
        }
    }
    // A gentle swell, like heat.
    drawCircle(p.sun, radius * (1f + 0.03f * wave(t, 6)), center)
}

// A crescent moon and twinkling square stars.
private fun DrawScope.night(t: Float, p: ScenePalette, particles: Particles, center: Offset, radius: Float) {
    repeat(14) { i ->
        val alpha = 0.25f + 0.6f * (0.5f + 0.5f * wave(t, 3 + i % 4, particles.phase[i]))
        val side = min(size.width, size.height) * 0.012f
        val at = Offset(particles.x[i] * size.width, particles.starY[i] * size.height * 0.8f)
        if ((at - center).getDistance() > radius * 1.6f) {
            drawRect(p.moon.copy(alpha = alpha), topLeft = at, size = Size(side, side))
        }
    }
    val disc = Path().apply { addOval(Rect(center, radius)) }
    val bite = Path().apply { addOval(Rect(center + Offset(radius * 0.55f, -radius * 0.35f), radius * 0.9f)) }
    drawPath(Path.combine(PathOperation.Difference, disc, bite), p.moon)
}

// A flat cloud: three bumps on a flat-bottomed body.
private fun DrawScope.cloud(center: Offset, s: Float, color: Color) {
    val path = Path().apply {
        addOval(Rect(Offset(center.x - s * 0.36f, center.y + s * 0.02f), s * 0.3f))
        addOval(Rect(Offset(center.x + s * 0.02f, center.y - s * 0.12f), s * 0.42f))
        addOval(Rect(Offset(center.x + s * 0.42f, center.y + s * 0.08f), s * 0.26f))
        addRect(Rect(center.x - s * 0.66f, center.y + s * 0.05f, center.x + s * 0.68f, center.y + s * 0.34f))
    }
    val floor = Path().apply { addRect(Rect(center.x - s, center.y + s * 0.34f, center.x + s, center.y + s)) }
    drawPath(Path.combine(PathOperation.Difference, path, floor), color)
}

// Slanted lines falling from under the cloud, each at its own pace, fading as they fall.
private fun DrawScope.falling(
    t: Float, particles: Particles, count: Int, cloud: Offset, s: Float, color: Color, length: Float, speedScale: Float,
) {
    val top = cloud.y + s * 0.3f
    val fall = size.height - top
    val unit = min(size.width, size.height)
    repeat(count) { i ->
        val progress = ((t * particles.speed[i] * speedScale).let { it - it.toInt() } + particles.phase[i]) % 1f
        val x = cloud.x - s * 0.6f + particles.x[i] * s * 1.25f - progress * unit * 0.06f
        val y = top + progress * fall
        drawLine(
            color = color.copy(alpha = color.alpha * (1f - progress * 0.7f)),
            start = Offset(x, y),
            end = Offset(x + unit * length * 0.3f, y - unit * length),
            strokeWidth = unit * 0.008f,
            cap = StrokeCap.Butt,
        )
    }
}

// Small squares drifting down, swaying side to side.
private fun DrawScope.snow(t: Float, particles: Particles, count: Int, cloud: Offset, s: Float, color: Color, offset: Int = 0) {
    val top = cloud.y + s * 0.3f
    val fall = size.height - top
    val unit = min(size.width, size.height)
    val side = unit * 0.02f
    repeat(count) { n ->
        val i = (n + offset) % 48
        val progress = ((t * (particles.speed[i] / 3)).let { it - it.toInt() } + particles.phase[i]) % 1f
        val x = cloud.x - s * 0.6f + particles.x[i] * s * 1.25f + unit * 0.025f * wave(t, 6, particles.phase[i])
        val y = top + progress * fall
        drawRect(color.copy(alpha = color.alpha * (1f - progress * 0.6f)), topLeft = Offset(x, y), size = Size(side, side))
    }
}

// A bolt under the cloud that flashes twice, three times a loop.
private fun DrawScope.bolt(t: Float, cloud: Offset, s: Float, p: ScenePalette) {
    val local = (t * 3) % 1f
    val on = local in 0.30f..0.34f || local in 0.38f..0.41f
    if (!on) return
    val x = cloud.x + s * 0.05f
    val y = cloud.y + s * 0.3f
    val bolt = Path().apply {
        moveTo(x, y)
        lineTo(x - s * 0.22f, y + s * 0.5f)
        lineTo(x - s * 0.04f, y + s * 0.5f)
        lineTo(x - s * 0.16f, y + s * 0.95f)
        lineTo(x + s * 0.2f, y + s * 0.36f)
        lineTo(x + s * 0.02f, y + s * 0.36f)
        lineTo(x + s * 0.12f, y)
        close()
    }
    drawPath(bolt, p.bolt)
}

// Bars of mist sliding past each other.
private fun DrawScope.fog(t: Float, p: ScenePalette) {
    val unit = min(size.width, size.height)
    val bar = unit * 0.05f
    repeat(5) { i ->
        val y = size.height * (0.3f + i * 0.1f)
        val width = size.width * (0.45f + 0.1f * (i % 3))
        val dir = if (i % 2 == 0) 1 else -1
        val x = size.width * 0.5f - width / 2 + dir * unit * 0.08f * wave(t, 2, i * 0.2f)
        drawRect(p.fog, topLeft = Offset(x, y), size = Size(width, bar))
    }
}
