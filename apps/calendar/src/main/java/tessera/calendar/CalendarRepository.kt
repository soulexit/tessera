package tessera.calendar

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import androidx.compose.ui.graphics.Color
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

data class CalendarEvent(
    val id: Long,
    val title: String,
    val location: String?,
    val beginMillis: Long,
    val endMillis: Long,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val allDay: Boolean,
    val color: Color?,
)

data class EventDetails(
    val id: Long,
    val title: String,
    val location: String?,
    val description: String?,
    val allDay: Boolean,
    val rrule: String?,
    val calendarName: String,
    val color: Color?,
    val reminderMinutes: List<Int>,
    val dtStart: Long,
    val dtEnd: Long?,
)

data class NewEvent(
    val calendarId: Long,
    val title: String,
    val location: String,
    val date: LocalDate,
    val time: LocalTime,
    val durationMinutes: Int?,
    val reminderMinutes: Int?,
    val rrule: String?,
)

data class DeviceCalendar(
    val id: Long,
    val name: String,
    val account: String,
    val color: Color?,
)

object CalendarRepository {
    private val PROJECTION = arrayOf(
        CalendarContract.Instances.EVENT_ID,
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.EVENT_LOCATION,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.DISPLAY_COLOR,
        CalendarContract.Instances.CALENDAR_ID,
    )

    fun loadEventDetails(context: Context, eventId: Long): EventDetails? {
        val projection = arrayOf(
            CalendarContract.Events.TITLE,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.RRULE,
            CalendarContract.Events.CALENDAR_DISPLAY_NAME,
            CalendarContract.Events.DISPLAY_COLOR,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
        )
        val details = context.contentResolver.query(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
            projection, null, null, null,
        )?.use { c ->
            if (!c.moveToFirst()) return@use null
            EventDetails(
                id = eventId,
                title = c.getString(0)?.takeIf { it.isNotBlank() } ?: "(no title)",
                location = c.getString(1)?.takeIf { it.isNotBlank() },
                description = c.getString(2)?.takeIf { it.isNotBlank() },
                allDay = c.getInt(3) == 1,
                rrule = c.getString(4)?.takeIf { it.isNotBlank() },
                calendarName = c.getString(5).orEmpty(),
                color = if (c.isNull(6)) null else Color(c.getInt(6) or 0xFF000000.toInt()),
                reminderMinutes = emptyList(),
                dtStart = c.getLong(7),
                dtEnd = if (c.isNull(8)) null else c.getLong(8),
            )
        } ?: return null

        val reminders = mutableListOf<Int>()
        context.contentResolver.query(
            CalendarContract.Reminders.CONTENT_URI,
            arrayOf(CalendarContract.Reminders.MINUTES),
            "${CalendarContract.Reminders.EVENT_ID} = ?",
            arrayOf(eventId.toString()),
            "${CalendarContract.Reminders.MINUTES} ASC",
        )?.use { c ->
            while (c.moveToNext()) reminders += c.getInt(0)
        }
        return details.copy(reminderMinutes = reminders)
    }

