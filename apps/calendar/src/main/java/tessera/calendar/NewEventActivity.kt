package tessera.calendar

import androidx.compose.ui.res.stringResource
import tessera.controls.TesseraPage
import tessera.controls.TesseraOption
import tessera.controls.TesseraListPickerPage
import tessera.controls.TesseraDatePickerPage
import tessera.controls.TesseraTimePickerPage
import tessera.controls.TesseraAppBarButton
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.controls.TesseraPickerField
import tessera.controls.TesseraTextField
import tessera.core.TesseraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

class NewEventActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val date = intent.getStringExtra(EXTRA_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: LocalDate.now()
        val editEventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L).takeIf { it >= 0 }

        setContent {
            TesseraTheme {
                NewEventScreen(initialDate = date, editEventId = editEventId, onClose = { finish() })
            }
        }
    }

    companion object {
        const val EXTRA_DATE = "date"
        const val EXTRA_EVENT_ID = "event_id"
    }
}

private fun durationChoices(context: Context) = listOf<TesseraOption<Int?>>(
    TesseraOption(context.tr(R.string.m30), 30),
    TesseraOption(context.tr(R.string.h1), 60),
    TesseraOption(context.tr(R.string.h1_5), 90),
    TesseraOption(context.tr(R.string.h2), 120),
    TesseraOption(context.tr(R.string.h3), 180),
    TesseraOption(context.tr(R.string.all_day), null),
)

private fun reminderChoices(context: Context) = listOf<TesseraOption<Int?>>(
    TesseraOption(context.tr(R.string.none), null),
    TesseraOption(context.tr(R.string.at_start), 0),
    TesseraOption(context.tr(R.string.m5), 5),
    TesseraOption(context.tr(R.string.m15), 15),
    TesseraOption(context.tr(R.string.m30), 30),
    TesseraOption(context.tr(R.string.h1), 60),
    TesseraOption(context.tr(R.string.d1), 24 * 60),
)

private fun occursChoices(context: Context) = listOf<TesseraOption<String?>>(
    TesseraOption(context.tr(R.string.once), null),
    TesseraOption(context.tr(R.string.every_day), "FREQ=DAILY"),
    TesseraOption(context.tr(R.string.every_week), "FREQ=WEEKLY"),
    TesseraOption(context.tr(R.string.every_month), "FREQ=MONTHLY"),
    TesseraOption(context.tr(R.string.every_year), "FREQ=YEARLY"),
)

private enum class Picker { CALENDAR, DATE, TIME, DURATION, REMINDER, OCCURS }

