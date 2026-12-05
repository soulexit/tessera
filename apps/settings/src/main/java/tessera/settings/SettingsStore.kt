package tessera.settings

import android.content.Context
import androidx.compose.ui.graphics.Color
import tessera.core.BatteryStyle
import tessera.core.ClockFormat
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.media.ExifInterface
import tessera.core.LockBackground
import tessera.core.StartBackground
import tessera.core.TesseraBackgrounds
import tessera.core.TesseraSettings
import java.io.File
import tessera.core.ThemeMode
import tessera.core.ViewSize
import tessera.core.Language

// Owns the shared settings. Every write notifies all Tessera apps watching the provider.
class SettingsStore(private val context: Context) {
    companion object {
        fun backgroundFile(context: Context, which: String) = File(File(context.filesDir, "backgrounds"), "$which.jpg")
    }

    private val prefs = context.getSharedPreferences("shared_settings", Context.MODE_PRIVATE)

    fun all(): Map<String, String> =
        prefs.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

    fun setAccent(color: Color) = put(TesseraSettings.KEY_ACCENT, TesseraSettings.encodeAccent(color))

    fun setClockFormat(format: ClockFormat) = put(TesseraSettings.KEY_CLOCK_FORMAT, format.name)

    fun setThemeMode(mode: ThemeMode) = put(TesseraSettings.KEY_THEME, mode.name)

    fun setNavBar(on: Boolean) = put(TesseraSettings.KEY_NAV_BAR, on.toString())

    fun setAlarmSound(uri: String?) = put(TesseraSettings.KEY_ALARM_SOUND, uri.orEmpty())

    fun setAppGlyphs(on: Boolean) = put(TesseraSettings.KEY_APP_GLYPHS, on.toString())

    fun setVolumeBar(on: Boolean) = put(TesseraSettings.KEY_VOLUME_BAR, on.toString())

    fun setBatteryStyle(style: BatteryStyle) = put(TesseraSettings.KEY_BATTERY_STYLE, style.name)

    fun setLanguage(language: Language) = put(TesseraSettings.KEY_LANGUAGE, language.name)

    fun setRegion(region: String?) = put(TesseraSettings.KEY_REGION, region.orEmpty())

    fun setViewSize(size: ViewSize) = put(TesseraSettings.KEY_VIEW_SIZE, size.name)

    fun setNavBarVibration(on: Boolean) = put(TesseraSettings.KEY_NAV_BAR_VIBRATION, on.toString())

    fun setLockScreen(on: Boolean) = put(TesseraSettings.KEY_LOCK_SCREEN, on.toString())

    fun setDarkenStartPhoto(on: Boolean) = put(TesseraSettings.KEY_DARKEN_START_PHOTO, on.toString())

    fun setDarkenLockPhoto(on: Boolean) = put(TesseraSettings.KEY_DARKEN_LOCK_PHOTO, on.toString())

    fun setWhatsAppPhotos(on: Boolean) = put(TesseraSettings.KEY_WHATSAPP_PHOTOS, on.toString())

    /** A change from another Tessera app, through the provider; only [TesseraSettings.WRITABLE_KEYS]. */
    fun setFromApp(key: String, value: String): Boolean {
        if (key !in TesseraSettings.WRITABLE_KEYS) return false
        put(key, value)
        return true
    }

    fun setPinAutoUnlock(on: Boolean) = put(TesseraSettings.KEY_PIN_AUTO_UNLOCK, on.toString())

    fun setQuickActions(ids: List<String>) = put(TesseraSettings.KEY_QUICK_ACTIONS, ids.joinToString(","))

    fun setQuickActionRows(rows: Int) = put(TesseraSettings.KEY_QUICK_ACTION_ROWS, rows.toString())

    fun setStartBackground(background: StartBackground) = put(TesseraSettings.KEY_START_BACKGROUND, background.name)

    fun setLockBackground(background: LockBackground) = put(TesseraSettings.KEY_LOCK_BACKGROUND, background.name)

    /**
     * Copies the chosen photo for [which] (start or lock), scaled down to screen size, and tells the
     * other apps. Slow: call it off the main thread. False if the photo couldn't be read.
     */
    fun saveBackground(which: String, photo: Uri): Boolean {
        val screen = context.resources.displayMetrics
        val longest = maxOf(screen.widthPixels, screen.heightPixels)
        val bitmap = decodeScaled(photo, longest) ?: return false
        val file = backgroundFile(context, which)
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val key = if (which == TesseraBackgrounds.START) TesseraSettings.KEY_START_PHOTO_VERSION else TesseraSettings.KEY_LOCK_PHOTO_VERSION
        put(key, System.currentTimeMillis().toString())
        return true
    }

    /** Uses the chosen start photo on the lock screen too. Slow: call off the main thread. */
    fun useStartPhotoForLock(): Boolean {
        val start = backgroundFile(context, TesseraBackgrounds.START)
        if (!start.exists()) return false
        start.copyTo(backgroundFile(context, TesseraBackgrounds.LOCK), overwrite = true)
        put(TesseraSettings.KEY_LOCK_PHOTO_VERSION, System.currentTimeMillis().toString())
        setLockBackground(LockBackground.Photo)
        return true
    }

    // Decodes at most twice the needed size, then scales to fit [longest] on the long side, keeping orientation.
    private fun decodeScaled(photo: Uri, longest: Int): Bitmap? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(photo)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= longest) sample *= 2
        val decoded = resolver.openInputStream(photo)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rotation = resolver.openInputStream(photo)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0
        val ratio = longest.toFloat() / maxOf(decoded.width, decoded.height)
        val matrix = Matrix().apply {
            if (ratio < 1f) postScale(ratio, ratio)
            postRotate(rotation.toFloat())
        }
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }.getOrNull()

    private fun put(key: String, value: String) {
        // commit (not apply) so the value is on disk before other apps re-read it.
        prefs.edit().putString(key, value).commit()
        context.contentResolver.notifyChange(TesseraSettings.CONTENT_URI, null)
    }
}
