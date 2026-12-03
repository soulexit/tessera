package tessera.calendar

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class CalendarSettings(context: Context) {
    private val prefs = context.getSharedPreferences("calendar_settings", Context.MODE_PRIVATE)

    var weekStartsSunday: Boolean
        get() = prefs.getBoolean(KEY_WEEK_STARTS_SUNDAY, false)
        set(value) = prefs.edit().putBoolean(KEY_WEEK_STARTS_SUNDAY, value).apply()

    var hiddenCalendars: Set<Long>
        get() = prefs.getStringSet(KEY_HIDDEN_CALENDARS, emptySet())
            .orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        set(value) = prefs.edit()
            .putStringSet(KEY_HIDDEN_CALENDARS, value.map { it.toString() }.toSet()).apply()

    var lastCalendarId: Long
        get() = prefs.getLong(KEY_LAST_CALENDAR, -1L)
        set(value) = prefs.edit().putLong(KEY_LAST_CALENDAR, value).apply()

    val weekStart: DayOfWeek
        get() = if (weekStartsSunday) DayOfWeek.SUNDAY else DayOfWeek.MONDAY

    private companion object {
        const val KEY_WEEK_STARTS_SUNDAY = "week_starts_sunday"
        const val KEY_HIDDEN_CALENDARS = "hidden_calendars"
        const val KEY_LAST_CALENDAR = "last_calendar"
    }
}

private val format24 = DateTimeFormatter.ofPattern("HH:mm")
private val format12 = DateTimeFormatter.ofPattern("h:mm a")

fun formatEventTime(time: LocalTime, use24Hour: Boolean): String =
    time.format(if (use24Hour) format24 else format12).lowercase()
