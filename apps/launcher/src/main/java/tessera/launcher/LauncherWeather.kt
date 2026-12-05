package tessera.launcher

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tessera.tiles.TileData
import tessera.tiles.TileSize
import tessera.weather.Forecast
import tessera.weather.SharedWeather
import tessera.weather.degrees

/**
 * Tessera Weather's forecast for the live tile and the lock screen: read from the Weather app,
 * again whenever it fetches a new one, and asked to fetch when what it has is old.
 */
object LauncherWeather {
    private val _forecast = MutableStateFlow<Forecast?>(null)
    val forecast: StateFlow<Forecast?> = _forecast.asStateFlow()

    private var observer: ContentObserver? = null
    private const val OLD_MS = 30 * 60_000L

    /** Starts following the Weather app (once per process); does nothing without it. */
    fun start(context: Context) {
        val app = context.applicationContext
        if (observer != null || !SharedWeather.isInstalled(app) || !SharedWeather.canRead(app)) return
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = reload(app)
        }
        runCatching { app.contentResolver.registerContentObserver(SharedWeather.uri, false, o) }.onSuccess { observer = o }
        reload(app)
    }

    /** Reads it again, and asks for a new one when it's missing or old. */
    fun refreshIfOld(context: Context) {
        val app = context.applicationContext
        if (!SharedWeather.isInstalled(app) || !SharedWeather.canRead(app)) return
        start(app)
        Thread {
            val current = SharedWeather.read(app)
            _forecast.value = current
            if (current == null || System.currentTimeMillis() - current.fetchedAt.toEpochMilli() > OLD_MS) SharedWeather.requestRefresh(app)
        }.start()
    }

    private fun reload(app: Context) {
        Thread { _forecast.value = SharedWeather.read(app) }.start()
    }

    /** "9° partly cloudy", for the lock screen. */
    fun summary(context: Context, f: Forecast): String = "${degrees(f.current.temperature)} ${f.current.kind.label(context, f.current.isDay)}"

    /**
     * The Weather tile for its size: 1×1 the temperature; medium adds the sky; wide today's high
     * and low and the next hours on the back; large the week on the back.
     */
    fun tile(context: Context, tile: TileData, f: Forecast, use24Hour: Boolean): TileData {
        val locale = Locale.getDefault()
        val now = f.current
        val sky = now.kind.label(context, now.isDay)
        val today = f.today
        val highLow = today?.let { "${degrees(it.high)} / ${degrees(it.low)}" }
        val glyph = now.kind.icon(now.isDay)
        return when (tile.size) {
            TileSize.Small -> tile.copy(frontTitle = degrees(now.temperature), iconDrawable = null, frontIcon = glyph)
            TileSize.Medium -> tile.copy(
                frontTitle = degrees(now.temperature),
                // The glyph shows the sky on the front; the words go on the back.
                liveContent = listOfNotNull(sky, f.place.name.lowercase(locale), highLow, today?.takeIf { it.rainChance > 0 }?.let { context.tr(R.string.rain_chance, it.rainChance) })
                    .joinToString("\n"),
                iconDrawable = null,
                frontIcon = glyph,
            )
            TileSize.Wide -> tile.copy(
                frontTitle = degrees(now.temperature),
                frontSubtitle = listOfNotNull(sky, highLow).joinToString(" · "),
                liveContent = f.hoursFrom(LocalDateTime.now()).drop(1).filterIndexed { i, _ -> i % 2 == 0 }.take(4)
                    .joinToString("\n") { "${it.time.format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h a")).lowercase(locale)}  ${degrees(it.temperature)} ${it.kind.label(context, it.isDay)}" },
                iconDrawable = null,
                frontIcon = glyph,
            )
            TileSize.Large -> tile.copy(
                frontTitle = degrees(now.temperature),
                frontSubtitle = listOfNotNull(sky, highLow).joinToString(" · "),
                liveContent = f.days.joinToString("\n") { d ->
                    val name = if (d.date == LocalDate.now()) context.tr(R.string.today) else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).lowercase(locale)
                    "$name  ${degrees(d.high)} / ${degrees(d.low)}  ${d.kind.label(context, true)}"
                },
                iconDrawable = null,
                frontIcon = glyph,
            )
        }
    }
}
