package tessera.camera

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tessera.testing.TesseraRender

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class CameraRenders {
    @get:Rule val tessera = TesseraRender()

    private val lumia = CameraCaps(
        manualSensor = true,
        iso = 100..3200,
        exposureNs = 100_000L..1_000_000_000L,
        minFocusDiopters = 10f,
        ev = -6..6,
        awbModes = setOf(1, 2, 3, 5, 6),
        hasFlash = true,
        hasFront = true,
        maxZoom = 8f,
    )

    private fun painted(width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        AndroidCanvas(bitmap).drawRect(
            0f, 0f, width.toFloat(), height.toFloat(),
            Paint().apply { shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), 0xFFE76F51.toInt(), 0xFF2A9D8F.toInt(), Shader.TileMode.CLAMP) },
        )
        return bitmap
    }

    private val images = object : CaptureImages {
        override fun thumbnail(capture: Capture, px: Int): ImageBitmap = painted(px, px).asImageBitmap()
        override fun picture(capture: Capture, target: Int): Bitmap = painted(target, target * 3 / 4)
    }

    // A landscape at dusk stands in for the camera.
    private val scene: @Composable (Modifier) -> Unit = { modifier ->
        Canvas(modifier) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF1B3A5C), Color(0xFFE9A06B)), endY = size.height * 0.62f))
            drawRect(Color(0xFF203826), topLeft = Offset(0f, size.height * 0.62f), size = Size(size.width, size.height * 0.38f))
            drawCircle(Color(0xFFFFD9A0), radius = size.width * 0.09f, center = Offset(size.width * 0.7f, size.height * 0.5f))
        }
    }

    private fun ui(block: CameraUi.() -> Unit = {}) = CameraUi().apply {
        caps = lumia
        captures = listOf(Capture(Uri.parse("content://media/external/images/media/1"), false, 0L, "WP_1.jpg"))
        block()
    }

    private fun camera(ui: CameraUi): @Composable () -> Unit = {
        CompositionLocalProvider(LocalCaptureImages provides images) {
            CameraScreen(ui, CameraActions(setPro = { pro, i -> ui.pro = ui.pro.with(pro, i) }), scene)
        }
    }

    private fun settle() {
        tessera.compose.mainClock.advanceTimeBy(500)
        Thread.sleep(500)
        tessera.compose.mainClock.advanceTimeBy(500)
    }

    @Test
    fun viewfinder() {
        val content = camera(ui())
        tessera.render("camera", content = content)
        settle()
        tessera.render("camera", content = content)
    }

    @Test
    fun proDial() {
        val state = ui { pro = ProSettings().with(Pro.Iso, 3) }
        val content = camera(state)
        tessera.render("camera", content = content)
        tessera.compose.onNodeWithText("ISO").performClick()
        settle()
        tessera.render("camera-pro-iso", content = content)
        state.dial = Pro.WhiteBalance
        settle()
        tessera.render("camera-pro-wb", content = content)
    }

    @Test
    fun recording() {
        tessera.render("camera-recording", content = camera(ui { recording = true; recordedMs = 83_000; settings = settings.copy(grid = GridLines.Thirds) }))
    }

    @Test
    fun turned() {
        tessera.render("camera-landscape", content = camera(ui { iconAngle = 90f; settings = settings.copy(aspect = AspectRatio.SixteenNine) }))
    }

    @Test
    fun settings() {
        tessera.render("camera-settings") {
            CameraSettingsPage(CameraPrefs.Values(), VideoQuality.entries, {}, {})
        }
    }

    @Test
    fun ask() {
        tessera.render("camera-ask") { AskCamera(denied = false) {} }
    }

    @Test
    @Config(qualifiers = "w320dp-h570dp-xhdpi")
    fun narrow() {
        val state = ui { dial = Pro.Shutter }
        tessera.render("camera-narrow", content = camera(state))
    }

    @Test
    @Config(qualifiers = "tr-w360dp-h800dp-xxhdpi")
    fun turkish() {
        val content = camera(ui { pro = ProSettings().with(Pro.Iso, 3); dial = Pro.WhiteBalance })
        tessera.render("tr-camera", content = content)
        settle()
        tessera.render("tr-camera", content = content)
    }
}
