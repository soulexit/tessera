package tessera.launcher

import android.content.Context

class PinnedTileStore(context: Context) {
    private val prefs = context.getSharedPreferences("pinned_tiles", Context.MODE_PRIVATE)

    fun getPinnedPackages(): List<String> {
        val joined = prefs.getString("packages", "") ?: ""
        if (joined.isEmpty()) return emptyList()
        return joined.split(",")
    }

    fun pin(packageName: String) {
        val current = getPinnedPackages().toMutableList()
        if (packageName !in current) {
            current.add(packageName)
            prefs.edit().putString("packages", current.joinToString(",")).apply()
        }
    }

    fun unpin(packageName: String) {
        val current = getPinnedPackages().toMutableList()
        current.remove(packageName)
        prefs.edit().putString("packages", current.joinToString(",")).apply()
    }

    fun isPinned(packageName: String): Boolean = packageName in getPinnedPackages()

    fun hasInitialized(): Boolean = prefs.getBoolean("initialized", false)

    fun markInitialized() = prefs.edit().putBoolean("initialized", true).apply()
}