    fun deleteEvent(context: Context, eventId: Long): Boolean = try {
        context.contentResolver.delete(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId), null, null,
        ) > 0
    } catch (_: SecurityException) {
        false
    }

    private fun eventValues(event: NewEvent): ContentValues {
        val allDay = event.durationMinutes == null
        val start: Long
        val durationSeconds: Long
        val values = ContentValues().apply {
            put(CalendarContract.Events.TITLE, event.title)
            put(CalendarContract.Events.EVENT_LOCATION, event.location)
            put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
        }
        if (event.durationMinutes == null) {
            start = event.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            durationSeconds = 24 * 60 * 60
            values.put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
        } else {
            start = event.date.atTime(event.time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            durationSeconds = event.durationMinutes * 60L
            values.put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
        }
        values.put(CalendarContract.Events.DTSTART, start)
        // Recurring events need DURATION instead of DTEND.
        if (event.rrule != null) {
            values.put(CalendarContract.Events.RRULE, event.rrule)
            values.put(CalendarContract.Events.DURATION, if (allDay) "P1D" else "P${durationSeconds}S")
            values.putNull(CalendarContract.Events.DTEND)
        } else {
            values.put(CalendarContract.Events.DTEND, start + durationSeconds * 1000)
            values.putNull(CalendarContract.Events.RRULE)
            values.putNull(CalendarContract.Events.DURATION)
        }
        return values
    }

    private fun insertReminder(context: Context, eventId: Long, minutes: Int) {
        context.contentResolver.insert(
            CalendarContract.Reminders.CONTENT_URI,
            ContentValues().apply {
                put(CalendarContract.Reminders.EVENT_ID, eventId)
                put(CalendarContract.Reminders.MINUTES, minutes)
                put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            },
        )
    }

    fun insertEvent(context: Context, event: NewEvent): Boolean {
        val values = eventValues(event).apply {
            put(CalendarContract.Events.CALENDAR_ID, event.calendarId)
            put(CalendarContract.Events.HAS_ALARM, if (event.reminderMinutes != null) 1 else 0)
        }
        return try {
            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                ?: return false
            event.reminderMinutes?.let { insertReminder(context, ContentUris.parseId(uri), it) }
            true
        } catch (_: SecurityException) {
            false
        }
    }

    // The calendar can't be changed here: moving events between synced calendars isn't supported.
    fun updateEvent(context: Context, eventId: Long, event: NewEvent, replaceReminders: Boolean): Boolean {
        val values = eventValues(event)
        if (replaceReminders) {
            values.put(CalendarContract.Events.HAS_ALARM, if (event.reminderMinutes != null) 1 else 0)
        }
        return try {
            val updated = context.contentResolver.update(
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId), values, null, null,
            ) > 0
            if (updated && replaceReminders) {
                context.contentResolver.delete(
                    CalendarContract.Reminders.CONTENT_URI,
                    "${CalendarContract.Reminders.EVENT_ID} = ?",
                    arrayOf(eventId.toString()),
                )
                event.reminderMinutes?.let { insertReminder(context, eventId, it) }
            }
            updated
        } catch (_: SecurityException) {
            false
        }
    }

    private fun parseDurationMinutes(value: String?): Int? {
        if (value.isNullOrBlank()) return null
        // Android often stores durations as "P3600S", which java.time doesn't parse.
        Regex("^P(\\d+)S$").matchEntire(value)?.let { return (it.groupValues[1].toLong() / 60).toInt() }
        return runCatching { Duration.parse(value).toMinutes().toInt() }.getOrNull()
    }

    fun loadEventForEdit(context: Context, eventId: Long): NewEvent? {
        val projection = arrayOf(
            CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.DURATION,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.RRULE,
        )
        val event = context.contentResolver.query(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
            projection, null, null, null,
        )?.use { c ->
            if (!c.moveToFirst()) return@use null
            val allDay = c.getInt(6) == 1
            val zone = if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()
            val start = Instant.ofEpochMilli(c.getLong(3)).atZone(zone)
            val durationMinutes = if (allDay) {
                null
            } else if (!c.isNull(4) && c.getLong(4) > c.getLong(3)) {
                ((c.getLong(4) - c.getLong(3)) / 60_000).toInt()
            } else {
                parseDurationMinutes(c.getString(5)) ?: 60
            }
            NewEvent(
                calendarId = c.getLong(0),
                title = c.getString(1).orEmpty(),
                location = c.getString(2).orEmpty(),
                date = start.toLocalDate(),
                time = start.toLocalTime(),
                durationMinutes = durationMinutes,
                reminderMinutes = null,
                rrule = c.getString(7)?.takeIf { it.isNotBlank() },
            )
        } ?: return null

        val reminder = context.contentResolver.query(
            CalendarContract.Reminders.CONTENT_URI,
            arrayOf(CalendarContract.Reminders.MINUTES),
            "${CalendarContract.Reminders.EVENT_ID} = ?",
            arrayOf(eventId.toString()),
            "${CalendarContract.Reminders.MINUTES} ASC",
        )?.use { c -> if (c.moveToFirst()) c.getInt(0) else null }
        return event.copy(reminderMinutes = reminder)
    }

    fun loadCalendars(context: Context, writableOnly: Boolean = false): List<DeviceCalendar> {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
        )
        val selection = if (writableOnly) {
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}"
        } else {
            null
        }
        val calendars = mutableListOf<DeviceCalendar>()
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, projection, selection, null,
            "${CalendarContract.Calendars.ACCOUNT_NAME} ASC, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                calendars += DeviceCalendar(
                    id = c.getLong(0),
                    name = c.getString(1)?.takeIf { it.isNotBlank() } ?: "(unnamed)",
                    account = c.getString(2).orEmpty(),
                    color = if (c.isNull(3)) null else Color(c.getInt(3) or 0xFF000000.toInt()),
                )
            }
        }
        return calendars
    }

    // All-day events are stored as UTC midnights, so read them in UTC.
    private fun CalendarEvent.zone(): ZoneId = if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()

    fun CalendarEvent.beginDate(): LocalDate =
        Instant.ofEpochMilli(beginMillis).atZone(zone()).toLocalDate()

    private fun queryInstances(context: Context, rangeStart: Long, rangeEnd: Long): List<CalendarEvent> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, rangeStart)
            ContentUris.appendId(it, rangeEnd)
        }.build()

        val hidden = CalendarSettings(context).hiddenCalendars
        val events = mutableListOf<CalendarEvent>()
        context.contentResolver.query(
            uri, PROJECTION, null, null, "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getLong(7) in hidden) continue
                val allDay = c.getInt(5) == 1
                val zone = if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()
                events += CalendarEvent(
                    id = c.getLong(0),
                    title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "(no title)",
                    location = c.getString(2)?.takeIf { it.isNotBlank() },
                    beginMillis = c.getLong(3),
                    endMillis = c.getLong(4),
                    startTime = Instant.ofEpochMilli(c.getLong(3)).atZone(zone).toLocalTime(),
                    endTime = Instant.ofEpochMilli(c.getLong(4)).atZone(zone).toLocalTime(),
                    allDay = allDay,
                    color = if (c.isNull(6)) null else Color(c.getInt(6) or 0xFF000000.toInt()),
                )
            }
        }
        return events
    }

    fun loadMonth(context: Context, month: YearMonth): Map<LocalDate, List<CalendarEvent>> {
        val zone = ZoneId.systemDefault()
        // Padded by a day on each side to catch all-day events across the UTC offset.
        val rangeStart = month.atDay(1).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rangeEnd = month.atEndOfMonth().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()

        val result = mutableMapOf<LocalDate, MutableList<CalendarEvent>>()
        for (event in queryInstances(context, rangeStart, rangeEnd)) {
            val end = Instant.ofEpochMilli(event.endMillis).atZone(event.zone())
            val firstDay = event.beginDate()
            // An event ending exactly at midnight doesn't occupy the next day.
            val lastDay = if (end.toLocalTime() == LocalTime.MIDNIGHT && end.toLocalDate().isAfter(firstDay)) {
                end.toLocalDate().minusDays(1)
            } else {
                end.toLocalDate()
            }
            var day = firstDay
            while (!day.isAfter(lastDay)) {
                if (YearMonth.from(day) == month) {
                    result.getOrPut(day) { mutableListOf() }.add(event)
                }
                day = day.plusDays(1)
            }
        }
        return result.mapValues { (_, events) ->
            events.sortedWith(compareBy({ !it.allDay }, { it.startTime }))
        }
    }

    fun upcoming(context: Context, limit: Int, days: Long = 7): List<CalendarEvent> {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        return queryInstances(context, now - 24 * 60 * 60 * 1000, now + days * 24 * 60 * 60 * 1000)
            .filter { event ->
                if (event.allDay) !event.beginDate().isBefore(today) else event.endMillis > now
            }
            .sortedWith(compareBy({ it.beginDate() }, { !it.allDay }, { it.startTime }))
            .take(limit)
    }
}
