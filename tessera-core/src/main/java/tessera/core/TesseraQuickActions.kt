package tessera.core

import androidx.annotation.DrawableRes

/** One quick action the action center can hold. [id] is what settings store. */
data class QuickActionInfo(val id: String, val label: String, @DrawableRes val icon: Int)

/**
 * Every quick action Tessera offers, named as in Windows Phone's action center. The user picks
 * which ones fill the action center's slots, and in what order, in Tessera Settings.
 * (Icons are placeholders from [TesseraIcons] for now.)
 */
object TesseraQuickActions {
    const val PER_ROW = 4

    /** Rows shown when the action center is expanded; the first row shows when it's collapsed. */
    val rowChoices = listOf(3, 4)
    const val DEFAULT_ROWS = 3

    val all: List<QuickActionInfo> = listOf(
        QuickActionInfo("wifi", "Wi-Fi", TesseraIcons.Browser),
        QuickActionInfo("bluetooth", "Bluetooth", TesseraIcons.Share),
        QuickActionInfo("airplane", "airplane mode", TesseraIcons.Star),
        QuickActionInfo("brightness", "brightness", TesseraIcons.Brightness),
        QuickActionInfo("location", "location", TesseraIcons.Pin),
        QuickActionInfo("rotation", "rotation lock", TesseraIcons.Refresh),
        QuickActionInfo("flashlight", "flashlight", TesseraIcons.Search),
        QuickActionInfo("battery_saver", "battery saver", TesseraIcons.Settings),
        QuickActionInfo("quiet_hours", "quiet hours", TesseraIcons.Notification),
        QuickActionInfo("mobile_data", "mobile data", TesseraIcons.Browser),
        QuickActionInfo("hotspot", "mobile hotspot", TesseraIcons.Share),
        QuickActionInfo("nfc", "NFC", TesseraIcons.Share),
        QuickActionInfo("cast", "project", TesseraIcons.Video),
        QuickActionInfo("vpn", "VPN", TesseraIcons.Lock),
        QuickActionInfo("camera", "camera", TesseraIcons.Camera),
        QuickActionInfo("all_settings", "all settings", TesseraIcons.Settings),
    )

    private val byId = all.associateBy { it.id }

    fun info(id: String): QuickActionInfo? = byId[id]

    /** The slots for [rows] rows: the stored order, topped up with unused actions, never repeating one. */
    fun slots(stored: List<String>, rows: Int): List<String> {
        val count = rows * PER_ROW
        val known = stored.filter { it in byId }.distinct()
        return (known + all.map { it.id }.filterNot { it in known }).take(count)
    }
}
