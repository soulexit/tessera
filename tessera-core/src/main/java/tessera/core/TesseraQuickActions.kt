package tessera.core

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/** One quick action the action center can hold. [id] is what settings store. */
data class QuickActionInfo(val id: String, @StringRes val label: Int, @DrawableRes val icon: Int)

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
        QuickActionInfo("wifi", R.string.tessera_qa_wifi, TesseraIcons.Browser),
        QuickActionInfo("bluetooth", R.string.tessera_qa_bluetooth, TesseraIcons.Share),
        QuickActionInfo("airplane", R.string.tessera_qa_airplane, TesseraIcons.Star),
        QuickActionInfo("brightness", R.string.tessera_qa_brightness, TesseraIcons.Brightness),
        QuickActionInfo("location", R.string.tessera_qa_location, TesseraIcons.Pin),
        QuickActionInfo("rotation", R.string.tessera_qa_rotation, TesseraIcons.Refresh),
        QuickActionInfo("flashlight", R.string.tessera_qa_flashlight, TesseraIcons.Search),
        QuickActionInfo("battery_saver", R.string.tessera_qa_battery_saver, TesseraIcons.Settings),
        QuickActionInfo("quiet_hours", R.string.tessera_qa_quiet_hours, TesseraIcons.Notification),
        QuickActionInfo("mobile_data", R.string.tessera_qa_mobile_data, TesseraIcons.Browser),
        QuickActionInfo("hotspot", R.string.tessera_qa_hotspot, TesseraIcons.Share),
        QuickActionInfo("nfc", R.string.tessera_qa_nfc, TesseraIcons.Share),
        QuickActionInfo("cast", R.string.tessera_qa_cast, TesseraIcons.Video),
        QuickActionInfo("vpn", R.string.tessera_qa_vpn, TesseraIcons.Lock),
        QuickActionInfo("camera", R.string.tessera_qa_camera, TesseraIcons.Camera),
        QuickActionInfo("all_settings", R.string.tessera_qa_all_settings, TesseraIcons.Settings),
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
