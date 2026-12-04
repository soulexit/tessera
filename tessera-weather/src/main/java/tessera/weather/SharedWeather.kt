package tessera.weather

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import org.json.JSONObject

/**
 * The Weather app's forecast for other Tessera apps (the launcher's live tile and lock screen),
 * through its provider. Reading needs [PERMISSION], a signature permission the Weather app
 * declares. Blocking: call off the main thread.
 */
object SharedWeather {
    const val PACKAGE = "tessera.weather"
    const val AUTHORITY = "tessera.weather.forecast"
    const val PERMISSION = "tessera.permission.READ_WEATHER"
    const val COLUMN_JSON = "json"
    const val METHOD_REFRESH = "refresh"

    val uri: Uri = Uri.parse("content://$AUTHORITY/current")

    fun isInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    fun canRead(context: Context): Boolean =
        context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** The forecast for the place the Weather app shows first, or null if there's none yet. */
    fun read(context: Context): Forecast? = runCatching {
        context.contentResolver.query(uri, arrayOf(COLUMN_JSON), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.let { Forecast.fromJson(JSONObject(it)) } else null
        }
    }.getOrNull()

    /** Asks the Weather app to fetch a new forecast if its last one is old; [read] again later. */
    fun requestRefresh(context: Context) {
        runCatching { context.contentResolver.call(uri, METHOD_REFRESH, null, null) }
    }
}
