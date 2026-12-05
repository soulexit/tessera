package tessera.clock

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraListPickerPage
import tessera.controls.TesseraSoundPickerPage
import tessera.controls.TesseraOption
import tessera.controls.TesseraPage
import tessera.controls.TesseraPickerField
import tessera.controls.TesseraPivot
import tessera.controls.TesseraScrollWheel
import tessera.controls.TesseraTextField
import tessera.controls.TesseraTimePickerPage
import tessera.controls.TesseraToggleSwitch
import tessera.controls.TesseraWheelCell
import tessera.controls.rememberTesseraPivotState
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Clock & Alarms: Windows Phone 8.1's alarms, with Windows 10 Mobile's timer and stopwatch. */
class ClockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TesseraTheme {
                ClockApp()
            }
        }
    }
}

private const val APP_TITLE = "CLOCK & ALARMS"

@Composable
private fun ClockApp() {
    val context = LocalContext.current
    // Alarms ring through a notification, which Android 13+ asks permission for.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    BackHandler(enabled = editing != null) { editing = null }

    // While an alarm rings, opening the app goes to its ringing page.
    val ringing by RingService.ringing.collectAsState()
    LaunchedEffect(ringing != null) {
        if (ringing != null) context.startActivity(Intent(context, RingActivity::class.java))
    }
    // Ringing turns a one-time alarm off, and the timer's notification can pause or reset it:
    // read everything again whenever the app comes back, and when a ring ends.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumed++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(resumed, ringing) { revision++ }

    // Kept above the full-screen pages, so closing one returns to the same pivot page.
    val pivot = rememberTesseraPivotState(4)

    editing?.let { id ->
        AlarmEditor(id, onDone = { editing = null; revision++ })
        return
    }

    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = picking != null) { picking = null }
    picking?.let { name ->
        ClockSettingPicker(ClockSetting.valueOf(name), APP_TITLE, onDone = { picking = null; revision++ })
        return
    }

    val timer = remember { TimerStore(context) }
    val stopwatch = remember { StopwatchStore(context) }
    // Bumped by the app bar buttons, so the pages read their stores again.
    var timerRevision by remember { mutableIntStateOf(0) }
    var stopwatchRevision by remember { mutableIntStateOf(0) }
    var timerChoice by remember { mutableLongStateOf(timer.durationMs()) }
    LaunchedEffect(revision) { timerRevision++; stopwatchRevision++ }

    TesseraPivot(
        appTitle = APP_TITLE,
        titles = listOf(stringResource(R.string.pg_alarms), stringResource(R.string.pg_timer), stringResource(R.string.pg_stopwatch), stringResource(R.string.pg_settings)),
        state = pivot,
        header = { ClockHeader() },
        appBar = {
            when (pivot.currentPage) {
                0 -> TesseraAppBarButton(TesseraIcons.Add, stringResource(R.string.new_item)) { editing = AlarmStore.NEW }
                1 -> {
                    timerRevision.let { }
                    when {
                        timer.endsAt() != null -> TesseraAppBarButton(TesseraIcons.Pause, stringResource(R.string.pause)) { timer.pause(); timerRevision++ }
                        timer.pausedLeftMs() != null -> TesseraAppBarButton(TesseraIcons.Play, stringResource(R.string.resume)) { timer.resume(); timerRevision++ }
                        else -> TesseraAppBarButton(TesseraIcons.Play, stringResource(R.string.start), enabled = timerChoice > 0) {
                            timer.start(timerChoice); timerRevision++
                        }
                    }
                    TesseraAppBarButton(TesseraIcons.Reset, stringResource(R.string.reset)) { timer.reset(); timerRevision++ }
                }
                3 -> Unit
                else -> {
                    stopwatchRevision.let { }
                    if (stopwatch.runningSince() != null) {
                        TesseraAppBarButton(TesseraIcons.Pause, stringResource(R.string.pause)) { stopwatch.stop(); stopwatchRevision++ }
                        TesseraAppBarButton(TesseraIcons.Flag, stringResource(R.string.lap)) { stopwatch.lap(); stopwatchRevision++ }
                    } else {
                        TesseraAppBarButton(TesseraIcons.Play, stringResource(R.string.start)) { stopwatch.start(); stopwatchRevision++ }
                        TesseraAppBarButton(TesseraIcons.Reset, stringResource(R.string.reset)) { stopwatch.reset(); stopwatchRevision++ }
                    }
                }
            }
        },
    ) { page ->
        when (page) {
            0 -> AlarmsPage(revision, onEdit = { editing = it }, onChanged = { revision++ })
            1 -> TimerPage(timer, timerRevision, onChoose = { timerChoice = it })
            2 -> StopwatchPage(stopwatch, stopwatchRevision)
            else -> ClockSettingsPage(revision, onPick = { picking = it.name })
        }
    }
}

