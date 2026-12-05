package tessera.camera

import android.content.Context
import androidx.annotation.StringRes
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap

enum class FlashMode { Auto, On, Off }

enum class Lens { Back, Front }

enum class AspectRatio(val label: String, val portrait: Float) {
    FourThree("4:3", 3f / 4f),
    SixteenNine("16:9", 9f / 16f),
}

enum class GridLines(@StringRes val label: Int) { None(R.string.grid_none), Thirds(R.string.grid_thirds), Crosshair(R.string.grid_crosshair) }

enum class VideoQuality(val label: String) { Uhd("4K"), Fhd("1080p"), Hd("720p"), Sd("480p") }

/** A photo or video this app took, newest first in the camera roll. */
data class Capture(val uri: Uri, val isVideo: Boolean, val takenMs: Long, val name: String)

/** What the viewfinder shows and what the buttons do; the activity and renders fill it in. */
@Stable
class CameraUi {
    var caps by mutableStateOf(CameraCaps())
    var lens by mutableStateOf(Lens.Back)
    var flash by mutableStateOf(FlashMode.Auto)
    var pro by mutableStateOf(ProSettings())
    var dial by mutableStateOf<Pro?>(null)
    var zoom by mutableFloatStateOf(1f)
    /** Shown for a moment after a pinch. */
    var zooming by mutableStateOf(false)
    var recording by mutableStateOf(false)
    var recordedMs by mutableLongStateOf(0L)
    /** Counts photos taken, so the viewfinder blinks for each. */
    var shots by mutableIntStateOf(0)
    var focusPoint by mutableStateOf<Offset?>(null)
    /** Which way is up for the icons, in degrees, following the phone (the screen stays portrait). */
    var iconAngle by mutableFloatStateOf(0f)
    var captures by mutableStateOf<List<Capture>>(emptyList())
    /** Another app asked for one photo: no video, no camera roll. */
    var forResult by mutableStateOf(false)
    var settings by mutableStateOf(CameraPrefs.Values())
}

/** What the camera's buttons do. */
class CameraActions(
    val shutter: () -> Unit = {},
    val toggleVideo: () -> Unit = {},
    val switchLens: () -> Unit = {},
    val cycleFlash: () -> Unit = {},
    /** A tap on the viewfinder, in its own pixels. */
    val tap: (Offset) -> Unit = {},
    val pinch: (Float) -> Unit = {},
    val setPro: (Pro, Int) -> Unit = { _, _ -> },
    val resetPro: () -> Unit = {},
    val openRoll: () -> Unit = {},
    val openSettings: () -> Unit = {},
)

/** Pictures for the camera roll; the phone's media store in the app, painted ones in renders. */
interface CaptureImages {
    fun thumbnail(capture: Capture, px: Int): ImageBitmap?
    fun picture(capture: Capture, target: Int): Bitmap?
}

val LocalCaptureImages = staticCompositionLocalOf<CaptureImages> {
    object : CaptureImages {
        override fun thumbnail(capture: Capture, px: Int): ImageBitmap? = null
        override fun picture(capture: Capture, target: Int): Bitmap? = null
    }
}

/** The camera's own settings, kept on the phone. */
class CameraPrefs(context: Context) {
    data class Values(
        val aspect: AspectRatio = AspectRatio.FourThree,
        val grid: GridLines = GridLines.None,
        val video: VideoQuality = VideoQuality.Fhd,
        val tapToShoot: Boolean = false,
        val volumeKeys: Boolean = true,
        val proControls: Boolean = true,
        val flash: FlashMode = FlashMode.Auto,
    )

    private val prefs = context.getSharedPreferences("camera", Context.MODE_PRIVATE)

    fun read() = Values(
        aspect = enumOr(prefs.getString("aspect", null), AspectRatio.FourThree),
        grid = enumOr(prefs.getString("grid", null), GridLines.None),
        video = enumOr(prefs.getString("video", null), VideoQuality.Fhd),
        tapToShoot = prefs.getBoolean("tap_to_shoot", false),
        volumeKeys = prefs.getBoolean("volume_keys", true),
        proControls = prefs.getBoolean("pro_controls", true),
        flash = enumOr(prefs.getString("flash", null), FlashMode.Auto),
    )

    fun write(values: Values) {
        prefs.edit()
            .putString("aspect", values.aspect.name)
            .putString("grid", values.grid.name)
            .putString("video", values.video.name)
            .putBoolean("tap_to_shoot", values.tapToShoot)
            .putBoolean("volume_keys", values.volumeKeys)
            .putBoolean("pro_controls", values.proControls)
            .putString("flash", values.flash.name)
            .apply()
    }

    /** Android asks about the microphone once; after that, videos without sound if it's refused. */
    fun askedMic() = prefs.getBoolean("asked_mic", false)

    fun setAskedMic() = prefs.edit().putBoolean("asked_mic", true).apply()

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default
}
