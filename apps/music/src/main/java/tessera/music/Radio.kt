package tessera.music

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/** An internet radio station, from Radio Browser's open directory. */
data class Station(
    val uuid: String,
    val name: String,
    val url: String,
    val favicon: String = "",
    val tags: String = "",
    val country: String = "",
    val countryCode: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
) {
    /** "pop, rock · Türkiye": what's shown under the name. */
    val subtitle: String
        get() = listOfNotNull(
            tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(3).joinToString(", ").takeIf { it.isNotEmpty() },
            country.takeIf { it.isNotEmpty() },
        ).joinToString(" · ")

    fun toJson(): JSONObject = JSONObject()
        .put("stationuuid", uuid).put("name", name).put("url_resolved", url).put("favicon", favicon)
        .put("tags", tags).put("country", country).put("countrycode", countryCode).put("codec", codec).put("bitrate", bitrate)
}

/**
 * Radio Browser (radio-browser.info): a free, community-run directory of radio stations with a
 * public API and no key. It asks apps to name themselves, to use a server from its list, and to
 * count a click when a station is played. Network calls: call off the main thread.
 */
object RadioBrowser {
    private const val AGENT = "TesseraMusic/0.1"
    private const val FALLBACK = "https://de1.api.radio-browser.info"
    @Volatile private var server: String? = null

    private fun server(): String = server ?: runCatching {
        val list = JSONArray(get("https://all.api.radio-browser.info/json/servers"))
        val names = (0 until list.length()).map { list.getJSONObject(it).getString("name") }.distinct()
        "https://" + names.random()
    }.getOrDefault(FALLBACK).also { server = it }

    private const val COMMON = "hidebroken=true&order=clickcount&reverse=true&limit=60"

    fun popular(): List<Station> = stations("/json/stations/search?$COMMON")

    fun inCountry(code: String): List<Station> = stations("/json/stations/search?countrycode=${encode(code)}&$COMMON")

    fun search(name: String): List<Station> = stations("/json/stations/search?name=${encode(name)}&$COMMON")

    /** Tells Radio Browser a station was played (it ranks stations by this). */
    fun click(station: Station) {
        runCatching { get("${server()}/json/url/${encode(station.uuid)}") }
    }

    private fun stations(path: String): List<Station> = parse(get(server() + path))

    fun parse(json: String): List<Station> {
        val array = JSONArray(json)
        return (0 until array.length()).mapNotNull { i -> station(array.getJSONObject(i)) }
            .distinctBy { it.name.lowercase() to it.countryCode }
    }

    fun station(o: JSONObject): Station? {
        val url = o.optString("url_resolved").ifEmpty { o.optString("url") }
        val name = o.optString("name").trim()
        if (url.isEmpty() || name.isEmpty()) return null
        return Station(
            uuid = o.optString("stationuuid"),
            name = name,
            url = url,
            favicon = o.optString("favicon"),
            tags = o.optString("tags"),
            country = o.optString("country"),
            countryCode = o.optString("countrycode"),
            codec = o.optString("codec"),
            bitrate = o.optInt("bitrate"),
        )
    }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", AGENT)
        connection.connectTimeout = 8000
        connection.readTimeout = 10000
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

/** Favourite stations, kept on the phone. */
class RadioFavourites(context: Context) {
    private val prefs = context.getSharedPreferences("radio", Context.MODE_PRIVATE)

    fun all(): List<Station> = runCatching {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        (0 until array.length()).mapNotNull { RadioBrowser.station(array.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun set(station: Station, favourite: Boolean): List<Station> {
        val next = all().filter { it.uuid != station.uuid } + if (favourite) listOf(station) else emptyList()
        prefs.edit().putString(KEY, JSONArray(next.map { it.toJson() }).toString()).apply()
        return next
    }

    private companion object {
        const val KEY = "favourites"
    }
}
