package tessera.settings

import android.content.Context
import androidx.compose.ui.graphics.Color
import tessera.core.ClockFormat
import tessera.core.TesseraSettings
import tessera.core.ThemeMode

// Owns the shared settings. Every write notifies all Tessera apps watching the provider.
class SettingsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("shared_settings", Context.MODE_PRIVATE)

    fun all(): Map<String, String> =
        prefs.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

    fun setAccent(color: Color) = put(TesseraSettings.KEY_ACCENT, TesseraSettings.encodeAccent(color))

    fun setClockFormat(format: ClockFormat) = put(TesseraSettings.KEY_CLOCK_FORMAT, format.name)

    fun setThemeMode(mode: ThemeMode) = put(TesseraSettings.KEY_THEME, mode.name)

    fun setNavBarVibration(on: Boolean) = put(TesseraSettings.KEY_NAV_BAR_VIBRATION, on.toString())

    fun setLockScreen(on: Boolean) = put(TesseraSettings.KEY_LOCK_SCREEN, on.toString())

    private fun put(key: String, value: String) {
        // commit (not apply) so the value is on disk before other apps re-read it.
        prefs.edit().putString(key, value).commit()
        context.contentResolver.notifyChange(TesseraSettings.CONTENT_URI, null)
    }
}
