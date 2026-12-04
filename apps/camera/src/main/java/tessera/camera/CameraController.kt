package tessera.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.ui.geometry.Offset
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * The phone's camera through CameraX: a viewfinder, photos and videos saved to DCIM/Camera, and
 * Lumia's pro controls through Camera2. Never plays a sound.
 */
class CameraController(private val context: Context, private val owner: LifecycleOwner, private val ui: CameraUi) {
    val previewView = PreviewView(context).apply {
        // A TextureView, so Compose can draw over and animate it.
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }

    private val main = ContextCompat.getMainExecutor(context)
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var rotation = android.view.Surface.ROTATION_0

    // What auto exposure chose last, the starting point when only ISO or only shutter is set.
    @Volatile private var autoIso = 200
    @Volatile private var autoExposureNs = 16_666_666L

    fun start() {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            provider = runCatching { future.get() }.getOrNull()
            bind()
        }, main)
    }

    /** Binds the camera again: after a lens, aspect ratio or video quality change. */
    @OptIn(ExperimentalCamera2Interop::class)
    fun bind() {
        val provider = provider ?: return
        val selector = if (ui.lens == Lens.Front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val aspect = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                if (ui.settings.aspect == AspectRatio.SixteenNine) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
                else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY,
            )
        val previewBuilder = Preview.Builder().setResolutionSelector(aspect.build())
        Camera2Interop.Extender(previewBuilder).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                if (request.get(CaptureRequest.CONTROL_AE_MODE) == CaptureRequest.CONTROL_AE_MODE_OFF) return
                result.get(TotalCaptureResult.SENSOR_SENSITIVITY)?.let { autoIso = it }
                result.get(TotalCaptureResult.SENSOR_EXPOSURE_TIME)?.let { autoExposureNs = it }
            }
        })
        val preview = previewBuilder.build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val photo = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setResolutionSelector(aspect.setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY).build())
            .setFlashMode(flashMode())
            .setTargetRotation(rotation)
            .build()
        val video = VideoCapture.withOutput(
            Recorder.Builder()
                .setQualitySelector(QualitySelector.from(quality(ui.settings.video), FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
                .build(),
        ).also { it.targetRotation = rotation }

        provider.unbindAll()
        // Some phones can't stream photo and video at once; photos come first then.
        val bound = tryBind(provider, selector, preview, photo, video)?.also { videoCapture = video }
            ?: tryBind(provider, selector, preview, photo)?.also { videoCapture = null }
        camera = bound
        imageCapture = photo
        if (bound == null) return

        val info = Camera2CameraInfo.from(bound.cameraInfo)
        val capabilities = info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val ev = bound.cameraInfo.exposureState
        ui.caps = CameraCaps(
            manualSensor = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in capabilities,
            iso = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.let { it.lower..it.upper },
            exposureNs = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let { it.lower..it.upper },
            minFocusDiopters = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f,
            ev = if (ev.isExposureCompensationSupported) ev.exposureCompensationRange.lower..ev.exposureCompensationRange.upper else 0..0,
            evStep = ev.exposureCompensationStep.toDouble().takeIf { it > 0 } ?: (1.0 / 3),
            awbModes = info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)?.toSet() ?: setOf(CameraCaps.AWB_AUTO),
            hasFlash = bound.cameraInfo.hasFlashUnit(),
            hasFront = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) && provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA),
            maxZoom = bound.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f,
        )
        bound.cameraInfo.zoomState.observe(owner) { ui.zoom = it.zoomRatio }
        applyPro()
    }

    private fun tryBind(provider: ProcessCameraProvider, selector: CameraSelector, vararg cases: UseCase): Camera? =
        try {
            provider.bindToLifecycle(owner, selector, *cases)
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't bind ${cases.size} use cases", e)
            provider.unbindAll()
            null
        }

    /** Video qualities this camera records. */
    fun videoQualities(): List<VideoQuality> {
        val info = camera?.cameraInfo ?: return VideoQuality.entries
        val supported = runCatching { QualitySelector.getSupportedQualities(info) }.getOrDefault(emptyList())
        return VideoQuality.entries.filter { quality(it) in supported }.ifEmpty { VideoQuality.entries }
    }

    private fun quality(q: VideoQuality): Quality = when (q) {
        VideoQuality.Uhd -> Quality.UHD
        VideoQuality.Fhd -> Quality.FHD
        VideoQuality.Hd -> Quality.HD
        VideoQuality.Sd -> Quality.SD
    }

    private fun flashMode() = when (ui.flash) {
        FlashMode.Auto -> ImageCapture.FLASH_MODE_AUTO
        FlashMode.On -> ImageCapture.FLASH_MODE_ON
        FlashMode.Off -> ImageCapture.FLASH_MODE_OFF
    }

    fun updateFlash() {
        imageCapture?.flashMode = flashMode()
        if (recording != null) camera?.cameraControl?.enableTorch(ui.flash == FlashMode.On)
    }

    /** Follows the phone's turn, so photos come out the right way up. */
    fun setRotation(surfaceRotation: Int) {
        if (surfaceRotation == rotation) return
        rotation = surfaceRotation
        imageCapture?.targetRotation = surfaceRotation
        // A recording keeps the way up it started with.
        if (recording == null) videoCapture?.targetRotation = surfaceRotation
    }

    /** Sends the pro dials to the camera: Camera2 options for most, CameraX's own for exposure. */
    @OptIn(ExperimentalCamera2Interop::class)
    fun applyPro() {
        val camera = camera ?: return
        val caps = ui.caps
        val pro = ui.pro
        val options = CaptureRequestOptions.Builder()
        pro.step(Pro.WhiteBalance, caps).value?.let {
            options.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, it.toInt())
        }
        pro.step(Pro.Focus, caps).value?.let {
            options.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            options.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, it.toFloat())
        }
        val iso = pro.step(Pro.Iso, caps).value
        val shutter = pro.step(Pro.Shutter, caps).value
        if (caps.manualSensor && (iso != null || shutter != null)) {
            val exposure = shutter?.toLong() ?: autoExposureNs
            options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            options.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso?.toInt() ?: autoIso)
            options.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exposure)
            options.setCaptureRequestOption(CaptureRequest.SENSOR_FRAME_DURATION, max(exposure, 33_333_333L))
        }
        Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(options.build())
        pro.step(Pro.Exposure, caps).value?.let { camera.cameraControl.setExposureCompensationIndex(it.toInt()) }
    }

    /** Focuses and meters where the viewfinder was tapped (unless focus is set by hand). */
    fun focus(point: Offset) {
        val camera = camera ?: return
        if (ui.pro.step(Pro.Focus, ui.caps).value != null) return
        val spot = previewView.meteringPointFactory.createPoint(point.x, point.y)
        val action = FocusMeteringAction.Builder(spot).setAutoCancelDuration(4, TimeUnit.SECONDS).build()
        camera.cameraControl.startFocusAndMetering(action)
    }

    fun zoomBy(factor: Float) {
        val camera = camera ?: return
        val state = camera.cameraInfo.zoomState.value ?: return
        camera.cameraControl.setZoomRatio((state.zoomRatio * factor).coerceIn(state.minZoomRatio, state.maxZoomRatio))
    }

    /** Takes a photo into DCIM/Camera, named as Lumias named theirs. */
    fun takePhoto(onSaved: (Capture) -> Unit, onFailed: () -> Unit) {
        val capture = imageCapture ?: return onFailed()
        val name = fileName()
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "DCIM/Camera")
        }
        val options = ImageCapture.OutputFileOptions.Builder(context.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values).build()
        capture.takePicture(options, main, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                val uri = output.savedUri ?: return onFailed()
                onSaved(Capture(uri, isVideo = false, takenMs = System.currentTimeMillis(), name = "$name.jpg"))
            }

            override fun onError(exception: ImageCaptureException) {
                Log.w(TAG, "Photo failed", exception)
                onFailed()
            }
        })
    }

    /** For another app: into the [output] it gave, or else a small picture it gets back. */
    fun takePhotoFor(output: Uri?, onDone: (Bitmap?) -> Unit, onFailed: () -> Unit) {
        val capture = imageCapture ?: return onFailed()
        if (output != null) {
            val stream: OutputStream = runCatching { context.contentResolver.openOutputStream(output) }.getOrNull() ?: return onFailed()
            val options = ImageCapture.OutputFileOptions.Builder(stream).build()
            capture.takePicture(options, main, object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) { stream.close(); onDone(null) }
                override fun onError(exception: ImageCaptureException) { stream.close(); onFailed() }
            })
        } else {
            capture.takePicture(main, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = runCatching { small(image) }.getOrNull()
                    image.close()
                    if (bitmap != null) onDone(bitmap) else onFailed()
                }

                override fun onError(exception: ImageCaptureException) = onFailed()
            })
        }
    }

    private fun small(image: ImageProxy): Bitmap {
        val full = image.toBitmap()
        val scale = 640f / max(full.width, full.height)
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(image.imageInfo.rotationDegrees.toFloat())
        }
        return Bitmap.createBitmap(full, 0, 0, full.width, full.height, matrix, true)
    }

    val canRecord: Boolean get() = videoCapture != null
    val isRecording: Boolean get() = recording != null

    /** Starts a video into DCIM/Camera; sound too when the microphone is allowed. */
    @SuppressLint("MissingPermission") // Checked just below.
    fun startRecording(onSaved: (Capture) -> Unit, onFailed: () -> Unit) {
        val video = videoCapture ?: return onFailed()
        val name = fileName()
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "DCIM/Camera")
        }
        val output = MediaStoreOutputOptions.Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values)
            .build()
        var pending = video.output.prepareRecording(context, output)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            pending = pending.withAudioEnabled()
        }
        if (ui.flash == FlashMode.On) camera?.cameraControl?.enableTorch(true)
        ui.recordedMs = 0
        recording = pending.start(main) { event ->
            when (event) {
                is VideoRecordEvent.Status -> ui.recordedMs = TimeUnit.NANOSECONDS.toMillis(event.recordingStats.recordedDurationNanos)
                is VideoRecordEvent.Finalize -> {
                    recording = null
                    ui.recording = false
                    camera?.cameraControl?.enableTorch(false)
                    val uri = event.outputResults.outputUri
                    if (event.hasError() && event.error != VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE || uri == Uri.EMPTY) {
                        Log.w(TAG, "Video failed: ${event.error}", event.cause)
                        onFailed()
                    } else {
                        onSaved(Capture(uri, isVideo = true, takenMs = System.currentTimeMillis(), name = "$name.mp4"))
                    }
                }
                else -> Unit
            }
        }
        ui.recording = true
    }

    fun stopRecording() {
        recording?.stop()
    }

    private fun fileName() = "WP_" + SimpleDateFormat("yyyyMMdd_HH_mm_ss", Locale.ROOT).format(Date())

    private companion object {
        const val TAG = "TesseraCamera"
    }
}
