package tessera.weather

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Forecasts and place search from Open-Meteo (open-meteo.com): free, no account or key. Its data
 * is CC BY 4.0, so apps showing it credit "weather data by Open-Meteo.com". Blocking calls: run
 * them off the main thread.
 */
object OpenMeteo {
    const val ATTRIBUTION = "weather data by Open-Meteo.com"

    fun forecast(place: Place, unit: TemperatureUnit, windUnit: WindUnit): Forecast {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=${"%.4f".format(Locale.ROOT, place.latitude)}&longitude=${"%.4f".format(Locale.ROOT, place.longitude)}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m" +
            "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
            "&timezone=auto&forecast_days=7&temperature_unit=${unit.apiName}&wind_speed_unit=${windUnit.apiName}"
        val json = JSONObject(get(url))

        val c = json.getJSONObject("current")
        val current = CurrentWeather(
            temperature = c.getDouble("temperature_2m"),
            feelsLike = c.optDouble("apparent_temperature", c.getDouble("temperature_2m")),
            humidity = c.optInt("relative_humidity_2m"),
            wind = c.optDouble("wind_speed_10m", 0.0),
            kind = WeatherKind.fromWmo(c.optInt("weather_code")),
            isDay = c.optInt("is_day", 1) == 1,
        )

        val h = json.getJSONObject("hourly")
        val hourTimes = h.getJSONArray("time")
        val hours = (0 until hourTimes.length()).map { i ->
            HourWeather(
                time = LocalDateTime.parse(hourTimes.getString(i)),
                temperature = h.getJSONArray("temperature_2m").optDouble(i, 0.0),
                kind = WeatherKind.fromWmo(h.getJSONArray("weather_code").optInt(i)),
                rainChance = h.optJSONArray("precipitation_probability").intAt(i),
                isDay = h.optJSONArray("is_day")?.optInt(i, 1) != 0,
            )
        }

        val d = json.getJSONObject("daily")
        val dayTimes = d.getJSONArray("time")
        val days = (0 until dayTimes.length()).map { i ->
            DayWeather(
                date = LocalDate.parse(dayTimes.getString(i)),
                kind = WeatherKind.fromWmo(d.getJSONArray("weather_code").optInt(i)),
                high = d.getJSONArray("temperature_2m_max").optDouble(i, 0.0),
                low = d.getJSONArray("temperature_2m_min").optDouble(i, 0.0),
                rainChance = d.optJSONArray("precipitation_probability_max").intAt(i),
                sunrise = d.optJSONArray("sunrise")?.optString(i)?.takeIf { it.isNotEmpty() && it != "null" }?.let(LocalDateTime::parse),
                sunset = d.optJSONArray("sunset")?.optString(i)?.takeIf { it.isNotEmpty() && it != "null" }?.let(LocalDateTime::parse),
            )
        }
        return Forecast(place, Instant.now(), unit, windUnit, current, hours, days)
    }

    /** Places matching [query] (a city's name), in the phone's language where Open-Meteo has it. */
    fun search(query: String, language: String = Locale.getDefault().language): List<Place> {
        if (query.isBlank()) return emptyList()
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(query.trim(), "UTF-8")}" +
            "&count=10&language=$language&format=json"
        val results = JSONObject(get(url)).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).map { i ->
            val r = results.getJSONObject(i)
            Place(
                name = r.getString("name"),
                latitude = r.getDouble("latitude"),
                longitude = r.getDouble("longitude"),
                region = listOf(r.optString("admin1"), r.optString("country")).filter { it.isNotBlank() }.joinToString(", "),
            )
        }
    }

    private fun JSONArray?.intAt(i: Int): Int = if (this == null || isNull(i)) 0 else optInt(i)

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("User-Agent", "Tessera Weather")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw java.io.IOException("Open-Meteo answered $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
