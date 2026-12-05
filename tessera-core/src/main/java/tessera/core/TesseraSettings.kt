package tessera.core

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

enum class ClockFormat { FollowPhone, TwelveHour, TwentyFourHour }

/** Dark or light background, as in Windows Phone's theme settings. */
enum class ThemeMode { Dark, Light, FollowPhone }

/** How the status bar shows the battery: its icon, the percentage, or both. */
enum class BatteryStyle { Icon, Percent, Both }

/**
 * How big the start screen's tiles are: on a phone, small fits 8 small tiles across, medium 6
 * (Tessera's own size), large 4. Wider screens get two more columns at each size.
 */
enum class ViewSize(private val extraColumns: Int) {
    Small(2), Medium(0), Large(-2);

    /** Start screen columns for a screen [widthDp] wide (less its margins). */
    fun columns(widthDp: Float): Int = (if (widthDp < 400f) 6 else 8) + extraColumns
}

/** Settings every Tessera app shares, owned by the Tessera Settings app. */
@Immutable
data class TesseraSharedSettings(
    val accent: Color,
    val clockFormat: ClockFormat,
    val themeMode: ThemeMode,
    /** Whether Tessera draws its navigation bar; off leaves Android's own in place. */
    val navBar: Boolean = true,
    /** Whether Tessera's navigation bar vibrates when a button is touched. */
    val navBarVibration: Boolean = true,
    val batteryStyle: BatteryStyle = BatteryStyle.Icon,
    val viewSize: ViewSize = ViewSize.Medium,
    val language: Language = Language.FollowPhone,
    /** Country code for formats (dates, first day of the week); null for the phone's region. */
    val region: String? = null,
    /** Whether the volume keys show Tessera's volume bar instead of Android's (needs the system bars). */
    val volumeBar: Boolean = true,
    /** Whether other apps show Tessera's white glyphs (their logo, or what they are) instead of their own icons. */
    val appGlyphs: Boolean = true,
    /** Whether a Tessera PIN is set (the launcher keeps the PIN itself and reports this). */
    val pinSet: Boolean = false,
    /** The alarm sound (a ringtone or file URI), or null for the phone's; Clock & Alarms and Tessera Settings share it. */
    val alarmSound: String? = null,
    /** Whether Tessera's lock screen shows each time the screen wakes (needs the system bars). */
    val lockScreen: Boolean = true,
    /** The action center's quick actions, in order (ids from [TesseraQuickActions]). Empty: the default order. */
    val quickActions: List<String> = emptyList(),
    /** Rows of quick actions when the action center is expanded (see [TesseraQuickActions.rowChoices]). */
    val quickActionRows: Int = TesseraQuickActions.DEFAULT_ROWS,
    val startBackground: StartBackground = StartBackground.Theme,
    val lockBackground: LockBackground = LockBackground.None,
    /** Changes whenever a new start or lock photo is chosen, so apps know to load it again. */
    val startPhotoVersion: Long = 0,
    val lockPhotoVersion: Long = 0,
    /** Unlock as soon as the PIN's last digit is typed, without pressing ok. */
    val pinAutoUnlock: Boolean = false,
    /** Darken the start or lock photo, so tiles and text stand out more. */
    val darkenStartPhoto: Boolean = false,
    val darkenLockPhoto: Boolean = false,
    /** Give contacts without a photo the picture from their WhatsApp messages. Null: not asked yet. */
    val whatsAppPhotos: Boolean? = null,
) {
    /** The quick actions to show, one per slot. */
    val quickActionSlots: List<String> get() = TesseraQuickActions.slots(quickActions, quickActionRows)

    fun use24Hour(context: Context): Boolean = when (clockFormat) {
        ClockFormat.FollowPhone -> DateFormat.is24HourFormat(context)
        ClockFormat.TwelveHour -> false
        ClockFormat.TwentyFourHour -> true
    }
}

/**
 * Reads the shared settings published by the Tessera Settings app. Everything falls back to
 * [Defaults] when that app isn't installed, so a Tessera app never depends on it.
 */
object TesseraSettings {
    const val AUTHORITY = "tessera.settings"
    val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/settings")

