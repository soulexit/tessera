package tessera.calendar

import androidx.compose.ui.res.stringResource
import tessera.controls.TesseraPivot
import tessera.controls.rememberTesseraPivotState
import tessera.controls.TesseraAppBarButton
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraSettings
import tessera.core.TesseraTheme
import tessera.controls.TesseraToggleSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

class CalendarActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            TesseraTheme {
                CalendarScreen()
            }
        }
    }
}

private val PIVOT_TITLES = listOf("today", "calendar", "settings")
private const val PAGE_TODAY = 0
private const val PAGE_CALENDAR = 1
private const val PAGE_SETTINGS = 2


private fun hasCalendarPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
        PackageManager.PERMISSION_GRANTED


private fun openTesseraSettings(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(TesseraSettings.AUTHORITY)
    if (intent != null) {
        context.startActivity(intent)
    } else {
        android.widget.Toast.makeText(context, context.getString(R.string.install_settings), android.widget.Toast.LENGTH_SHORT).show()
    }
}

private fun openEvent(context: Context, event: CalendarEvent) {
    context.startActivity(
        Intent(context, EventDetailsActivity::class.java)
            .putExtra(EventDetailsActivity.EXTRA_EVENT_ID, event.id)
            .putExtra(EventDetailsActivity.EXTRA_BEGIN, event.beginMillis)
            .putExtra(EventDetailsActivity.EXTRA_END, event.endMillis),
    )
}

private fun addEvent(context: Context, date: LocalDate) {
    context.startActivity(
        Intent(context, NewEventActivity::class.java)
            .putExtra(NewEventActivity.EXTRA_DATE, date.toString()),
    )
}

@Composable
fun CalendarScreen() {
    val colors = TesseraTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { CalendarSettings(context) }
    val today = remember { LocalDate.now() }

    var selectedDate by remember { mutableStateOf(today) }
    var currentMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var hasPermission by remember { mutableStateOf(hasCalendarPermission(context)) }
    var refreshKey by remember { mutableStateOf(0) }

    // Shared with every Tessera app; changed in Tessera Settings.
    val use24Hour = TesseraTheme.settings.use24Hour(context)
    var weekStart by remember { mutableStateOf(settings.weekStart) }
    var hiddenCalendars by remember { mutableStateOf(settings.hiddenCalendars) }

    var monthEvents by remember { mutableStateOf<Map<LocalDate, List<CalendarEvent>>>(emptyMap()) }
    var todayEvents by remember { mutableStateOf<List<CalendarEvent>>(emptyList()) }
    var calendars by remember { mutableStateOf<List<DeviceCalendar>>(emptyList()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasPermission = granted }
    val requestPermission = { permissionLauncher.launch(Manifest.permission.READ_CALENDAR) }

    LaunchedEffect(Unit) {
        if (!hasPermission) requestPermission()
    }

    // Reload when returning from the system calendar (e.g. after adding an event).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = hasCalendarPermission(context)
                refreshKey++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(currentMonth, hasPermission, refreshKey, hiddenCalendars) {
        monthEvents = if (hasPermission) {
            withContext(Dispatchers.IO) { CalendarRepository.loadMonth(context, currentMonth) }
        } else {
            emptyMap()
        }
    }

    LaunchedEffect(hasPermission, refreshKey, hiddenCalendars) {
        if (hasPermission) {
            val (todays, all) = withContext(Dispatchers.IO) {
                CalendarRepository.loadMonth(context, YearMonth.from(today))[today].orEmpty() to
                    CalendarRepository.loadCalendars(context)
            }
            todayEvents = todays
            calendars = all
        } else {
            todayEvents = emptyList()
            calendars = emptyList()
        }
    }

    val pivot = rememberTesseraPivotState(PIVOT_TITLES.size)

    TesseraPivot(
        appTitle = stringResource(R.string.app_title),
        titles = listOf(stringResource(R.string.pg_today), stringResource(R.string.pg_calendar), stringResource(R.string.pg_settings)),
        state = pivot,
        // Shown on every page so the layout doesn't jump while swiping the pivot.
        appBar = {
            TesseraAppBarButton(TesseraIcons.Add, stringResource(R.string.new_event)) {
                addEvent(context, if (pivot.currentPage == PAGE_CALENDAR) selectedDate else today)
            }
        },
    ) { page ->
        when (page) {
            PAGE_TODAY -> TodayPage(
                today = today,
                events = todayEvents,
                hasPermission = hasPermission,
                use24Hour = use24Hour,
                onRequestPermission = requestPermission,
                onEventClick = { openEvent(context, it) },
            )
            PAGE_CALENDAR -> MonthPage(
                today = today,
                currentMonth = currentMonth,
                selectedDate = selectedDate,
                events = monthEvents,
                hasPermission = hasPermission,
                use24Hour = use24Hour,
                weekStart = weekStart,
                onMonthChange = { month ->
                    currentMonth = month
                    selectedDate = if (month == YearMonth.from(today)) today else month.atDay(1)
                },
                onDateSelected = { selectedDate = it },
                onRequestPermission = requestPermission,
                onEventClick = { openEvent(context, it) },
            )
            PAGE_SETTINGS -> SettingsPage(
                use24Hour = use24Hour,
                weekStartsSunday = weekStart == DayOfWeek.SUNDAY,
                calendars = calendars,
                hiddenCalendars = hiddenCalendars,
                hasPermission = hasPermission,
                onOpenTesseraSettings = { openTesseraSettings(context) },
                onWeekStartsSundayChange = {
                    settings.weekStartsSunday = it
                    weekStart = settings.weekStart
                },
                onCalendarVisibilityChange = { id, visible ->
                    val updated = if (visible) hiddenCalendars - id else hiddenCalendars + id
                    settings.hiddenCalendars = updated
                    hiddenCalendars = updated
                },
                onRequestPermission = requestPermission,
            )
        }
    }
}

@Composable
private fun TodayPage(
    today: LocalDate,
    events: List<CalendarEvent>,
    hasPermission: Boolean,
    use24Hour: Boolean,
    onRequestPermission: () -> Unit,
    onEventClick: (CalendarEvent) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        val dayName = today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).lowercase()
        val monthName = today.month.getDisplayName(TextStyle.FULL, Locale.getDefault()).lowercase()
        Text(
            text = "$dayName, ${today.dayOfMonth} $monthName",
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 20.sp,
            color = TesseraTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        EventList(
            events = events,
            hasPermission = hasPermission,
            use24Hour = use24Hour,
            emptyText = stringResource(R.string.no_events_today),
            onRequestPermission = onRequestPermission,
            onEventClick = onEventClick,
        )
    }
}

