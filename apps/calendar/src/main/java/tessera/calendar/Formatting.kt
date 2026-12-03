package tessera.calendar

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

internal fun formatLongDate(date: LocalDate): String {
    val day = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).lowercase()
    val month = date.month.getDisplayName(TextStyle.FULL, Locale.getDefault()).lowercase()
    return "$day, ${date.dayOfMonth} $month ${date.year}"
}
