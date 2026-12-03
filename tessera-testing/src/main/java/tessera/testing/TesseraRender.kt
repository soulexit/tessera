package tessera.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import tessera.core.TesseraTheme
import java.io.File
import kotlin.math.roundToInt

/**
 * Renders Tessera UI to PNG files on the computer, inside a Robolectric unit test.
 *
 * ```
 * @RunWith(RobolectricTestRunner::class)
 * @GraphicsMode(GraphicsMode.Mode.NATIVE)
 * class MyRenders {
 * @get:Rule val tessera = TesseraRender()
 *
 * @Test fun tiles() {
 *     tessera.render("tile-sizes") { MyTiles() }
 *     tessera.filmstrip("tile-flip", startMs = 6000, durationMs = 800) { FlippingTile() }
 * }
 * ```
 *
 * Files go to `<module>/build/tessera-renders/<name>.png`. Time is fully controlled, so the
 * same code always produces the same images: frame 4 of a flip is always the same picture.
 */
class TesseraRender : TestRule {
    val compose = createAndroidComposeRule<ComponentActivity>()

    // One composition per test (a Compose test rule allows only one setContent), so each
    // render swaps what's shown instead.
    private var slot: (@Composable () -> Unit)? by mutableStateOf(null)
    private var slotWidth: Dp? by mutableStateOf(null)
    private var slotDark: Boolean by mutableStateOf(true)
    private var started = false

    override fun apply(base: Statement, description: Description): Statement = compose.apply(base, description)

    /** Renders [content] on the Tessera background (dark unless [darkTheme] is false), after [settleMs] of animation (e.g. tile entrance). */
    fun render(
        name: String,
        width: Dp? = null,
        darkTheme: Boolean = true,
        settleMs: Long = SETTLE_MS,
        content: @Composable () -> Unit,
    ): File {
        show(width, darkTheme, content)
        compose.mainClock.advanceTimeBy(settleMs)
        return save(name, capture())
    }

    /**
     * Renders an animation as one image: [frames] snapshots side by side, evenly spread over
     * [durationMs] starting [startMs] after [content] appears, each labelled with its time.
     * Use [trigger] to start an animation by hand, e.g. `{ compose.onNodeWithText("Store").performClick() }`;
     * [startMs] then counts from the trigger.
     */
    fun filmstrip(
        name: String,
        durationMs: Long,
        frames: Int = 8,
        startMs: Long = 0,
        width: Dp? = null,
        darkTheme: Boolean = true,
        trigger: (() -> Unit)? = null,
        content: @Composable () -> Unit,
    ): File {
        require(frames >= 2) { "A filmstrip needs at least 2 frames" }
        show(width, darkTheme, content)
        if (trigger != null) {
            compose.mainClock.advanceTimeBy(SETTLE_MS)
            trigger()
        }
        compose.mainClock.advanceTimeBy(startMs)
        val step = durationMs / (frames - 1)
        val shots = mutableListOf<Pair<Long, Bitmap>>()
        for (i in 0 until frames) {
            if (i > 0) compose.mainClock.advanceTimeBy(step)
            shots += (startMs + i * step) to capture()
        }
        return save(name, stitch(shots))
    }

    private fun show(width: Dp?, darkTheme: Boolean, content: @Composable () -> Unit) {
        // Infinite animations (live tiles) would never let the clock settle on their own.
        compose.mainClock.autoAdvance = false
        slot = content
        slotWidth = width
        slotDark = darkTheme
        // Make Compose see the swap now, not whenever the next global snapshot is applied.
        Snapshot.sendApplyNotifications()
        if (!started) {
            started = true
            compose.setContent {
                TesseraTheme(darkTheme = slotDark) {
                    val sized = slotWidth?.let { Modifier.width(it) } ?: Modifier
                    Box(
                        modifier = sized
                            .background(TesseraTheme.colors.background)
                            .testTag(TAG),
                    ) { slot?.invoke() }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
    }

    // Draws the window in software and crops to the rendered area. (Compose's captureToImage
    // waits for a screen copy that Robolectric doesn't deliver.)
    private fun capture(): Bitmap {
        compose.waitForIdle()
        // Robolectric doesn't lay the window out again on its own after content changes,
        // so without this the previous render's layout would be drawn.
        compose.runOnUiThread {
            val window = compose.activity.window.decorView
            window.measure(
                View.MeasureSpec.makeMeasureSpec(window.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(window.height, View.MeasureSpec.EXACTLY),
            )
            window.layout(0, 0, window.width, window.height)
        }
        compose.waitForIdle()
        val bounds = compose.onNodeWithTag(TAG).fetchSemanticsNode().boundsInWindow
        var shot: Bitmap? = null
        compose.runOnUiThread {
            val window = compose.activity.window.decorView
            val full = Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888)
            window.draw(Canvas(full))
            val left = bounds.left.roundToInt().coerceIn(0, full.width - 1)
            val top = bounds.top.roundToInt().coerceIn(0, full.height - 1)
            val right = bounds.right.roundToInt().coerceIn(left + 1, full.width)
            val bottom = bounds.bottom.roundToInt().coerceIn(top + 1, full.height)
            shot = Bitmap.createBitmap(full, left, top, right - left, bottom - top)
        }
        return checkNotNull(shot)
    }

    private fun stitch(shots: List<Pair<Long, Bitmap>>): Bitmap {
        val w = shots.maxOf { it.second.width }
        val h = shots.maxOf { it.second.height }
        val gap = 8
        val label = 36
        val strip = Bitmap.createBitmap(shots.size * w + (shots.size - 1) * gap, h + label, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(strip)
        canvas.drawColor(android.graphics.Color.rgb(40, 40, 40))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 24f
            typeface = Typeface.MONOSPACE
        }
        shots.forEachIndexed { i, (time, bitmap) ->
            val x = i * (w + gap)
            canvas.drawBitmap(bitmap, x.toFloat(), 0f, null)
            canvas.drawText("${time}ms", x + 8f, h + 27f, paint)
        }
        return strip
    }

    private fun save(name: String, bitmap: Bitmap): File {
        val file = File(OUTPUT_DIR, "$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("Tessera render: ${file.absolutePath}")
        return file
    }

    companion object {
        /** Relative to the module, where Gradle runs unit tests. */
        const val OUTPUT_DIR = "build/tessera-renders"
        // Long enough for entrance animations to finish before anything is captured or tapped.
        const val SETTLE_MS = 600L
        private const val TAG = "tessera-render"
    }
}