    // The provider returns one row per stored setting.
    const val COLUMN_KEY = "key"
    const val COLUMN_VALUE = "value"
    const val KEY_ACCENT = "accent"
    const val KEY_CLOCK_FORMAT = "clock_format"
    const val KEY_THEME = "theme"
    const val KEY_NAV_BAR = "nav_bar"
    const val KEY_VOLUME_BAR = "volume_bar"
    const val KEY_ALARM_SOUND = "alarm_sound"
    const val KEY_APP_GLYPHS = "app_glyphs"
    const val KEY_PIN_SET = "pin_set"
    const val KEY_NAV_BAR_VIBRATION = "nav_bar_vibration"
    const val KEY_BATTERY_STYLE = "battery_style"
    const val KEY_VIEW_SIZE = "view_size"
    const val KEY_LANGUAGE = "language"
    const val KEY_REGION = "region"
    const val KEY_LOCK_SCREEN = "lock_screen"
    const val KEY_QUICK_ACTIONS = "quick_actions"
    const val KEY_QUICK_ACTION_ROWS = "quick_action_rows"
    const val KEY_START_BACKGROUND = "start_background"
    const val KEY_LOCK_BACKGROUND = "lock_background"
    const val KEY_START_PHOTO_VERSION = "start_photo_version"
    const val KEY_LOCK_PHOTO_VERSION = "lock_photo_version"
    const val KEY_PIN_AUTO_UNLOCK = "pin_auto_unlock"
    const val KEY_DARKEN_START_PHOTO = "darken_start_photo"
    const val KEY_DARKEN_LOCK_PHOTO = "darken_lock_photo"
    const val KEY_WHATSAPP_PHOTOS = "whatsapp_photos"

    /** Lets Tessera's own apps change the settings in [WRITABLE_KEYS]. Declared by the Tessera Settings app. */
    const val CHANGE_PERMISSION = "tessera.permission.CHANGE_SETTINGS"

    /** The settings other Tessera apps may change (the rest only Tessera Settings changes). */
    val WRITABLE_KEYS = setOf(KEY_WHATSAPP_PHOTOS, KEY_CLOCK_FORMAT, KEY_LOCK_BACKGROUND, KEY_ALARM_SOUND, KEY_PIN_SET)

    val Defaults = TesseraSharedSettings(TesseraAccents.Cobalt.color, ClockFormat.FollowPhone, ThemeMode.Dark)

    /** Whether the Tessera Settings app (which keeps the shared settings) is installed. */
    fun isInstalled(context: Context): Boolean =
        runCatching { context.packageManager.resolveContentProvider(AUTHORITY, 0) != null }.getOrDefault(false)

    fun encodeAccent(color: Color): String = color.toArgb().toString()

    /**
     * The shared settings. When Tessera Settings can't be reached (not installed, or the phone
     * won't start it from the background, as EMUI does right after it's reinstalled), the last
     * ones this app read, else the defaults.
     */
    fun read(context: Context): TesseraSharedSettings = readOrNull(context) ?: lastKnown(context)

    /** The shared settings straight from Tessera Settings, or null when it can't be reached. */
    fun readOrNull(context: Context): TesseraSharedSettings? {
        val values = runCatching {
            context.contentResolver.query(CONTENT_URI, null, null, null, null)?.use { c ->
                val key = c.getColumnIndexOrThrow(COLUMN_KEY)
                val value = c.getColumnIndexOrThrow(COLUMN_VALUE)
                buildMap { while (c.moveToNext()) put(c.getString(key), c.getString(value)) }
            }
        }.getOrNull() ?: return null
        saveCopy(context, values)
        return parse(values)
    }

    /** The settings this app last read from Tessera Settings, or the defaults if it never did. */
    fun lastKnown(context: Context): TesseraSharedSettings {
        val saved = cache(context).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
        return if (saved.isEmpty()) Defaults else parse(saved)
    }

    // Each app keeps its own copy of the last values it read.
    private fun cache(context: Context) =
        context.applicationContext.getSharedPreferences("tessera_shared_settings", Context.MODE_PRIVATE)

    private fun saveCopy(context: Context, values: Map<String, String>) {
        val prefs = cache(context)
        if (prefs.all == values) return
        prefs.edit().clear().apply { values.forEach { (k, v) -> putString(k, v) } }.apply()
    }

