package tessera.launcher

import android.content.Context

/** Apps opened from Tessera (tiles or the app list), most recent first. */
class RecentAppsStore(context: Context) {
    private val prefs = context.getSharedPreferences("recent_apps", Context.MODE_PRIVATE)

    fun recent(): List<String> =
        prefs.getString(KEY, null)?.split(',')?.filter { it.isNotEmpty() }.orEmpty()

    fun opened(packageName: String) {
        val updated = (listOf(packageName) + recent().filter { it != packageName }).take(KEPT)
        prefs.edit().putString(KEY, updated.joinToString(",")).apply()
    }

    private companion object {
        const val KEY = "packages"
        // More than are shown, so uninstalled apps can drop out without emptying the list.
        const val KEPT = 10
    }
}
