package tessera.camera

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import androidx.annotation.StringRes
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import android.view.OrientationEventListener
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import tessera.core.findActivity
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CameraActivity : ComponentActivity() {
    private val ui = CameraUi()
    private var shutterKey: (() -> Unit)? = null
    private lateinit var orientation: OrientationEventListener
    private var surfaceRotation = Surface.ROTATION_0
    private var onRotation: (Int) -> Unit = {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = CameraPrefs(this)
        ui.settings = prefs.read()
        ui.flash = ui.settings.flash
        ui.forResult = intent?.action == MediaStore.ACTION_IMAGE_CAPTURE

        // The screen stays portrait, as Lumia's did; the icons and photos follow the phone.
        orientation = object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                val snapped = when (degrees) {
                    in 45..134 -> 90
                    in 135..224 -> 180
                    in 225..314 -> 270
                    else -> 0
                }
                var delta = (-snapped - ui.iconAngle) % 360f
                if (delta > 180) delta -= 360
                if (delta < -180) delta += 360
                if (delta != 0f) ui.iconAngle += delta
                surfaceRotation = when (snapped) {
                    90 -> Surface.ROTATION_270
                    180 -> Surface.ROTATION_180
                    270 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                onRotation(surfaceRotation)
            }
        }

        val images = DeviceCaptureImages(applicationContext)
        setContent {
            CompositionLocalProvider(LocalCaptureImages provides images) {
                CameraApp(ui, prefs, onShutterKey = { shutterKey = it }, onRotationListener = { onRotation = it; it(surfaceRotation) })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (orientation.canDetectOrientation()) orientation.enable()
    }

    override fun onPause() {
        orientation.disable()
        super.onPause()
    }

    // The volume keys (and a camera key, where a phone has one) take photos, like Lumia's camera button.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val shoot = shutterKey
        val key = keyCode == KeyEvent.KEYCODE_CAMERA ||
            (ui.settings.volumeKeys && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN))
        if (key && shoot != null) {
            if (event.repeatCount == 0) shoot()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val key = keyCode == KeyEvent.KEYCODE_CAMERA ||
            (ui.settings.volumeKeys && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN))
        if (key && shutterKey != null) return true
        return super.onKeyUp(keyCode, event)
    }
}

private enum class Showing { Camera, Settings, Roll }

