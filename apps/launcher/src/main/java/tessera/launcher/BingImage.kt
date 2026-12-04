package tessera.launcher

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.time.LocalDate
import javax.net.ssl.HttpsURLConnection

/**
 * Bing's image of the day for the lock screen, as Windows Phone offered. Only used when the user
 * picks it; downloaded at most once a day and kept in the app's own files. The request carries no
 * language or location (Bing picks the image by itself).
 */
object BingImage {
    private const val ARCHIVE = "https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=1"
    private const val TIMEOUT_MS = 10_000

    /** Today's image, downloading it if needed; yesterday's (or null) if that fails. Blocking: call off the main thread. */
    fun today(context: Context): File? {
        val file = File(context.filesDir, "bing.jpg")
        val prefs = context.getSharedPreferences("bing", Context.MODE_PRIVATE)
        val today = LocalDate.now().toString()
        if (file.exists() && prefs.getString("day", null) == today) return file
        runCatching {
            val info = JSONObject(fetch(ARCHIVE).decodeToString()).getJSONArray("images").getJSONObject(0)
            // Portrait at phone size; "url" would be the desktop landscape version.
            val image = fetch("https://www.bing.com${info.getString("urlbase")}_1080x1920.jpg")
            val partial = File(context.filesDir, "bing.jpg.part")
            partial.writeBytes(image)
            partial.renameTo(file)
            prefs.edit().putString("day", today).apply()
        }
        return file.takeIf { it.exists() }
    }

    private fun fetch(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpsURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        return try {
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }
}
