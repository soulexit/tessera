package tessera.clock

import android.content.Context
import android.media.AudioAttributes
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import tessera.controls.TesseraListPickerPage
import tessera.controls.TesseraOption
import tessera.controls.TesseraPickerField
import tessera.controls.TesseraSoundPickerPage
import tessera.controls.TesseraToggleSwitch
import tessera.core.ClockFormat
import tessera.core.TesseraFontFamily
import tessera.core.TesseraSettings
import tessera.core.TesseraTheme

/** Clock & Alarms' own settings: how alarms ring, and the week's first day. */
class ClockPrefs(context: Context) {
    private val app = context.applicationContext
    private val prefs = context.getSharedPreferences("clock_settings", Context.MODE_PRIVATE)

    /**
     * The sound of alarms set to "default", and of the timer; null for the phone's alarm sound.
     * Shared with Tessera Settings' sounds page; kept here too for when that app isn't installed.
     */
    var alarmSound: String?
        get() = if (TesseraSettings.isInstalled(app)) TesseraSettings.read(app).alarmSound else prefs.getString("sound", null)
        set(value) {
            prefs.edit().putString("sound", value).apply()
            TesseraSettings.write(app, TesseraSettings.KEY_ALARM_SOUND, value.orEmpty())
        }

    /** Snooze length new alarms start with. */
    var snoozeMinutes: Int
        get() = prefs.getInt("snooze", 10)
        set(value) = prefs.edit().putInt("snooze", value).apply()

    /** How long an unanswered alarm rings before it stops by itself. */
    var silenceAfterMinutes: Int
        get() = prefs.getInt("silence_after", 10)
        set(value) = prefs.edit().putInt("silence_after", value).apply()

    /** Seconds the sound takes to grow from quiet to full; 0 starts at full. */
    var rampSeconds: Int
        get() = prefs.getInt("ramp", 0)
        set(value) = prefs.edit().putInt("ramp", value).apply()

    var vibrate: Boolean
        get() = prefs.getBoolean("vibrate", true)
        set(value) = prefs.edit().putBoolean("vibrate", value).apply()

    /** The week's first day in the alarm editor, or null for the region's. */
    var weekStart: DayOfWeek?
        get() = prefs.getInt("week_start", 0).takeIf { it in 1..7 }?.let(DayOfWeek::of)
        set(value) = prefs.edit().putInt("week_start", value?.value ?: 0).apply()

    fun firstDayOfWeek(): DayOfWeek = weekStart ?: WeekFields.of(Locale.getDefault()).firstDayOfWeek
}

/** Which setting's list is open over the pivot, if any. */
enum class ClockSetting { ClockFormat, Sound, Snooze, SilenceAfter, Ramp, WeekStart }

private fun minutesText(m: Int) = if (m == 1) "1 minute" else "$m minutes"

private fun rampText(s: Int) = when {
    s == 0 -> "off"
    s < 60 -> "over $s seconds"
    s == 60 -> "over 1 minute"
    else -> "over ${s / 60} minutes"
}

private fun dayName(day: DayOfWeek) = day.getDisplayName(TextStyle.FULL, Locale.getDefault()).lowercase(Locale.getDefault())

/** The settings pivot page. [revision] changes when a list picker closes, to read the values again. */
@Composable
fun ClockSettingsPage(revision: Int, onPick: (ClockSetting) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { ClockPrefs(context) }
    var local by remember { mutableIntStateOf(0) }
    val sounds by produceSounds(context)
    val format = TesseraTheme.settings.clockFormat
    (revision + local).let { }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        // Android keeps the date, time and time zone; its own page changes them.
        SettingLabel("date & time")
        TesseraPickerField("set date and time", { openDateSettings(context) })
        SettingLabel("time zone")
        TesseraPickerField(zoneText(), { openDateSettings(context) })
        SettingLabel("clock")
        TesseraPickerField(formatText(format), { onPick(ClockSetting.ClockFormat) })

        SettingLabel("alarm sound")
        TesseraPickerField(soundName(context, sounds, prefs.alarmSound, "phone's alarm sound"), { onPick(ClockSetting.Sound) })
        SettingLabel("snooze for")
        TesseraPickerField(minutesText(prefs.snoozeMinutes), { onPick(ClockSetting.Snooze) })
        SettingLabel("stop ringing after")
        TesseraPickerField(minutesText(prefs.silenceAfterMinutes), { onPick(ClockSetting.SilenceAfter) })
        SettingLabel("gradually louder")
        TesseraPickerField(rampText(prefs.rampSeconds), { onPick(ClockSetting.Ramp) })
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
                .clickable { prefs.vibrate = !prefs.vibrate; local++ },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("vibrate", fontFamily = TesseraFontFamily, fontSize = 20.sp, color = TesseraTheme.colors.textPrimary)
            TesseraToggleSwitch(prefs.vibrate, { prefs.vibrate = it; local++ })
        }
        SettingLabel("first day of the week")
        TesseraPickerField(prefs.weekStart?.let(::dayName) ?: "region's (${dayName(prefs.firstDayOfWeek())})", { onPick(ClockSetting.WeekStart) })
        Spacer(Modifier.height(24.dp))
    }
}

