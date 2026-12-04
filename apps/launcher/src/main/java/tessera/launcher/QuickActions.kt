package tessera.launcher

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import tessera.core.QuickToggle
import tessera.core.TesseraIcons

/**
 * The action center's quick actions, read from the phone and acted on. Without root, Android only
 * lets apps switch brightness, rotation and the flashlight directly; the rest open Android's own
 * panel or settings page for that switch.
 */
class QuickActions(private val context: Context) {
    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val torchCamera: String? = runCatching {
        cameraManager?.cameraIdList?.firstOrNull {
            cameraManager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()
    private var torchOn = false

    init {
        // The torch can be switched elsewhere too; follow it.
        runCatching {
            cameraManager?.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == torchCamera) torchOn = enabled
                }
            }, Handler(Looper.getMainLooper()))
        }
    }

    /** The toggles as the phone has them now, in the action center's order. */
    fun read(): List<QuickToggle> = listOf(
        QuickToggle("Wi-Fi", wifiOn(), TesseraIcons.Browser, id = WIFI),
        QuickToggle("Bluetooth", bluetoothOn(), TesseraIcons.Share, id = BLUETOOTH),
        QuickToggle("Airplane", airplaneOn(), TesseraIcons.Star, id = AIRPLANE),
        QuickToggle(Brightness.current(context).label, true, TesseraIcons.Brightness, id = BRIGHTNESS),
        QuickToggle("Location", locationOn(), TesseraIcons.Pin, id = LOCATION),
        QuickToggle("Rotation", rotationOn(), TesseraIcons.Refresh, id = ROTATION),
        QuickToggle("Flashlight", torchOn, TesseraIcons.Search, id = FLASHLIGHT),
        QuickToggle("Battery", batterySaverOn(), TesseraIcons.Settings, id = BATTERY_SAVER),
    )

    /** Acts on a tapped toggle. Returns true if it opened another screen (so the panel should close). */
    fun click(id: String): Boolean = when (id) {
        WIFI -> open(Intent(Settings.Panel.ACTION_WIFI))
        BLUETOOTH -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        AIRPLANE -> open(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
        LOCATION -> open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        BATTERY_SAVER -> open(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        BRIGHTNESS -> if (Brightness.canChange(context)) {
            Brightness.set(context, Brightness.current(context).next)
            false
        } else {
            toast("Allow Tessera to change brightness")
            Brightness.requestAccess(context)
            true
        }
        ROTATION -> if (Settings.System.canWrite(context)) {
            Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (rotationOn()) 0 else 1)
            false
        } else {
            toast("Allow Tessera to change rotation")
            Brightness.requestAccess(context)
            true
        }
        FLASHLIGHT -> {
            val camera = torchCamera
            if (camera == null) {
                toast("No flashlight")
            } else {
                runCatching { cameraManager?.setTorchMode(camera, !torchOn) }
                    .onSuccess { torchOn = !torchOn }
                    .onFailure { toast("Flashlight unavailable") }
            }
            false
        }
        else -> false
    }

    private fun open(intent: Intent): Boolean {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        return true
    }

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    private fun wifiOn() = runCatching { context.getSystemService(WifiManager::class.java)?.isWifiEnabled == true }.getOrDefault(false)

    private fun bluetoothOn() =
        runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)

    private fun airplaneOn() = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1

    private fun locationOn() =
        runCatching { context.getSystemService(LocationManager::class.java)?.isLocationEnabled == true }.getOrDefault(false)

    private fun rotationOn() = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1

    private fun batterySaverOn() = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

    private companion object {
        const val WIFI = "wifi"
        const val BLUETOOTH = "bluetooth"
        const val AIRPLANE = "airplane"
        const val BRIGHTNESS = "brightness"
        const val LOCATION = "location"
        const val ROTATION = "rotation"
        const val FLASHLIGHT = "flashlight"
        const val BATTERY_SAVER = "battery_saver"
    }
}
