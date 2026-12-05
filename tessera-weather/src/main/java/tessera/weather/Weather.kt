package tessera.weather

import android.content.Context
import androidx.annotation.StringRes
import tessera.core.TesseraLanguage
import androidx.annotation.DrawableRes
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import org.json.JSONArray
import org.json.JSONObject
import tessera.core.TesseraIcons

/** What the sky is doing, as the scenes and icons show it. */
enum class WeatherKind(@StringRes private val label: Int) {
    Clear(R.string.weather_clear),
    PartlyCloudy(R.string.weather_partlycloudy),
    Cloudy(R.string.weather_cloudy),
    Fog(R.string.weather_fog),
    Drizzle(R.string.weather_drizzle),
    Rain(R.string.weather_rain),
    HeavyRain(R.string.weather_heavyrain),
    Thunder(R.string.weather_thunder),
    Snow(R.string.weather_snow),
    Sleet(R.string.weather_sleet),
    ;

    /** "sunny" by day, "clear" at night. */
    fun label(context: Context, isDay: Boolean): String =
        TesseraLanguage.string(context, if (this == Clear && isDay) R.string.weather_sunny else label)

    @DrawableRes
    fun icon(isDay: Boolean): Int = when (this) {
        Clear -> if (isDay) TesseraIcons.WeatherSunny else TesseraIcons.WeatherMoon
        PartlyCloudy -> if (isDay) TesseraIcons.WeatherPartlyDay else TesseraIcons.WeatherPartlyNight
        Cloudy -> TesseraIcons.WeatherCloudy
        Fog -> TesseraIcons.WeatherFog
        Drizzle -> TesseraIcons.WeatherDrizzle
        Rain, HeavyRain -> TesseraIcons.WeatherRain
        Thunder -> TesseraIcons.WeatherThunder
        Snow -> TesseraIcons.WeatherSnow
        Sleet -> TesseraIcons.WeatherSleet
    }

    companion object {
        /** From a WMO weather code, as Open-Meteo reports it. */
        fun fromWmo(code: Int): WeatherKind = when (code) {
            0, 1 -> Clear
            2 -> PartlyCloudy
            3 -> Cloudy
            45, 48 -> Fog
            51, 53, 55 -> Drizzle
            56, 57, 66, 67 -> Sleet
            61, 63, 80, 81 -> Rain
            65, 82 -> HeavyRain
            71, 73, 75, 77, 85, 86 -> Snow
            95, 96, 99 -> Thunder
            else -> Cloudy
        }
    }
}

enum class TemperatureUnit(val label: String, val apiName: String) {
    Celsius("°C", "celsius"),
    Fahrenheit("°F", "fahrenheit"),
}

enum class WindUnit(val label: String, val apiName: String) {
    Kmh("km/h", "kmh"),
    Ms("m/s", "ms"),
    Mph("mph", "mph"),
}

/** A place to show the weather for. [current] is the phone's own location. */
data class Place(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val region: String = "",
    val current: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name).put("lat", latitude).put("lon", longitude).put("region", region).put("current", current)

    companion object {
        fun fromJson(o: JSONObject) = Place(
            name = o.getString("name"),
            latitude = o.getDouble("lat"),
            longitude = o.getDouble("lon"),
            region = o.optString("region"),
            current = o.optBoolean("current"),
        )
    }
}

data class CurrentWeather(
    val temperature: Double,
    val feelsLike: Double,
    val humidity: Int,
    val wind: Double,
    val kind: WeatherKind,
    val isDay: Boolean,
)

data class HourWeather(val time: LocalDateTime, val temperature: Double, val kind: WeatherKind, val rainChance: Int, val isDay: Boolean)

data class DayWeather(
    val date: LocalDate,
    val kind: WeatherKind,
    val high: Double,
    val low: Double,
    val rainChance: Int,
    val sunrise: LocalDateTime?,
    val sunset: LocalDateTime?,
)

/** A place's forecast as fetched at [fetchedAt], in [unit] and [windUnit]. */
data class Forecast(
    val place: Place,
    val fetchedAt: Instant,
    val unit: TemperatureUnit,
    val windUnit: WindUnit,
    val current: CurrentWeather,
    val hours: List<HourWeather>,
    val days: List<DayWeather>,
) {
    val today: DayWeather? get() = days.firstOrNull()
    val tomorrow: DayWeather? get() = days.getOrNull(1)

    /** The hours from now on (this hour included). */
    fun hoursFrom(now: LocalDateTime): List<HourWeather> = hours.filter { !it.time.isBefore(now.withMinute(0).withSecond(0).withNano(0)) }

    fun hoursOn(date: LocalDate): List<HourWeather> = hours.filter { it.time.toLocalDate() == date }

    fun toJson(): JSONObject = JSONObject()
        .put("place", place.toJson())
        .put("fetched", fetchedAt.toEpochMilli())
        .put("unit", unit.name)
        .put("wind_unit", windUnit.name)
        .put("current", JSONObject()
            .put("t", current.temperature).put("feels", current.feelsLike).put("hum", current.humidity)
            .put("wind", current.wind).put("kind", current.kind.name).put("day", current.isDay))
        .put("hours", JSONArray().apply {
            hours.forEach { put(JSONObject().put("time", it.time.toString()).put("t", it.temperature).put("kind", it.kind.name).put("rain", it.rainChance).put("day", it.isDay)) }
        })
        .put("days", JSONArray().apply {
            days.forEach {
                put(JSONObject().put("date", it.date.toString()).put("kind", it.kind.name).put("hi", it.high).put("lo", it.low)
                    .put("rain", it.rainChance).put("rise", it.sunrise?.toString() ?: "").put("set", it.sunset?.toString() ?: ""))
            }
        })

    companion object {
        fun fromJson(o: JSONObject): Forecast {
            val c = o.getJSONObject("current")
            val hours = o.getJSONArray("hours")
            val days = o.getJSONArray("days")
            return Forecast(
                place = Place.fromJson(o.getJSONObject("place")),
                fetchedAt = Instant.ofEpochMilli(o.getLong("fetched")),
                unit = TemperatureUnit.valueOf(o.optString("unit", TemperatureUnit.Celsius.name)),
                windUnit = WindUnit.valueOf(o.optString("wind_unit", WindUnit.Kmh.name)),
                current = CurrentWeather(
                    c.getDouble("t"), c.getDouble("feels"), c.getInt("hum"), c.getDouble("wind"),
                    WeatherKind.valueOf(c.getString("kind")), c.getBoolean("day"),
                ),
                hours = (0 until hours.length()).map { i ->
                    val h = hours.getJSONObject(i)
                    HourWeather(LocalDateTime.parse(h.getString("time")), h.getDouble("t"), WeatherKind.valueOf(h.getString("kind")), h.getInt("rain"), h.getBoolean("day"))
                },
                days = (0 until days.length()).map { i ->
                    val d = days.getJSONObject(i)
                    DayWeather(
                        LocalDate.parse(d.getString("date")), WeatherKind.valueOf(d.getString("kind")),
                        d.getDouble("hi"), d.getDouble("lo"), d.getInt("rain"),
                        d.optString("rise").takeIf { it.isNotEmpty() }?.let(LocalDateTime::parse),
                        d.optString("set").takeIf { it.isNotEmpty() }?.let(LocalDateTime::parse),
                    )
                },
            )
        }
    }
}

/** 9°, rounded, the unit left out as on Windows Phone's tiles. */
fun degrees(value: Double): String = "${Math.round(value)}°"