@Composable
private fun MonthPage(
    today: LocalDate,
    currentMonth: YearMonth,
    selectedDate: LocalDate,
    events: Map<LocalDate, List<CalendarEvent>>,
    hasPermission: Boolean,
    use24Hour: Boolean,
    weekStart: DayOfWeek,
    onMonthChange: (YearMonth) -> Unit,
    onDateSelected: (LocalDate) -> Unit,
    onRequestPermission: () -> Unit,
    onEventClick: (CalendarEvent) -> Unit,
) {
    val accent = TesseraTheme.colors.accent
    val weekDays = remember(weekStart) { (0L until 7L).map { weekStart.plus(it) } }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                painter = painterResource(TesseraIcons.Back),
                contentDescription = stringResource(R.string.prev_month),
                tint = TesseraTheme.colors.textSecondary,
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onMonthChange(currentMonth.minusMonths(1)) },
            )
            Text(
                text = "${currentMonth.month.getDisplayName(TextStyle.FULL, Locale.getDefault()).lowercase()} ${currentMonth.year}",
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 18.sp,
                color = TesseraTheme.colors.textPrimary,
            )
            Icon(
                painter = painterResource(TesseraIcons.Back),
                contentDescription = stringResource(R.string.next_month),
                tint = TesseraTheme.colors.textSecondary,
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onMonthChange(currentMonth.plusMonths(1)) }
                    .graphicsLayer { rotationZ = 180f },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
        ) {
            weekDays.forEach { day ->
                Text(
                    text = day.getDisplayName(TextStyle.SHORT, Locale.getDefault()).lowercase(),
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    color = TesseraTheme.colors.textTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        MonthGrid(
            yearMonth = currentMonth,
            today = today,
            selectedDate = selectedDate,
            eventsMap = events,
            accentColor = accent,
            weekStart = weekStart,
            onDateSelected = onDateSelected,
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = formatDayHeader(selectedDate, today),
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 20.sp,
            color = TesseraTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(modifier = Modifier.height(8.dp))

        EventList(
            events = events[selectedDate].orEmpty(),
            hasPermission = hasPermission,
            use24Hour = use24Hour,
            emptyText = stringResource(R.string.no_events),
            onRequestPermission = onRequestPermission,
            onEventClick = onEventClick,
        )
    }
}

@Composable
private fun ColumnScope.EventList(
    events: List<CalendarEvent>,
    hasPermission: Boolean,
    use24Hour: Boolean,
    emptyText: String,
    onRequestPermission: () -> Unit,
    onEventClick: (CalendarEvent) -> Unit,
) {
    val accent = TesseraTheme.colors.accent
    when {
        !hasPermission -> CenteredMessage {
            Text(
                text = stringResource(R.string.allow_access),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 18.sp,
                color = accent,
                modifier = Modifier
                    .clickable { onRequestPermission() }
                    .padding(12.dp),
            )
        }
        events.isEmpty() -> CenteredMessage {
            Text(
                text = emptyText,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = 18.sp,
                color = TesseraTheme.colors.textTertiary,
            )
        }
        else -> LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp),
        ) {
            items(events, key = { "${it.id}_${it.beginMillis}" }) { event ->
                EventRow(event, accent, use24Hour) { onEventClick(event) }
            }
        }
    }
}

