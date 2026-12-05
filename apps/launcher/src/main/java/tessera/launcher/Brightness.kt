package tessera.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlin.math.abs
import kotlin.math.ln

/**
 * The brightness quick action's steps, tapped through in this order. [value] is the system's
 * 0–255 setting, which is linear in light output, so the steps grow quickly to look even.
 */
enum class BrightnessLevel(@androidx.annotation.StringRes val label: Int, val value: Int?) {
    Dim(R.string.brightness_dim, 1),
    Low(R.string.brightness_low, 8),
    Mid(R.string.brightness_mid, 30),
    High(R.string.brightness_high, 100),
    Max(R.string.brightness_max, 255),
    Auto(R.string.brightness_auto, null),
    ;

    val next: BrightnessLevel get() = entries[(ordinal + 1) % entries.size]
}

/** Reads and sets screen brightness through system settings (needs "modify system settings" access, no root). */
object Brightness {
    fun current(context: Context): BrightnessLevel {
        val resolver = context.contentResolver
        val mode = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) return BrightnessLevel.Auto
        val value = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128).coerceAtLeast(1)
        // Nearest step by ratio, matching how the steps are spaced.
        return BrightnessLevel.entries.filter { it.value != null }
            .minBy { abs(ln(value.toDouble()) - ln(it.value!!.toDouble())) }
    }

    fun canChange(context: Context): Boolean = Settings.System.canWrite(context)

    fun set(context: Context, level: BrightnessLevel) {
        val resolver = context.contentResolver
        if (level.value == null) {
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
        } else {
            // Manual first, or the system keeps adjusting on its own.
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, level.value)
        }
    }

    /** Opens the system page where the user allows Tessera to change brightness. */
    fun requestAccess(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