/** The time now, big, and today's full date in the accent colour, above the pivots. */
@Composable
private fun ClockHeader() {
    val context = LocalContext.current
    val use24Hour = TesseraTheme.settings.use24Hour(context)
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = LocalDateTime.now()
        }
    }
    val locale = Locale.getDefault()
    val date = remember(now.toLocalDate(), locale) {
        now.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMMy"), locale))
            .lowercase(locale)
    }
    Text(
        text = timeText(context, now.toLocalTime(), use24Hour),
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 64.sp,
        color = TesseraTheme.colors.textPrimary,
    )
    Text(
        text = date,
        fontFamily = TesseraFontFamily,
        fontSize = 18.sp,
        color = TesseraTheme.colors.accent,
    )
}

@Composable
private fun AlarmsPage(revision: Int, onEdit: (Int) -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val store = remember { AlarmStore(context) }
    val alarms = remember(revision) { store.all() }
    val use24Hour = TesseraTheme.settings.use24Hour(context)

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        FullScreenAlarmNotice()
        if (alarms.isEmpty()) {
            Text(
                text = stringResource(R.string.no_alarms),
                fontFamily = TesseraFontFamily,
                fontSize = 18.sp,
                color = TesseraTheme.colors.textTertiary,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        LazyColumn {
            items(alarms, key = { it.id }) { alarm ->
                val on = alarm.enabled
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEdit(alarm.id) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = timeText(context, alarm.time, use24Hour),
                            fontFamily = TesseraFontFamily,
                            fontWeight = FontWeight.Light,
                            fontSize = 40.sp,
                            color = if (on) TesseraTheme.colors.textPrimary else TesseraTheme.colors.textTertiary,
                        )
                        Text(
                            text = listOf(alarm.name.ifBlank { stringResource(R.string.alarm) }, daysText(context, alarm.days)).joinToString(" · "),
                            fontFamily = TesseraFontFamily,
                            fontSize = 15.sp,
                            color = if (on) TesseraTheme.colors.textSecondary else TesseraTheme.colors.textTertiary,
                        )
                    }
                    TesseraToggleSwitch(checked = on, onCheckedChange = { checked ->
                        val saved = store.save(alarm.copy(enabled = checked))
                        AlarmScheduler.schedule(context, saved)
                        if (checked) toastTimeLeft(context, saved)
                        onChanged()
                    })
                }
            }
        }
    }
}

// Android 14 lets the user turn off alarms' full-screen page; without it they only show as a notification.
@Composable
private fun FullScreenAlarmNotice() {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT < 34) return
    val allowed = remember { context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent() }
    if (allowed) return
    Text(
        text = stringResource(R.string.lock_screen_note),
        fontFamily = TesseraFontFamily,
        fontSize = 15.sp,
        color = TesseraTheme.colors.accent,
        modifier = Modifier
            .padding(bottom = 8.dp)
            .clickable {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")),
                )
            },
    )
}