private fun canWriteCalendar(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
        PackageManager.PERMISSION_GRANTED

private fun defaultStartTime(date: LocalDate): LocalTime {
    if (date != LocalDate.now()) return LocalTime.of(9, 0)
    val nextHour = LocalTime.now().hour + 1
    return if (nextHour > 23) LocalTime.of(23, 0) else LocalTime.of(nextHour, 0)
}

// Existing events can hold values outside our preset lists; keep them selectable as-is.
private fun durationOption(context: Context, minutes: Int?): TesseraOption<Int?> =
    durationChoices(context).firstOrNull { it.value == minutes }
        ?: TesseraOption(if (minutes!! % 60 == 0) context.tr(R.string.hours_n, minutes / 60) else context.tr(R.string.minutes_n, minutes), minutes)

private fun reminderOption(context: Context, minutes: Int?): TesseraOption<Int?> =
    reminderChoices(context).firstOrNull { it.value == minutes } ?: TesseraOption(context.tr(R.string.minutes_n, minutes ?: 0), minutes)

private fun occursOption(context: Context, rrule: String?): TesseraOption<String?> =
    occursChoices(context).firstOrNull { it.value == rrule } ?: TesseraOption(context.tr(R.string.custom_unchanged), rrule)

@Composable
private fun NewEventScreen(initialDate: LocalDate, editEventId: Long?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { CalendarSettings(context) }
    val use24Hour = TesseraTheme.settings.use24Hour(context)
    val formScroll = rememberScrollState()
    val durations = remember(context) { durationChoices(context) }
    val reminders = remember(context) { reminderChoices(context) }
    val occurrences = remember(context) { occursChoices(context) }

    var title by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(initialDate) }
    var time by remember { mutableStateOf(defaultStartTime(initialDate)) }
    var duration by remember { mutableStateOf(durations[1]) }
    var reminder by remember { mutableStateOf(reminders[3]) }
    var occurs by remember { mutableStateOf(occurrences[0]) }
    var calendars by remember { mutableStateOf<List<DeviceCalendar>>(emptyList()) }
    var calendarId by remember { mutableStateOf<Long?>(null) }
    var hasPermission by remember { mutableStateOf(canWriteCalendar(context)) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    var saving by remember { mutableStateOf(false) }
    val isEdit = editEventId != null
    var loaded by remember { mutableStateOf(!isEdit) }
    var originalReminder by remember { mutableStateOf<Int?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { hasPermission = canWriteCalendar(context) }
    val requestPermission = {
        permissionLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) requestPermission()
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            calendars = withContext(Dispatchers.IO) {
                CalendarRepository.loadCalendars(context, writableOnly = true)
            }
            if (editEventId == null) {
                calendarId = calendars.firstOrNull { it.id == settings.lastCalendarId }?.id
                    ?: calendars.firstOrNull()?.id
                return@LaunchedEffect
            }
            val existing = withContext(Dispatchers.IO) {
                CalendarRepository.loadEventForEdit(context, editEventId)
            }
            if (existing == null) {
                Toast.makeText(context, context.getString(R.string.gone_toast), Toast.LENGTH_SHORT).show()
                onClose()
                return@LaunchedEffect
            }
            calendarId = existing.calendarId
            title = existing.title
            location = existing.location
            date = existing.date
            time = existing.time
            duration = durationOption(context, existing.durationMinutes)
            reminder = reminderOption(context, existing.reminderMinutes)
            originalReminder = existing.reminderMinutes
            occurs = occursOption(context, existing.rrule)
            loaded = true
        }
    }

    BackHandler(enabled = picker != null) { picker = null }

    fun save() {
        val targetCalendar = calendarId ?: return
        saving = true
        val event = NewEvent(
            calendarId = targetCalendar,
            title = title.trim(),
            location = location.trim(),
            date = date,
            time = time,
            durationMinutes = duration.value,
            reminderMinutes = reminder.value,
            rrule = occurs.value,
        )
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                if (editEventId != null) {
                    CalendarRepository.updateEvent(
                        context, editEventId, event, replaceReminders = reminder.value != originalReminder,
                    )
                } else {
                    CalendarRepository.insertEvent(context, event)
                }
            }
            if (saved) {
                settings.lastCalendarId = targetCalendar
                onClose()
            } else {
                saving = false
                Toast.makeText(context, context.getString(R.string.couldnt_save), Toast.LENGTH_SHORT).show()
            }
        }
    }

    when (picker) {
        null -> TesseraPage(appTitle = stringResource(R.string.app_title),
            title = stringResource(if (isEdit) R.string.edit_appt else R.string.new_appt),
            appBar = {
                TesseraAppBarButton(TesseraIcons.Check, stringResource(R.string.save), enabled = !saving && loaded && calendarId != null) { save() }
                TesseraAppBarButton(TesseraIcons.Close, stringResource(R.string.cancel)) { onClose() }
            },
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(formScroll)
                    .padding(horizontal = 16.dp),
            ) {
                if (!hasPermission) {
                    Text(
                        text = stringResource(R.string.allow_access),
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 18.sp,
                        color = TesseraTheme.colors.accent,
                        modifier = Modifier
                            .clickable { requestPermission() }
                            .padding(vertical = 8.dp),
                    )
                }
                FieldLabel(stringResource(R.string.subject))
                TesseraTextField(title, { title = it })
                FieldLabel(stringResource(R.string.location))
                TesseraTextField(location, { location = it })
                FieldLabel(stringResource(R.string.calendar))
                TesseraPickerField(
                    value = calendars.firstOrNull { it.id == calendarId }?.name ?: stringResource(R.string.no_calendar),
                    onClick = { if (!isEdit && calendars.isNotEmpty()) picker = Picker.CALENDAR },
                )
                FieldLabel(stringResource(R.string.when_label))
                TesseraPickerField(formatLongDate(date), { picker = Picker.DATE })
                if (duration.value != null) {
                    FieldLabel(stringResource(R.string.time))
                    TesseraPickerField(formatEventTime(time, use24Hour), { picker = Picker.TIME })
                }
                FieldLabel(stringResource(R.string.how_long))
                TesseraPickerField(duration.label, { picker = Picker.DURATION })
                FieldLabel(stringResource(R.string.reminder))
                TesseraPickerField(reminder.label, { picker = Picker.REMINDER })
                FieldLabel(stringResource(R.string.occurs))
                TesseraPickerField(occurs.label, { picker = Picker.OCCURS })
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
        Picker.CALENDAR -> TesseraListPickerPage(
            appTitle = stringResource(R.string.app_title),
            title = stringResource(R.string.choose_calendar),
            options = calendars.map { TesseraOption<Long?>(it.name, it.id) },
            selected = calendarId,
            onSelect = { calendarId = it; picker = null },
        )
        Picker.DURATION -> TesseraListPickerPage(
            appTitle = stringResource(R.string.app_title),
            title = stringResource(R.string.how_long),
            options = durations,
            selected = duration.value,
            onSelect = { value -> duration = durations.first { it.value == value }; picker = null },
        )
        Picker.REMINDER -> TesseraListPickerPage(
            appTitle = stringResource(R.string.app_title),
            title = stringResource(R.string.reminder),
            options = reminders,
            selected = reminder.value,
            onSelect = { value -> reminder = reminders.first { it.value == value }; picker = null },
        )
        Picker.OCCURS -> TesseraListPickerPage(
            appTitle = stringResource(R.string.app_title),
            title = stringResource(R.string.occurs),
            options = occurrences,
            selected = occurs.value,
            onSelect = { value -> occurs = occurrences.first { it.value == value }; picker = null },
        )
        Picker.DATE -> TesseraDatePickerPage(
            appTitle = stringResource(R.string.app_title),
            initial = date,
            onDone = { date = it; picker = null },
            onCancel = { picker = null },
        )
        Picker.TIME -> TesseraTimePickerPage(
            appTitle = stringResource(R.string.app_title),
            initial = time,
            use24Hour = use24Hour,
            onDone = { time = it; picker = null },
            onCancel = { picker = null },
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
    )
}
