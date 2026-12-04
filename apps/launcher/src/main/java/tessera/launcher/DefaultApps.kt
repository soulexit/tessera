package tessera.launcher

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Settings

/**
 * The phone's own apps for the built-in tiles (camera, gallery, music, maps, store, settings),
 * found by what they do rather than by name, so the tiles work on any Android phone.
 */
object DefaultApps {
    fun camera(context: Context) = resolve(context, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
    fun gallery(context: Context) = resolve(context, category(Intent.CATEGORY_APP_GALLERY))
    fun music(context: Context) = resolve(context, category(Intent.CATEGORY_APP_MUSIC))
    fun maps(context: Context) = resolve(context, category(Intent.CATEGORY_APP_MAPS))
    fun store(context: Context) = resolve(context, category(Intent.CATEGORY_APP_MARKET))
    fun settings(context: Context) = resolve(context, Intent(Settings.ACTION_SETTINGS))

    private fun category(category: String) = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category)

    // The app Android would open; null if none, or if it would ask the user to choose ("android").
    private fun resolve(context: Context, intent: Intent): String? =
        runCatching { context.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName }
            .getOrNull()
            ?.takeIf { it != "android" }
}
