package tessera.launcher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import tessera.core.TesseraSettings
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

// The Calendar tile's back face: the next event in any visible calendar, read directly from
// Android's calendar so the launcher works with Tessera Calendar or any other calendar app.
object CalendarTileSource {
    private const val DAY = 24 * 60 * 60 * 1000L

    private data class Upcoming(
        val title: String,
        val location: String?,
        val date: LocalDate,
        val time: LocalTime,
        val allDay: Boolean,
    )

    fun canRead(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun nextEventText(context: Context): String? {
        if (!canRead(context)) return null
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now - DAY)
            ContentUris.appendId(it, now + 7 * DAY)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
        )

        val upcoming = mutableListOf<Upcoming>()
        context.contentResolver.query(
            uri, projection, "${CalendarContract.Instances.VISIBLE} = 1", null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val allDay = c.getInt(4) == 1
                // All-day events are stored as UTC midnights.
                val zone = if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()
                val begin = Instant.ofEpochMilli(c.getLong(2)).atZone(zone)
                val finished = if (allDay) begin.toLocalDate().isBefore(today) else c.getLong(3) <= now
                if (finished) continue
                upcoming += Upcoming(
                    title = c.getString(0)?.takeIf { it.isNotBlank() } ?: context.tr(R.string.no_title),
                    location = c.getString(1)?.takeIf { it.isNotBlank() },
                    date = begin.toLocalDate(),
                    time = begin.toLocalTime(),
                    allDay = allDay,
                )
            }
        }
        val next = upcoming.minWithOrNull(compareBy({ it.date }, { !it.allDay }, { it.time })) ?: return null

        val dayLabel = when (next.date) {
            today -> ""
            today.plusDays(1) -> context.tr(R.string.tomorrow) + " "
            else -> next.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).lowercase() + " "
        }
        val pattern = if (TesseraSettings.read(context).use24Hour(context)) "HH:mm" else "h:mm a"
        val time = if (next.allDay) context.tr(R.string.all_day) else next.time.format(DateTimeFormatter.ofPattern(pattern)).lowercase()
        return listOfNotNull(next.title, dayLabel + time, next.location).joinToString("\n")
    }
}