/** The list for one setting, over the whole screen; [onDone] when one is chosen. */
@Composable
fun ClockSettingPicker(setting: ClockSetting, appTitle: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { ClockPrefs(context) }
    when (setting) {
        ClockSetting.ClockFormat -> TesseraListPickerPage(
            appTitle = appTitle,
            title = "clock",
            options = ClockFormat.entries.map { TesseraOption(formatText(it), it) },
            selected = TesseraTheme.settings.clockFormat,
            onSelect = {
                // A shared setting: Tessera Settings keeps it, so every app and the lock screen follow.
                if (!TesseraSettings.write(context, TesseraSettings.KEY_CLOCK_FORMAT, it.name)) {
                    Toast.makeText(context, "Install Tessera Settings to change this", Toast.LENGTH_SHORT).show()
                }
                onDone()
            },
        )
        ClockSetting.Sound -> {
            val sounds by produceSounds(context)
            var selected by rememberSaveable { mutableStateOf(prefs.alarmSound.orEmpty()) }
            val file = rememberSoundFilePicker(context) { selected = it }
            TesseraSoundPickerPage(
                appTitle = appTitle,
                title = "alarm sound",
                sounds = soundOptions(context, sounds, selected, "phone's alarm sound"),
                selected = selected,
                onSelect = { if (it == CHOOSE_FILE) file.launch(arrayOf("audio/*")) else selected = it },
                onSave = { prefs.alarmSound = selected.ifEmpty { null }; onDone() },
                onCancel = onDone,
                previewUri = ::alarmPreviewUri,
                usage = AudioAttributes.USAGE_ALARM,
            )
        }
        ClockSetting.Snooze -> TesseraListPickerPage(
            appTitle = appTitle,
            title = "snooze for",
            options = listOf(5, 10, 15, 20, 30).map { TesseraOption(minutesText(it), it) },
            selected = prefs.snoozeMinutes,
            onSelect = { prefs.snoozeMinutes = it; onDone() },
        )
        ClockSetting.SilenceAfter -> TesseraListPickerPage(
            appTitle = appTitle,
            title = "stop ringing after",
            options = listOf(1, 5, 10, 15, 20, 30).map { TesseraOption(minutesText(it), it) },
            selected = prefs.silenceAfterMinutes,
            onSelect = { prefs.silenceAfterMinutes = it; onDone() },
        )
        ClockSetting.Ramp -> TesseraListPickerPage(
            appTitle = appTitle,
            title = "gradually louder",
            options = listOf(0, 15, 30, 60, 120).map { TesseraOption(rampText(it), it) },
            selected = prefs.rampSeconds,
            onSelect = { prefs.rampSeconds = it; onDone() },
        )
        ClockSetting.WeekStart -> TesseraListPickerPage(
            appTitle = appTitle,
            title = "first day of the week",
            options = listOf(TesseraOption("region's", 0)) +
                listOf(DayOfWeek.MONDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY).map { TesseraOption(dayName(it), it.value) },
            selected = prefs.weekStart?.value ?: 0,
            onSelect = { prefs.weekStart = it.takeIf { v -> v > 0 }?.let(DayOfWeek::of); onDone() },
        )
    }
}

@Composable
private fun SettingLabel(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontSize = 14.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

private fun formatText(format: ClockFormat) = when (format) {
    ClockFormat.FollowPhone -> "follow phone"
    ClockFormat.TwelveHour -> "12-hour"
    ClockFormat.TwentyFourHour -> "24-hour"
}

// "türkiye saati, gmt+03:00" or "istanbul, gmt+03:00": the zone's name and its offset now.
private fun zoneText(): String {
    val zone = java.util.TimeZone.getDefault()
    val now = java.util.Date()
    // Some zones have no name in the phone's language, only "GMT+03:00"; then the city stands in.
    val name = zone.getDisplayName(zone.inDaylightTime(now), java.util.TimeZone.LONG, Locale.getDefault())
        .takeUnless { it.startsWith("GMT") } ?: zone.id.substringAfterLast('/').replace('_', ' ')
    val offset = ZoneId.systemDefault().rules.getOffset(java.time.Instant.now()).id.let { if (it == "Z") "+00:00" else it }
    return "$name, GMT$offset".lowercase(Locale.getDefault())
}

private fun openDateSettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_DATE_SETTINGS)) }
        .onFailure { Toast.makeText(context, "No date settings found", Toast.LENGTH_SHORT).show() }
}