@Composable
private fun CameraApp(ui: CameraUi, prefs: CameraPrefs, onShutterKey: (((() -> Unit)?) -> Unit), onRotationListener: ((Int) -> Unit) -> Unit) {
    val context = LocalContext.current
    val activity = context.findActivity()!!
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    fun allowed(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    var cameraAllowed by remember { mutableStateOf(allowed(Manifest.permission.CAMERA)) }
    var denied by remember { mutableStateOf(false) }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraAllowed = granted
        denied = !granted && !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
    }
    // Back from Android's settings, the camera may be allowed now.
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !cameraAllowed) cameraAllowed = allowed(Manifest.permission.CAMERA)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    if (!cameraAllowed) {
        onShutterKey(null)
        LaunchedEffect(Unit) { askCamera.launch(Manifest.permission.CAMERA) }
        AskCamera(denied) {
            if (denied) {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            } else {
                askCamera.launch(Manifest.permission.CAMERA)
            }
        }
        return
    }

    val controller = remember { CameraController(context, owner, ui) }
    LaunchedEffect(controller) { controller.start() }
    LaunchedEffect(ui.lens, ui.settings.aspect, ui.settings.video) { controller.bind() }
    LaunchedEffect(controller) { onRotationListener { controller.setRotation(it) } }
    LaunchedEffect(Unit) {
        if (!ui.forResult) ui.captures = withContext(Dispatchers.IO) { CameraRoll.load(context) }
    }

    var showing by remember { mutableStateOf(Showing.Camera) }
    var zoomHide by remember { mutableStateOf<Job?>(null) }
    var focusHide by remember { mutableStateOf<Job?>(null) }

    fun saved(capture: Capture) {
        ui.captures = listOf(capture) + ui.captures.filter { it.uri != capture.uri }
    }

    fun shoot() {
        ui.dial = null
        ui.shots++
        if (ui.forResult) {
            val output = IntentCompat.getParcelableExtra(activity.intent, MediaStore.EXTRA_OUTPUT, Uri::class.java)
            controller.takePhotoFor(
                output,
                onDone = { bitmap ->
                    val result = Intent().apply { if (bitmap != null) putExtra("data", bitmap) }
                    activity.setResult(Activity.RESULT_OK, result)
                    activity.finish()
                },
                onFailed = { toast(context, R.string.photo_failed) },
            )
        } else {
            controller.takePhoto(::saved) { toast(context, R.string.photo_save_failed) }
        }
    }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        controller.startRecording(::saved) { toast(context, R.string.video_save_failed) }
    }

    fun toggleVideo() {
        ui.dial = null
        when {
            controller.isRecording -> controller.stopRecording()
            !controller.canRecord -> toast(context, R.string.no_video_here)
            !allowed(Manifest.permission.RECORD_AUDIO) && !prefs.askedMic() -> {
                prefs.setAskedMic()
                askMic.launch(Manifest.permission.RECORD_AUDIO)
            }
            else -> controller.startRecording(::saved) { toast(context, R.string.video_save_failed) }
        }
    }

    onShutterKey(if (showing == Showing.Camera) ({ shoot() }) else null)

    val actions = remember {
        CameraActions(
            shutter = { shoot() },
            toggleVideo = { toggleVideo() },
            switchLens = {
                ui.lens = if (ui.lens == Lens.Back) Lens.Front else Lens.Back
                ui.pro = ui.pro.reset()
                ui.dial = null
            },
            cycleFlash = {
                ui.flash = when (ui.flash) {
                    FlashMode.Auto -> FlashMode.On
                    FlashMode.On -> FlashMode.Off
                    FlashMode.Off -> FlashMode.Auto
                }
                ui.settings = ui.settings.copy(flash = ui.flash)
                prefs.write(ui.settings)
                controller.updateFlash()
            },
            tap = { point ->
                ui.focusPoint = point
                controller.focus(point)
                focusHide?.cancel()
                focusHide = scope.launch { delay(1500); ui.focusPoint = null }
                if (ui.settings.tapToShoot) scope.launch { delay(350); shoot() }
            },
            pinch = { factor ->
                controller.zoomBy(factor)
                ui.zooming = true
                zoomHide?.cancel()
                zoomHide = scope.launch { delay(1000); ui.zooming = false }
            },
            setPro = { pro, index ->
                ui.pro = ui.pro.with(pro, index)
                controller.applyPro()
            },
            resetPro = {
                ui.pro = ui.pro.reset()
                controller.applyPro()
            },
            openRoll = { if (ui.captures.isNotEmpty()) showing = Showing.Roll },
            openSettings = { showing = Showing.Settings },
        )
    }

    // The viewfinder stays put under the other pages, so the camera keeps running behind them.
    CameraScreen(ui, actions) { modifier -> AndroidView({ controller.previewView }, modifier) }
    when (showing) {
        Showing.Camera -> Unit
        Showing.Settings -> CameraSettingsPage(
            values = ui.settings,
            videoQualities = remember { controller.videoQualities() },
            onChange = { ui.settings = it; prefs.write(it) },
            onClose = { showing = Showing.Camera },
        )
        Showing.Roll -> RollViewer(
            captures = ui.captures,
            onClose = { showing = Showing.Camera },
            onShare = { capture ->
                val send = Intent(Intent.ACTION_SEND).setType(if (capture.isVideo) "video/*" else "image/*")
                    .putExtra(Intent.EXTRA_STREAM, capture.uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, null))
            },
            onPlay = { capture -> play(context, capture) },
            onDelete = { capture ->
                // The app's own photo: Android lets it go without asking.
                runCatching { context.contentResolver.delete(capture.uri, null, null) }
                ui.captures = ui.captures.filter { it.uri != capture.uri }
                if (ui.captures.isEmpty()) showing = Showing.Camera
            },
        )
    }
}

private fun play(context: Context, capture: Capture) {
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(capture.uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(view)
    } catch (e: ActivityNotFoundException) {
        toast(context, R.string.no_player)
    }
}

private fun toast(context: Context, @StringRes text: Int) = Toast.makeText(context, context.getString(text), Toast.LENGTH_SHORT).show()
