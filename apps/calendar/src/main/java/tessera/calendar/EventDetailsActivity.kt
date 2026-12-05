package tessera.calendar

import android.content.Context
import androidx.compose.ui.res.stringResource
import tessera.controls.TesseraPage
import tessera.controls.TesseraMessageBox
import tessera.controls.TesseraAppBarButton
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class EventDetailsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L)
        val begin = intent.getLongExtra(EXTRA_BEGIN, 0L)
        val end = intent.getLongExtra(EXTRA_END, 0L)

        setContent {
            TesseraTheme {
                EventDetailsScreen(eventId, begin, end, onClose = { finish() })
            }
        }
    }

    companion object {
        const val EXTRA_EVENT_ID = "event_id"
        const val EXTRA_BEGIN = "begin"
        const val EXTRA_END = "end"
    }
}

private fun reminderLabel(context: Context, minutes: Int): String = when {
    minutes == 0 -> context.getString(R.string.at_start)
    minutes % (24 * 60) == 0 -> (minutes / (24 * 60)).let { if (it == 1) context.getString(R.string.day_before) else context.getString(R.string.days_before, it) }
    minutes % 60 == 0 -> (minutes / 60).let { if (it == 1) context.getString(R.string.hour_before) else context.getString(R.string.hours_before, it) }
    else -> context.getString(R.string.minutes_before, minutes)
}

@Composable
private fun occursLabel(rrule: String?): String {
    if (rrule == null) return stringResource(R.string.once)
    val freq = rrule.split(';').firstOrNull { it.startsWith("FREQ=") }?.removePrefix("FREQ=")
    return when (freq) {
        "DAILY" -> stringResource(R.string.every_day)
        "WEEKLY" -> stringResource(R.string.every_week)
        "MONTHLY" -> stringResource(R.string.every_month)
        "YEARLY" -> stringResource(R.string.every_year)
        else -> stringResource(R.string.repeats)
    }
}

@Composable
private fun whenLines(details: EventDetails, beginMillis: Long, endMillis: Long, use24Hour: Boolean): Pair<String, String> {
    val zone = if (details.allDay) ZoneOffset.UTC else ZoneId.systemDefault()
    val begin = Instant.ofEpochMilli(beginMillis).atZone(zone)
    val end = Instant.ofEpochMilli(endMillis).atZone(zone)
    val first = formatLongDate(begin.toLocalDate())
    val second = if (details.allDay) {
        // All-day events end at the following midnight.
        val lastDay = if (end.toLocalTime() == LocalTime.MIDNIGHT) end.toLocalDate().minusDays(1) else end.toLocalDate()
        if (lastDay.isAfter(begin.toLocalDate())) stringResource(R.string.all_day_until, formatLongDate(lastDay)) else stringResource(R.string.all_day)
    } else {
        val start = formatEventTime(begin.toLocalTime(), use24Hour)
        val finish = formatEventTime(end.toLocalTime(), use24Hour)
        if (end.toLocalDate() == begin.toLocalDate()) "$start – $finish"
        else "$start – ${formatLongDate(end.toLocalDate())} $finish"
    }
    return first to second
}

@Composable
private fun EventDetailsScreen(eventId: Long, beginMillis: Long, endMillis: Long, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val use24Hour = TesseraTheme.settings.use24Hour(context)
    var details by remember { mutableStateOf<EventDetails?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    // Reloads on every resume so changes made on the edit page show up.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, eventId) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            details = withContext(Dispatchers.IO) { CalendarRepository.loadEventDetails(context, eventId) }
            loaded = true
        }
    }

    val event = details
    Box(modifier = Modifier.fillMaxSize()) {
        TesseraPage(appTitle = stringResource(R.string.app_title),
            title = event?.title ?: if (loaded) stringResource(R.string.not_found) else "",
            titleMaxLines = 3,
            appBar = {
                TesseraAppBarButton(TesseraIcons.Edit, stringResource(R.string.edit), enabled = event != null) {
                    context.startActivity(
                        Intent(context, NewEventActivity::class.java)
                            .putExtra(NewEventActivity.EXTRA_EVENT_ID, eventId),
                    )
                }
                TesseraAppBarButton(TesseraIcons.Delete, stringResource(R.string.delete), enabled = event != null) { confirmDelete = true }
            },
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                if (event == null) {
                    if (loaded) DetailText(stringResource(R.string.gone))
                    return@Column
                }
                // One-off events use their stored times, which stay current after an edit;
                // a repeating event shows the occurrence that was tapped.
                val (begin, end) = if (event.rrule == null && event.dtEnd != null) {
                    event.dtStart to event.dtEnd
                } else {
                    beginMillis to endMillis
                }
                val (dateLine, timeLine) = whenLines(event, begin, end, use24Hour)
                DetailLabel(stringResource(R.string.when_label))
                DetailText(dateLine)
                DetailText(timeLine, secondary = true)

                if (event.location != null) {
                    DetailLabel(stringResource(R.string.location))
                    DetailText(event.location)
                }

                DetailLabel(stringResource(R.string.calendar))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .background(event.color ?: TesseraTheme.colors.accent),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    DetailText(event.calendarName)
                }

                DetailLabel(stringResource(R.string.reminder))
                DetailText(
                    if (event.reminderMinutes.isEmpty()) stringResource(R.string.none)
                    else event.reminderMinutes.joinToString(", ") { reminderLabel(context, it) },
                )

                DetailLabel(stringResource(R.string.occurs))
                DetailText(occursLabel(event.rrule))

                if (event.description != null) {
                    DetailLabel(stringResource(R.string.notes))
                    DetailText(event.description)
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        if (confirmDelete && event != null) {
            TesseraMessageBox(
                title = stringResource(R.string.delete_q),
                message = if (event.rrule != null) {
                    stringResource(R.string.repeats_deleted)
                } else {
                    stringResource(R.string.will_be_deleted, event.title)
                },
                confirmLabel = stringResource(R.string.delete),
                onConfirm = {
                    confirmDelete = false
                    scope.launch {
                        val deleted = withContext(Dispatchers.IO) { CalendarRepository.deleteEvent(context, event.id) }
                        if (deleted) {
                            onClose()
                        } else {
                            Toast.makeText(context, context.getString(R.string.couldnt_delete), Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onCancel = { confirmDelete = false },
            )
        }
    }
}

@Composable
private fun DetailLabel(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 18.dp, bottom = 2.dp),
    )
}

@Composable
private fun DetailText(text: String, secondary: Boolean = false) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontWeight = if (secondary) FontWeight.Light else FontWeight.Normal,
        fontSize = 20.sp,
        color = if (secondary) TesseraTheme.colors.textSecondary else TesseraTheme.colors.textPrimary,
    )
}
