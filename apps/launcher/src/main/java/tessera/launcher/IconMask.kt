package tessera.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Turns an app's icon into a one-colour mask (white where the logo is), the way Windows Phone
 * showed apps on tiles. Uses the app's themed icon on Android 13+; otherwise the foreground of its
 * adaptive icon, keeping its white parts (most apps draw a white logo over a coloured background)
 * or, for a small coloured logo on a plain background, its whole shape. Null when neither gives a
 * clean shape (a full-colour picture, or an old square icon).
 */
object IconMask {
    private const val LAYER = 216
    private const val OUT = 128

    fun of(icon: Drawable): ImageBitmap? = runCatching {
        val adaptive = icon as? AdaptiveIconDrawable ?: return null
        if (Build.VERSION.SDK_INT >= 33) {
            adaptive.monochrome?.let { layer -> draw(layer)?.let { (pixels, _) -> return finish(alphaOf(pixels)) } }
        }
        val (pixels, _) = draw(adaptive.foreground ?: return null) ?: return null
        finish(logoOf(pixels))
    }.getOrNull()

    // The layer at 216 px; the visible icon is its middle two thirds.
    private fun draw(layer: Drawable): Pair<IntArray, Int>? {
        val bitmap = Bitmap.createBitmap(LAYER, LAYER, Bitmap.Config.ARGB_8888)
        layer.setBounds(0, 0, LAYER, LAYER)
        layer.draw(Canvas(bitmap))
        val pixels = IntArray(LAYER * LAYER)
        bitmap.getPixels(pixels, 0, LAYER, 0, 0, LAYER, LAYER)
        bitmap.recycle()
        return pixels to LAYER
    }

    private fun inside(i: Int): Boolean {
        val x = i % LAYER
        val y = i / LAYER
        return x in LAYER / 6 until LAYER * 5 / 6 && y in LAYER / 6 until LAYER * 5 / 6
    }

    private fun alphaOf(pixels: IntArray) = FloatArray(pixels.size) { i -> if (inside(i)) (pixels[i] ushr 24) / 255f else 0f }

    private fun logoOf(pixels: IntArray): FloatArray? {
        var opaque = 0f
        var white = 0f
        val alpha = FloatArray(pixels.size)
        val whiteness = FloatArray(pixels.size)
        for (i in pixels.indices) {
            if (!inside(i)) continue
            val p = pixels[i]
            val a = (p ushr 24) / 255f
            // How white: the weakest channel decides (white has all three high).
            val least = minOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF) / 255f
            val w = a * ((least - 0.62f) / 0.25f).coerceIn(0f, 1f)
            alpha[i] = a
            whiteness[i] = w
            opaque += a
            white += w
        }
        val area = (LAYER * 2 / 3f).let { it * it }
        return when {
            opaque < area * 0.01f -> null
            // A white logo on the background layer's colour.
            white / opaque >= 0.5f -> whiteness
            // A small coloured logo (e.g. a letter) on a plain background: its outline.
            opaque / area <= 0.3f -> alpha
            else -> null
        }
    }

    // Crops to the logo, square, with a little room, and makes it white at OUT px.
    private fun finish(mask: FloatArray?): ImageBitmap? {
        mask ?: return null
        var left = LAYER; var top = LAYER; var right = -1; var bottom = -1
        for (i in mask.indices) {
            if (mask[i] > 0.1f) {
                val x = i % LAYER; val y = i / LAYER
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
        if (right < left || bottom < top) return null
        val side = (maxOf(right - left, bottom - top) * 1.06f).toInt().coerceAtLeast(8)
        val cx = (left + right) / 2f
        val cy = (top + bottom) / 2f
        val out = IntArray(OUT * OUT)
        for (y in 0 until OUT) for (x in 0 until OUT) {
            val sx = (cx - side / 2f + (x + 0.5f) * side / OUT).toInt()
            val sy = (cy - side / 2f + (y + 0.5f) * side / OUT).toInt()
            val a = if (sx in 0 until LAYER && sy in 0 until LAYER) mask[sy * LAYER + sx] else 0f
            out[y * OUT + x] = ((a * 255).toInt() shl 24) or 0xFFFFFF
        }
        return Bitmap.createBitmap(out, OUT, OUT, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}