@Composable
private fun TimerPage(timer: TimerStore, revision: Int, onChoose: (Long) -> Unit) {
    val endsAt = remember(revision) { timer.endsAt() }
    val pausedLeft = remember(revision) { timer.pausedLeftMs() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt) {
        while (endsAt != null) {
            now = System.currentTimeMillis()
            delay(200)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (endsAt == null && pausedLeft == null) {
            // Choosing a length: hours, minutes and seconds wheels.
            val start = remember { timer.durationMs() / 1000 }
            var h by remember { mutableIntStateOf((start / 3600).toInt()) }
            var m by remember { mutableIntStateOf((start % 3600 / 60).toInt()) }
            var s by remember { mutableIntStateOf((start % 60).toInt()) }
            LaunchedEffect(h, m, s) { onChoose((h * 3600L + m * 60L + s) * 1000) }
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TesseraScrollWheel(24, h, { h = it }, Modifier.weight(1f)) { i, sel -> TesseraWheelCell("%02d".format(i), stringResource(R.string.hours), sel) }
                TesseraScrollWheel(60, m, { m = it }, Modifier.weight(1f)) { i, sel -> TesseraWheelCell("%02d".format(i), stringResource(R.string.minutes), sel) }
                TesseraScrollWheel(60, s, { s = it }, Modifier.weight(1f)) { i, sel -> TesseraWheelCell("%02d".format(i), stringResource(R.string.seconds), sel) }
            }
        } else {
            val left = endsAt?.let { (it - now).coerceAtLeast(0) } ?: pausedLeft ?: 0
            BigTime(durationText(left))
            Text(
                text = if (endsAt != null) stringResource(R.string.running) else stringResource(R.string.paused),
                fontFamily = TesseraFontFamily,
                fontSize = 18.sp,
                color = TesseraTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun StopwatchPage(stopwatch: StopwatchStore, revision: Int) {
    val since = remember(revision) { stopwatch.runningSince() }
    val laps = remember(revision) { stopwatch.laps() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (since != null) {
            now = System.currentTimeMillis()
            delay(30)
        }
    }
    val elapsed = remember(revision, now) { stopwatch.elapsedMs(now) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        BigTime(stopwatchText(elapsed))
        LazyColumn(Modifier.padding(top = 12.dp)) {
            items(laps.indices.reversed().toList()) { i ->
                val split = laps[i] - (laps.getOrNull(i - 1) ?: 0)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    LapText(stringResource(R.string.lap_n, i + 1), Modifier.weight(1f), TesseraTheme.colors.textSecondary)
                    LapText(stopwatchText(split), Modifier.weight(1f), TesseraTheme.colors.textPrimary)
                    LapText(stopwatchText(laps[i]), Modifier.weight(1f), TesseraTheme.colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun BigTime(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 64.sp,
        color = TesseraTheme.colors.textPrimary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun LapText(text: String, modifier: Modifier, color: androidx.compose.ui.graphics.Color) {
    Text(text = text, fontFamily = TesseraFontFamily, fontSize = 18.sp, color = color, modifier = modifier)
}

/** New or existing alarm: time, name, days, sound and snooze, like Windows Phone's alarm page. */
@Composable
private fun AlarmEditor(id: Int, onDone: () -> Unit) {
    val context = LocalContext.current
    val store = remember { AlarmStore(context) }
    val original = remember { store.get(id) ?: Alarm(AlarmStore.NEW, LocalTime.now().withSecond(0).withNano(0), snoozeMinutes = ClockPrefs(context).snoozeMinutes) }
    var alarm by remember { mutableStateOf(original) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = picking != null) { picking = null }
    val use24Hour = TesseraTheme.settings.use24Hour(context)
    val sounds by produceSounds(context)

    when (picking) {
        "time" -> {
            TesseraTimePickerPage(
                appTitle = APP_TITLE,
                initial = alarm.time,
                use24Hour = use24Hour,
                onDone = { alarm = alarm.copy(time = it); picking = null },
                onCancel = { picking = null },
            )
            return
        }
        "sound" -> {
            var chosen by rememberSaveable { mutableStateOf(alarm.sound.orEmpty()) }
            val file = rememberSoundFilePicker(context) { chosen = it }
            TesseraSoundPickerPage(
                appTitle = APP_TITLE,
                title = stringResource(R.string.sound),
                sounds = soundOptions(context, sounds, chosen, stringResource(R.string.default_label)),
                selected = chosen,
                onSelect = { if (it == CHOOSE_FILE) file.launch(arrayOf("audio/*")) else chosen = it },
                onSave = { alarm = alarm.copy(sound = chosen.ifEmpty { null }); picking = null },
                onCancel = { picking = null },
                // "default" plays the sound alarms use when none is chosen.
                previewUri = { value -> alarmPreviewUri(value.ifEmpty { ClockPrefs(context).alarmSound.orEmpty() }) },
                usage = android.media.AudioAttributes.USAGE_ALARM,
            )
            return
        }
        "snooze" -> {
            TesseraListPickerPage(
                appTitle = APP_TITLE,
                title = stringResource(R.string.snooze),
                options = listOf(5, 10, 15, 20, 30, 60).map { TesseraOption(stringResource(R.string.minutes_n, it), it) },
                selected = alarm.snoozeMinutes,
                onSelect = { alarm = alarm.copy(snoozeMinutes = it); picking = null },
            )
            return
        }
    }

    TesseraPage(
        appTitle = APP_TITLE,
        title = stringResource(if (original.id == AlarmStore.NEW) R.string.new_alarm else R.string.edit_alarm),
        appBar = {
            TesseraAppBarButton(TesseraIcons.Check, stringResource(R.string.save)) {
                val saved = store.save(alarm.copy(enabled = true))
                AlarmScheduler.schedule(context, saved)
                toastTimeLeft(context, saved)
                onDone()
            }
            if (original.id != AlarmStore.NEW) {
                TesseraAppBarButton(TesseraIcons.Delete, stringResource(R.string.delete)) {
                    AlarmScheduler.cancel(context, original.id)
                    store.delete(original.id)
                    onDone()
                }
            }
            TesseraAppBarButton(TesseraIcons.Close, stringResource(R.string.cancel)) { onDone() }
        },
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Label(stringResource(R.string.time))
            TesseraPickerField(timeText(context, alarm.time, use24Hour), { picking = "time" })
            Label(stringResource(R.string.name))
            TesseraTextField(alarm.name, { alarm = alarm.copy(name = it) })
            Label(stringResource(R.string.repeats))
            DayPicker(alarm.days) { alarm = alarm.copy(days = it) }
            Text(
                text = daysText(context, alarm.days),
                fontFamily = TesseraFontFamily,
                fontSize = 15.sp,
                color = TesseraTheme.colors.textSecondary,
                modifier = Modifier.padding(top = 6.dp),
            )
            Label(stringResource(R.string.sound))
            TesseraPickerField(soundName(context, sounds, alarm.sound, stringResource(R.string.default_label)), { picking = "sound" })
            Label(stringResource(R.string.snooze))
            TesseraPickerField("${alarm.snoozeMinutes} minutes", { picking = "snooze" })
            Spacer(Modifier.height(24.dp))
        }
    }
}

// Seven squares, one per day, in the order the user's region starts its week; accent when chosen.
@Composable
private fun DayPicker(days: Set<DayOfWeek>, onChange: (Set<DayOfWeek>) -> Unit) {
    val context = LocalContext.current
    val first = ClockPrefs(context).firstDayOfWeek()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (0L until 7L).map { first.plus(it) }.forEach { day ->
            val on = day in days
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .background(if (on) TesseraTheme.colors.accent else TesseraTheme.colors.control)
                    .clickable { onChange(if (on) days - day else days + day) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = day.getDisplayName(TextStyle.SHORT, Locale.getDefault()).lowercase(Locale.getDefault()),
                    fontFamily = TesseraFontFamily,
                    fontSize = 14.sp,
                    color = if (on) TesseraTheme.colors.textOnAccent else TesseraTheme.colors.textPrimary,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.Label(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontSize = 14.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

// The phone's alarm sounds, as (name, uri); "" is the default.
@Composable
internal fun produceSounds(context: Context) = androidx.compose.runtime.produceState(listOf("default" to "")) {
    value = withContext(Dispatchers.IO) {
        val manager = RingtoneManager(context).apply { setType(RingtoneManager.TYPE_ALARM) }
        val list = mutableListOf("default" to "")
        runCatching {
            manager.cursor.use { c ->
                while (c.moveToNext()) {
                    list += c.getString(RingtoneManager.TITLE_COLUMN_INDEX) to manager.getRingtoneUri(c.position).toString()
                }
            }
        }
        list
    }
}

/** "once", "every day", "weekdays", "weekends", or short day names. */
private fun daysText(context: Context, days: Set<DayOfWeek>): String {
    val weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    return when {
        days.isEmpty() -> context.tr(R.string.once)
        days.size == 7 -> context.tr(R.string.every_day)
        days == DayOfWeek.entries.toSet() - weekend -> context.tr(R.string.weekdays)
        days == weekend -> context.tr(R.string.weekends)
        else -> {
            val first = ClockPrefs(context).firstDayOfWeek()
            (0L until 7L).map { first.plus(it) }.filter { it in days }
                .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()).lowercase(Locale.getDefault()) }
        }
    }
}

// "alarm set for 7 hours and 12 minutes from now", as phones say.
private fun toastTimeLeft(context: Context, alarm: Alarm) {
    val next = alarm.nextRing() ?: return
    val left = Duration.between(LocalDateTime.now(), next)
    val hours = left.toHours()
    val minutes = left.toMinutes() % 60 + if (left.seconds % 60 > 0) 1 else 0
    val parts = listOfNotNull(
        hours.takeIf { it > 0 }?.let { if (it == 1L) context.tr(R.string.hour_1) else context.tr(R.string.hours_n, it.toInt()) },
        minutes.takeIf { it > 0 }?.let { if (it == 1L) context.tr(R.string.minute_1) else context.tr(R.string.minutes_n, it.toInt()) },
    )
    Toast.makeText(context, context.tr(R.string.alarm_set, parts.joinToString(context.tr(R.string.and)).ifEmpty { context.tr(R.string.less_minute) }), Toast.LENGTH_SHORT).show()
}