@Composable
private fun ColumnScope.CenteredMessage(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun SettingsPage(
    use24Hour: Boolean,
    weekStartsSunday: Boolean,
    calendars: List<DeviceCalendar>,
    hiddenCalendars: Set<Long>,
    hasPermission: Boolean,
    onOpenTesseraSettings: () -> Unit,
    onWeekStartsSundayChange: (Boolean) -> Unit,
    onCalendarVisibilityChange: (Long, Boolean) -> Unit,
    onRequestPermission: () -> Unit,
) {
    val accent = TesseraTheme.colors.accent
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenTesseraSettings() }
                    .padding(vertical = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.clock),
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 18.sp,
                    color = TesseraTheme.colors.textPrimary,
                )
                Text(
                    text = stringResource(if (use24Hour) R.string.h24_note else R.string.h12_note),
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 16.sp,
                    color = accent,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        item {
            SettingToggle(stringResource(R.string.week_sunday), weekStartsSunday, onWeekStartsSundayChange)
        }
        item {
            Text(
                text = stringResource(R.string.calendars),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = 26.sp,
                color = TesseraTheme.colors.textPrimary,
                modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
            )
        }
        if (!hasPermission) {
            item {
                Text(
                    text = stringResource(R.string.allow_access),
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 18.sp,
                    color = accent,
                    modifier = Modifier
                        .clickable { onRequestPermission() }
                        .padding(vertical = 12.dp),
                )
            }
        }
        items(calendars, key = { it.id }) { calendar ->
            val visible = calendar.id !in hiddenCalendars
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(calendar.color ?: accent),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = calendar.name,
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 18.sp,
                        color = TesseraTheme.colors.textPrimary,
                    )
                    if (calendar.account.isNotEmpty() && calendar.account != calendar.name) {
                        Text(
                            text = calendar.account,
                            fontFamily = TesseraFontFamily,
                            fontWeight = FontWeight.Light,
                            fontSize = 14.sp,
                            color = TesseraTheme.colors.textTertiary,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                TesseraToggleSwitch(
                    checked = visible,
                    onCheckedChange = { onCalendarVisibilityChange(calendar.id, it) },
                )
            }
        }
    }
}

@Composable
private fun SettingToggle(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Column(modifier = Modifier.padding(vertical = 12.dp)) {
        Text(
            text = title,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 18.sp,
            color = TesseraTheme.colors.textPrimary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(if (checked) R.string.on else R.string.off),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                color = TesseraTheme.colors.textSecondary,
            )
            TesseraToggleSwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun MonthGrid(
    yearMonth: YearMonth,
    today: LocalDate,
    selectedDate: LocalDate,
    eventsMap: Map<LocalDate, List<CalendarEvent>>,
    accentColor: Color,
    weekStart: DayOfWeek,
    onDateSelected: (LocalDate) -> Unit,
) {
    val firstOfMonth = yearMonth.atDay(1)
    val leadingBlanks = (firstOfMonth.dayOfWeek.value - weekStart.value + 7) % 7
    val cells = mutableListOf<LocalDate?>()
    repeat(leadingBlanks) { cells.add(null) }
    for (day in 1..yearMonth.lengthOfMonth()) cells.add(yearMonth.atDay(day))
    while (cells.size % 7 != 0) cells.add(null)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
    ) {
        cells.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .then(if (date != null) Modifier.clickable { onDateSelected(date) } else Modifier)
                            .then(
                                when (date) {
                                    selectedDate -> Modifier.background(accentColor)
                                    today -> Modifier.background(TesseraTheme.colors.control)
                                    else -> Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (date != null) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = date.dayOfMonth.toString(),
                                    fontFamily = TesseraFontFamily,
                                    fontWeight = if (date == today || date == selectedDate) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 14.sp,
                                    color = if (date == selectedDate) TesseraTheme.colors.textOnAccent else TesseraTheme.colors.textPrimary,
                                )
                                if (eventsMap.containsKey(date)) {
                                    Box(
                                        modifier = Modifier
                                            .size(4.dp)
                                            .background(if (date == selectedDate) TesseraTheme.colors.textOnAccent else accentColor),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventRow(event: CalendarEvent, accentColor: Color, use24Hour: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.width(64.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = if (event.allDay) stringResource(R.string.all_day) else formatEventTime(event.startTime, use24Hour),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                color = TesseraTheme.colors.textTertiary,
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Box(
            modifier = Modifier
                .width(3.dp)
                .height(40.dp)
                .background(event.color ?: accentColor),
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = event.title,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                color = TesseraTheme.colors.textPrimary,
            )
            if (event.location != null) {
                Text(
                    text = event.location,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 14.sp,
                    color = TesseraTheme.colors.textTertiary,
                )
            }
            if (!event.allDay) {
                Text(
                    text = "${formatEventTime(event.startTime, use24Hour)} – ${formatEventTime(event.endTime, use24Hour)}",
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 13.sp,
                    color = TesseraTheme.colors.textTertiary,
                )
            }
        }
    }
}

@Composable
private fun formatDayHeader(date: LocalDate, today: LocalDate): String {
    return when (date) {
        today -> stringResource(R.string.pg_today)
        today.plusDays(1) -> stringResource(R.string.tomorrow)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> {
            val dayName = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).lowercase()
            val monthName = date.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()).lowercase()
            "$dayName, ${date.dayOfMonth} $monthName"
        }
    }
}
