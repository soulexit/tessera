package tessera.launcher

import tessera.core.TesseraLanguage
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.provider.MediaStore
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import tessera.core.QuickToggle
import tessera.core.TesseraQuickActions

/**
 * The action center's quick actions, read from the phone and acted on. Without root, Android only
 * lets apps switch brightness, rotation, the flashlight and quiet hours directly; the rest open
 * Android's own panel or settings page for that switch.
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

    /** The toggles for [ids] (the action center's slots), as the phone has them now. */
    fun read(ids: List<String>): List<QuickToggle> = ids.mapNotNull { id ->
        val info = TesseraQuickActions.info(id) ?: return@mapNotNull null
        val label = TesseraLanguage.wrap(context).getString(if (id == BRIGHTNESS) Brightness.current(context).label else info.label)
        QuickToggle(label, isOn(id), info.icon, id = id)
    }

    private fun isOn(id: String): Boolean = when (id) {
        WIFI -> wifiOn()
        BLUETOOTH -> bluetoothOn()
        AIRPLANE -> airplaneOn()
        BRIGHTNESS -> true
        LOCATION -> locationOn()
        ROTATION -> !rotationOn() // "rotation lock" is on when auto-rotate is off
        FLASHLIGHT -> torchOn
        BATTERY_SAVER -> batterySaverOn()
        QUIET_HOURS -> NotificationStore.quietHoursOn()
        NFC -> runCatching { NfcAdapter.getDefaultAdapter(context)?.isEnabled == true }.getOrDefault(false)
        else -> false
    }

    /** Acts on a tapped toggle. Returns true if it opened another screen (so the panel should close). */
    fun click(id: String): Boolean = when (id) {
        WIFI -> open(Intent(Settings.Panel.ACTION_WIFI))
        BLUETOOTH -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        AIRPLANE -> open(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
        LOCATION -> open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        BATTERY_SAVER -> open(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        MOBILE_DATA -> open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
        HOTSPOT -> open(Intent(Settings.ACTION_WIRELESS_SETTINGS))
        NFC -> open(Intent(Settings.Panel.ACTION_NFC))
        CAST -> open(Intent(Settings.ACTION_CAST_SETTINGS))
        VPN -> open(Intent(Settings.ACTION_VPN_SETTINGS))
        CAMERA -> open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        ALL_SETTINGS -> open(Intent(Settings.ACTION_SETTINGS))
        QUIET_HOURS -> if (NotificationStore.setQuietHours(!NotificationStore.quietHoursOn())) {
            false
        } else {
            toast(context.tr(R.string.allow_notifications))
            open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        BRIGHTNESS -> if (Brightness.canChange(context)) {
            Brightness.set(context, Brightness.current(context).next)
            false
        } else {
            toast(context.tr(R.string.allow_brightness))
            Brightness.requestAccess(context)
            true
        }
        ROTATION -> if (Settings.System.canWrite(context)) {
            Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (rotationOn()) 0 else 1)
            false
        } else {
            toast(context.tr(R.string.allow_rotation))
            Brightness.requestAccess(context)
            true
        }
        FLASHLIGHT -> {
            val camera = torchCamera
            if (camera == null) {
                toast(context.tr(R.string.no_flashlight))
            } else {
                runCatching { cameraManager?.setTorchMode(camera, !torchOn) }
                    .onSuccess { torchOn = !torchOn }
                    .onFailure { toast(context.tr(R.string.flashlight_unavailable)) }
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

    // Ids from TesseraQuickActions.
    private companion object {
        const val WIFI = "wifi"
        const val BLUETOOTH = "bluetooth"
        const val AIRPLANE = "airplane"
        const val BRIGHTNESS = "brightness"
        const val LOCATION = "location"
        const val ROTATION = "rotation"
        const val FLASHLIGHT = "flashlight"
        const val BATTERY_SAVER = "battery_saver"
        const val QUIET_HOURS = "quiet_hours"
        const val MOBILE_DATA = "mobile_data"
        const val HOTSPOT = "hotspot"
        const val NFC = "nfc"
        const val CAST = "cast"
        const val VPN = "vpn"
        const val CAMERA = "camera"
        const val ALL_SETTINGS = "all_settings"
    }
}