    private fun parse(values: Map<String, String>): TesseraSharedSettings {
        return TesseraSharedSettings(
            accent = values[KEY_ACCENT]?.toIntOrNull()?.let { Color(it) } ?: Defaults.accent,
            clockFormat = values[KEY_CLOCK_FORMAT]
                ?.let { name -> ClockFormat.entries.firstOrNull { it.name == name } }
                ?: Defaults.clockFormat,
            themeMode = values[KEY_THEME]
                ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
                ?: Defaults.themeMode,
            navBar = values[KEY_NAV_BAR]?.toBooleanStrictOrNull() ?: Defaults.navBar,
            volumeBar = values[KEY_VOLUME_BAR]?.toBooleanStrictOrNull() ?: Defaults.volumeBar,
            appGlyphs = values[KEY_APP_GLYPHS]?.toBooleanStrictOrNull() ?: Defaults.appGlyphs,
            pinSet = values[KEY_PIN_SET]?.toBooleanStrictOrNull() ?: Defaults.pinSet,
            alarmSound = values[KEY_ALARM_SOUND]?.takeIf { it.isNotEmpty() },
            navBarVibration = values[KEY_NAV_BAR_VIBRATION]?.toBooleanStrictOrNull() ?: Defaults.navBarVibration,
            batteryStyle = values[KEY_BATTERY_STYLE]
                ?.let { name -> BatteryStyle.entries.firstOrNull { it.name == name } }
                ?: Defaults.batteryStyle,
            viewSize = values[KEY_VIEW_SIZE]
                ?.let { name -> ViewSize.entries.firstOrNull { it.name == name } }
                ?: ViewSize.Medium,
            language = values[KEY_LANGUAGE]
                ?.let { name -> Language.entries.firstOrNull { it.name == name } }
                ?: Language.FollowPhone,
            region = values[KEY_REGION]?.takeIf { it.isNotEmpty() },
            lockScreen = values[KEY_LOCK_SCREEN]?.toBooleanStrictOrNull() ?: Defaults.lockScreen,
            quickActions = values[KEY_QUICK_ACTIONS]?.split(',')?.filter { it.isNotBlank() } ?: Defaults.quickActions,
            quickActionRows = values[KEY_QUICK_ACTION_ROWS]?.toIntOrNull()
                ?.takeIf { it in TesseraQuickActions.rowChoices } ?: Defaults.quickActionRows,
            startBackground = values[KEY_START_BACKGROUND]
                ?.let { name -> StartBackground.entries.firstOrNull { it.name == name } } ?: Defaults.startBackground,
            lockBackground = values[KEY_LOCK_BACKGROUND]
                ?.let { name -> LockBackground.entries.firstOrNull { it.name == name } } ?: Defaults.lockBackground,
            startPhotoVersion = values[KEY_START_PHOTO_VERSION]?.toLongOrNull() ?: 0,
            lockPhotoVersion = values[KEY_LOCK_PHOTO_VERSION]?.toLongOrNull() ?: 0,
            pinAutoUnlock = values[KEY_PIN_AUTO_UNLOCK]?.toBooleanStrictOrNull() ?: Defaults.pinAutoUnlock,
            darkenStartPhoto = values[KEY_DARKEN_START_PHOTO]?.toBooleanStrictOrNull() ?: Defaults.darkenStartPhoto,
            darkenLockPhoto = values[KEY_DARKEN_LOCK_PHOTO]?.toBooleanStrictOrNull() ?: Defaults.darkenLockPhoto,
            whatsAppPhotos = values[KEY_WHATSAPP_PHOTOS]?.toBooleanStrictOrNull(),
        )
    }

    /**
     * Changes one of the [WRITABLE_KEYS] from another Tessera app (needs [CHANGE_PERMISSION]).
     * False if Tessera Settings isn't installed or refused it.
     */
    fun write(context: Context, key: String, value: String): Boolean = runCatching {
        val values = android.content.ContentValues().apply {
            put(COLUMN_KEY, key)
            put(COLUMN_VALUE, value)
        }
        context.contentResolver.update(CONTENT_URI, values, null, null) > 0
    }.getOrDefault(false)

    /** Calls [onChange] on the main thread whenever the shared settings change; returns an unregister function. */
    fun observe(context: Context, onChange: () -> Unit): () -> Unit {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = onChange()
        }
        // Throws when Tessera Settings isn't installed; there's nothing to watch then.
        val registered = runCatching {
            context.contentResolver.registerContentObserver(CONTENT_URI, true, observer)
        }.isSuccess
        return { if (registered) context.contentResolver.unregisterContentObserver(observer) }
    }
}

/** The shared settings, kept up to date while this composable is on screen. */
@Composable
fun rememberTesseraSettings(): TesseraSharedSettings {
    val context = LocalContext.current
    // Read straight away, so the first frame already uses the right accent.
    val first = remember { TesseraSettings.readOrNull(context) }
    var settings by remember { mutableStateOf(first ?: TesseraSettings.lastKnown(context)) }
    var reached by remember { mutableStateOf(first != null) }
    DisposableEffect(context) {
        val stop = TesseraSettings.observe(context) {
            TesseraSettings.readOrNull(context)?.let { settings = it; reached = true }
        }
        onDispose { stop() }
    }
    // Couldn't reach Tessera Settings: try again now and then, as it may start later.
    LaunchedEffect(reached) {
        var wait = 1_000L
        while (!reached) {
            delay(wait)
            TesseraSettings.readOrNull(context)?.let { settings = it; reached = true }
            wait = (wait * 2).coerceAtMost(30_000L)
        }
    }
    return settings
}
