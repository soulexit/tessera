package tessera.weather.app

import tessera.core.TesseraLanguage
import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import tessera.weather.Forecast
import tessera.weather.OpenMeteo
import tessera.weather.Place
import tessera.weather.SharedWeather
import tessera.weather.TemperatureUnit
import tessera.weather.WindUnit

/**
 * The app's settings, saved places and the last forecasts. The first place is the phone's own
 * location when that's on; it's also what the live tile and the lock screen show.
 */
class WeatherStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("weather", Context.MODE_PRIVATE)

    var unit: TemperatureUnit
        get() = runCatching { TemperatureUnit.valueOf(prefs.getString("unit", null)!!) }.getOrDefault(TemperatureUnit.Celsius)
        set(value) = prefs.edit().putString("unit", value.name).apply()

    var windUnit: WindUnit
        get() = runCatching { WindUnit.valueOf(prefs.getString("wind_unit", null)!!) }.getOrDefault(WindUnit.Kmh)
        set(value) = prefs.edit().putString("wind_unit", value.name).apply()

    /** Whether the phone's own location is the first place. */
    var useLocation: Boolean
        get() = prefs.getBoolean("use_location", true)
        set(value) = prefs.edit().putBoolean("use_location", value).apply()

    /** Today's and tomorrow's moving pictures. */
    var animations: Boolean
        get() = prefs.getBoolean("animations", true)
        set(value) = prefs.edit().putBoolean("animations", value).apply()

    /** How many times the app has been opened, for asking about the lock screen on the second. */
    var starts: Int
        get() = prefs.getInt("starts", 0)
        set(value) = prefs.edit().putInt("starts", value).apply()

    var askedBackground: Boolean
        get() = prefs.getBoolean("asked_background", false)
        set(value) = prefs.edit().putBoolean("asked_background", value).apply()

    var askedLockScreen: Boolean
        get() = prefs.getBoolean("asked_lock", false)
        set(value) = prefs.edit().putBoolean("asked_lock", value).apply()

    /** Places the user added by name. */
    var saved: List<Place>
        get() = runCatching {
            val array = JSONArray(prefs.getString("places", "[]"))
            (0 until array.length()).map { Place.fromJson(array.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        set(value) = prefs.edit().putString("places", JSONArray().apply { value.forEach { put(it.toJson()) } }.toString()).apply()

    /** The forecast of every place, in order: the phone's location first (when on), then the saved ones. */
    fun forecasts(): List<Forecast> {
        val cached = runCatching { JSONArray(prefs.getString("forecasts", "[]")) }.getOrDefault(JSONArray())
        val all = (0 until cached.length()).mapNotNull { runCatching { Forecast.fromJson(cached.getJSONObject(it)) }.getOrNull() }
        val here = if (useLocation) all.firstOrNull { it.place.current } else null
        val others = saved.mapNotNull { place -> all.firstOrNull { !it.place.current && it.place.same(place) } }
        return listOfNotNull(here) + others
    }

    /** What the tile and the lock screen show. */
    fun primary(): Forecast? = forecasts().firstOrNull()

    private fun saveForecasts(list: List<Forecast>) {
        prefs.edit().putString("forecasts", JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()).apply()
    }

    private fun Place.same(other: Place) = Math.abs(latitude - other.latitude) < 0.01 && Math.abs(longitude - other.longitude) < 0.01

    /** When the forecasts were last fetched, or 0. */
    val lastRefresh: Long get() = prefs.getLong("refreshed", 0)

    /**
     * Fetches every place's forecast (and finds the phone, if that's on). Blocking: call off the
     * main thread. Keeps what it had for a place it can't reach. Returns false when nothing came.
     * [inApp]: the app is open, so the phone may be located; in the background only with
     * "allow all the time", else the place found last time is used.
     */
    fun refresh(inApp: Boolean = false): Boolean = synchronized(lock) {
        val old = runCatching { JSONArray(prefs.getString("forecasts", "[]")) }.getOrDefault(JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { runCatching { Forecast.fromJson(a.getJSONObject(it)) }.getOrNull() }
        }
        val locate = inApp || canLocateInBackground()
        val places = listOfNotNull(if (useLocation) (if (locate) currentPlace() else null) ?: old.firstOrNull { it.place.current }?.place else null) + saved
        var any = false
        val fresh = places.mapNotNull { place ->
            runCatching { OpenMeteo.forecast(place, unit, windUnit) }.onSuccess { any = true }.getOrNull()
                ?: old.firstOrNull { it.place.current == place.current && it.place.same(place) }
        }
        saveForecasts(fresh)
        if (any) prefs.edit().putLong("refreshed", System.currentTimeMillis()).apply()
        _changed.value++
        app.contentResolver.notifyChange(SharedWeather.uri, null)
        any
    }

    /** Whether the hourly refresh may find the phone too ("allow all the time"). */
    fun canLocateInBackground(): Boolean =
        app.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun canUseLocation(): Boolean =
        app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    // Where the phone is, roughly (network location), named by the phone's geocoder when it can.
    private fun currentPlace(): Place? {
        if (!canUseLocation()) return null
        val manager = app.getSystemService(LocationManager::class.java) ?: return null
        val location = lastKnown(manager)?.takeIf { System.currentTimeMillis() - it.time < LOCATION_MAX_AGE_MS }
            ?: freshLocation(manager)
            ?: lastKnown(manager)
            ?: return null
        val name = runCatching {
            @Suppress("DEPRECATION")
            Geocoder(app, Locale.getDefault()).getFromLocation(location.latitude, location.longitude, 1)
                ?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
        }.getOrNull()
        return Place(name ?: TesseraLanguage.string(app, R.string.here), location.latitude, location.longitude, current = true)
    }

    @Suppress("MissingPermission") // checked in canUseLocation
    private fun lastKnown(manager: LocationManager): Location? = runCatching {
        manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
    }.getOrNull()

    // One network fix, waiting up to 15 seconds.
    @Suppress("MissingPermission", "DEPRECATION")
    private fun freshLocation(manager: LocationManager): Location? {
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
        var found: Location? = null
        val latch = CountDownLatch(1)
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) { found = location; latch.countDown() }
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        runCatching { manager.requestSingleUpdate(provider, listener, Looper.getMainLooper()) }.onFailure { return null }
        latch.await(15, TimeUnit.SECONDS)
        manager.removeUpdates(listener)
        return found
    }

    fun toJson(): String = primary()?.toJson()?.toString() ?: ""

    companion object {
        private val lock = Any()
        private const val LOCATION_MAX_AGE_MS = 30 * 60_000L

        /** Older forecasts than this are fetched again when someone looks. */
        const val STALE_MS = 30 * 60_000L

        private val _changed = MutableStateFlow(0)

        /** Bumped after each refresh, so open screens read the store again. */
        val changed: StateFlow<Int> = _changed.asStateFlow()

        /** Refreshes in the background if the forecasts are older than [STALE_MS] (or [force]). */
        fun refreshSoon(context: Context, force: Boolean = false) {
            val store = WeatherStore(context)
            if (!force && System.currentTimeMillis() - store.lastRefresh < STALE_MS) return
            Thread { runCatching { store.refresh() } }.start()
        }

        /** Every hour or so, even with the app closed, so the tile and lock screen stay current. */
        fun scheduleHourly(context: Context) {
            val app = context.applicationContext
            val intent = PendingIntent.getBroadcast(
                app, 0, Intent(app, RefreshReceiver::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            app.getSystemService(AlarmManager::class.java)?.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_HOUR,
                AlarmManager.INTERVAL_HOUR,
                intent,
            )
        }

        const val ACTION_REFRESH = "tessera.weather.REFRESH"
    }
}

/** The hourly refresh, and putting it back after a reboot or an update. */
class RefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WeatherStore.scheduleHourly(context)
        val pending = goAsync()
        Thread {
            try {
                runCatching { WeatherStore(context).refresh() }
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** Gives Tessera's own apps the first place's forecast (see [SharedWeather]). */
class WeatherProvider : android.content.ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: android.net.Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?,
    ): android.database.Cursor {
        val context = context ?: return android.database.MatrixCursor(arrayOf(SharedWeather.COLUMN_JSON))
        return android.database.MatrixCursor(arrayOf(SharedWeather.COLUMN_JSON)).apply {
            WeatherStore(context).primary()?.let { addRow(arrayOf(it.toJson().toString())) }
            setNotificationUri(context.contentResolver, SharedWeather.uri)
        }
    }

    override fun call(method: String, arg: String?, extras: android.os.Bundle?): android.os.Bundle? {
        val context = context ?: return null
        // The read permission doesn't cover call(); check it here.
        context.enforceCallingOrSelfPermission(SharedWeather.PERMISSION, "Reading Tessera Weather")
        if (method == SharedWeather.METHOD_REFRESH) WeatherStore.refreshSoon(context)
        return null
    }

    override fun getType(uri: android.net.Uri): String? = null
    override fun insert(uri: android.net.Uri, values: android.content.ContentValues?): android.net.Uri? = null
    override fun delete(uri: android.net.Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: android.net.Uri, values: android.content.ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
