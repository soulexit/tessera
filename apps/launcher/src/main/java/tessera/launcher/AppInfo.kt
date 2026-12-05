package tessera.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.drawable.Drawable
import tessera.core.TesseraLanguage
import tessera.core.TesseraSettings

data class AppInfo(
    val label: String,
    val packageName: String,
    val icon: Drawable,
)

fun getInstalledApps(context: Context): List<AppInfo> {
    val pm = context.packageManager
    val settings = TesseraSettings.lastKnown(context)
    val locale = TesseraLanguage.locale(settings.language, settings.region)
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        .mapNotNull { resolveInfo ->
            val appInfo = resolveInfo.activityInfo.applicationInfo ?: return@mapNotNull null
            AppInfo(
                label = locale?.let { tesseraLabel(pm, resolveInfo, it) } ?: resolveInfo.loadLabel(pm).toString(),
                packageName = appInfo.packageName,
                icon = resolveInfo.loadIcon(pm),
            )
        }
        .sortedBy { it.label.lowercase() }
        .distinctBy { it.packageName }
}

/**
 * A Tessera app's name in Tessera's own language (Settings > language+region), which Android
 * doesn't know about: it gives every app's name in the phone's language.
 */
private fun tesseraLabel(pm: PackageManager, info: ResolveInfo, locale: java.util.Locale): String? {
    val app = info.activityInfo.applicationInfo
    if (!app.packageName.startsWith("tessera.")) return null
    val id = info.activityInfo.labelRes.takeIf { it != 0 } ?: app.labelRes.takeIf { it != 0 } ?: return null
    return runCatching {
        val res = pm.getResourcesForApplication(app)
        val config = Configuration(res.configuration).apply { setLocale(locale) }
        @Suppress("DEPRECATION") // createConfigurationContext needs a context for the other package.
        Resources(res.assets, res.displayMetrics, config).getString(id)
    }.getOrNull()
}
