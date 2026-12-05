package tessera.weather.app

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraListPickerPage
import tessera.controls.TesseraMessageBox
import tessera.controls.TesseraOption
import tessera.controls.TesseraPage
import tessera.controls.TesseraPickerField
import tessera.controls.TesseraPivot
import tessera.controls.TesseraTextField
import tessera.controls.TesseraToggleSwitch
import tessera.controls.rememberTesseraPivotState
import tessera.core.LockBackground
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraSettings
import tessera.core.TesseraTheme
import tessera.weather.DayWeather
import tessera.weather.Forecast
import tessera.weather.HourWeather
import tessera.weather.OpenMeteo
import tessera.weather.Place
import tessera.weather.TemperatureUnit
import tessera.weather.WeatherKind
import tessera.weather.WeatherScene
import tessera.weather.WindUnit
import tessera.weather.degrees


class WeatherActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = WeatherStore(this)
        // Counted once per opening (not on rotation), for the lock screen question on the second.
        if (savedInstanceState == null) store.starts++
        WeatherStore.scheduleHourly(this)
        setContent {
            TesseraTheme {
                WeatherApp(store)
            }
        }
    }
}

private enum class Overlay { Search, Unit, Wind }

@Composable
private fun WeatherApp(store: WeatherStore) {
    val context = LocalContext.current
    val changed by WeatherStore.changed.collectAsState()
    var local by remember { mutableIntStateOf(0) }
    val forecasts = remember(changed, local) { store.forecasts() }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val forecast = forecasts.getOrNull(selected) ?: forecasts.firstOrNull()
    var overlay by rememberSaveable { mutableStateOf<Overlay?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun refresh(force: Boolean) {
        if (refreshing) return
        if (!force && System.currentTimeMillis() - store.lastRefresh < WeatherStore.STALE_MS && forecasts.isNotEmpty()) return
        refreshing = true
        scope.launch {
            withContext(Dispatchers.IO) { store.refresh(inApp = true) }
            refreshing = false
        }
    }

    // Asks for location once; without it, places can still be added by name. Then, once, whether
    // to follow the phone in the background too (Android asks that separately).
    var askBackground by remember { mutableStateOf(false) }
    fun offerBackground() {
        if (store.useLocation && store.canUseLocation() && !store.canLocateInBackground() && !store.askedBackground) askBackground = true
    }
    val backgroundAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val locationAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refresh(force = true)
        if (granted) offerBackground()
    }
    LaunchedEffect(Unit) {
        if (store.useLocation && !store.canUseLocation()) {
            locationAsk.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        } else {
            refresh(force = false)
            offerBackground()
        }
    }
    // Back from another app after a while: fetch again if it's old.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh(force = false) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = overlay != null) { overlay = null }
    when (overlay) {
        Overlay.Search -> {
            SearchPage(onPick = { place ->
                store.saved = store.saved + place
                overlay = null
                local++
                refresh(force = true)
            })
            return
        }
        Overlay.Unit -> {
            TesseraListPickerPage(stringResource(R.string.app_title), stringResource(R.string.temperature), TemperatureUnit.entries.map { TesseraOption(it.label, it) }, store.unit) {
                store.unit = it; overlay = null; refresh(force = true)
            }
            return
        }
        Overlay.Wind -> {
            TesseraListPickerPage(stringResource(R.string.app_title), stringResource(R.string.wind_speed), WindUnit.entries.map { TesseraOption(it.label, it) }, store.windUnit) {
                store.windUnit = it; overlay = null; refresh(force = true)
            }
            return
        }
        null -> Unit
    }

    // With more than one place, "places" comes first, but the app still opens on today.
    val withPlaces = forecasts.size > 1
    val titles = (if (withPlaces) listOf("places") else emptyList()) + listOf("today", "tomorrow", "week", "settings")
    val first = if (withPlaces) 1 else 0
    Box(Modifier.fillMaxSize()) {
        androidx.compose.runtime.key(withPlaces) {
            val pivot = rememberTesseraPivotState(titles.size, initialPage = first)
            TesseraPivot(
                appTitle = stringResource(R.string.app_title),
                titles = titles.map { pageName(it) },
                state = pivot,
                header = { Header(forecast, refreshing) },
                appBar = {
                    if (titles[pivot.currentPage] == "places") TesseraAppBarButton(TesseraIcons.Add, stringResource(R.string.add)) { overlay = Overlay.Search }
                    TesseraAppBarButton(TesseraIcons.Refresh, stringResource(R.string.refresh), enabled = !refreshing) { refresh(force = true) }
                },
            ) { index ->
                when (titles[index]) {
                    "places" -> PlacesPage(forecasts, selected, onSelect = {
                        selected = it
                        scope.launch { pivot.animateToPage(first) }
                    }, onRemove = { place ->
                        store.saved = store.saved.filterNot { it.name == place.name && it.latitude == place.latitude }
                        if (selected >= forecasts.size - 1) selected = 0
                        local++
                    })
                    "today" -> if (forecast != null) TodayPage(forecast, store.animations) else Empty(store, refreshing) { overlay = Overlay.Search }
                    "tomorrow" -> if (forecast != null) TomorrowPage(forecast, store.animations) else Empty(store, refreshing) { overlay = Overlay.Search }
                    "week" -> if (forecast != null) WeekPage(forecast) else Empty(store, refreshing) { overlay = Overlay.Search }
                    else -> SettingsPage(store, onPick = { overlay = it }, onAddPlace = { overlay = Overlay.Search }, onChanged = {
                        local++
                        refresh(force = true)
                    }, onLocation = {
                        if (store.useLocation && !store.canUseLocation()) locationAsk.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    })
                }
            }
        }
        if (askBackground) {
            TesseraMessageBox(
                title = stringResource(R.string.location),
                message = stringResource(R.string.loc_bg_ask),
                confirmLabel = stringResource(R.string.allow),
                cancelLabel = stringResource(R.string.not_now),
                onConfirm = {
                    store.askedBackground = true
                    askBackground = false
                    backgroundAsk.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                },
                onCancel = { store.askedBackground = true; askBackground = false },
            )
        } else {
            LockScreenQuestion(store)
        }
    }
}

// On the second opening, once: offer weather as the lock screen background.
@Composable
private fun LockScreenQuestion(store: WeatherStore) {
    val context = LocalContext.current
    val settings = TesseraTheme.settings
    var show by remember {
        mutableStateOf(store.starts >= 2 && !store.askedLockScreen && store.primary() != null)
    }
    if (!show || settings.lockBackground == LockBackground.Weather) return
    TesseraMessageBox(
        title = stringResource(R.string.lock_screen),
        message = stringResource(R.string.lock_ask),
        confirmLabel = stringResource(R.string.use_weather),
        cancelLabel = stringResource(R.string.not_now),
        onConfirm = {
            store.askedLockScreen = true
            show = false
            if (!TesseraSettings.write(context, TesseraSettings.KEY_LOCK_BACKGROUND, LockBackground.Weather.name)) {
                android.widget.Toast.makeText(context, context.getString(R.string.install_settings), android.widget.Toast.LENGTH_SHORT).show()
            }
        },
        onCancel = { store.askedLockScreen = true; show = false },
    )
}

/** The place's name and how old the forecast is, above the pivot titles. */
@Composable
private fun Header(forecast: Forecast?, refreshing: Boolean) {
    val colors = TesseraTheme.colors
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = Instant.now() } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (forecast?.place?.current == true) {
            Icon(painterResource(TesseraIcons.Location), null, tint = colors.accent, modifier = Modifier.padding(end = 6.dp).size(18.dp))
        }
        Text(
            text = forecast?.place?.name?.lowercase(Locale.getDefault()) ?: stringResource(R.string.weather),
            fontFamily = TesseraFontFamily,
            fontSize = 22.sp,
            color = colors.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Text(
        text = when {
            refreshing -> stringResource(R.string.updating)
            forecast == null -> ""
            else -> stringResource(R.string.updated, ago(Duration.between(forecast.fetchedAt, now)))
        },
        fontFamily = TesseraFontFamily,
        fontSize = 14.sp,
        color = colors.textSecondary,
    )
}

/** A pivot page's title; the pages are told apart by their English names. */
@Composable
private fun pageName(page: String): String = stringResource(
    when (page) {
        "places" -> R.string.pg_places
        "today" -> R.string.pg_today
        "tomorrow" -> R.string.pg_tomorrow
        "week" -> R.string.pg_week
        else -> R.string.pg_settings
    },
)

@Composable
private fun ago(d: Duration): String = when {
    d.toMinutes() < 1 -> stringResource(R.string.just_now)
    d.toMinutes() < 60 -> stringResource(R.string.min_ago, d.toMinutes().toInt())
    d.toHours() < 24 -> if (d.toHours() == 1L) stringResource(R.string.hour_ago) else stringResource(R.string.hours_ago, d.toHours().toInt())
    else -> stringResource(R.string.days_ago, d.toDays().toInt())
}

@Composable
private fun Empty(store: WeatherStore, refreshing: Boolean, onAdd: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Body(
            when {
                refreshing -> stringResource(R.string.getting)
                store.useLocation && !store.canUseLocation() -> stringResource(R.string.allow_loc)
                else -> stringResource(R.string.no_weather)
            },
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.add_place),
            fontFamily = TesseraFontFamily,
            fontSize = 20.sp,
            color = TesseraTheme.colors.accent,
            modifier = Modifier.combinedClickable(onClick = onAdd),
        )
    }
}

@Composable
private fun TodayPage(f: Forecast, animate: Boolean) {
    val colors = TesseraTheme.colors
    val c = f.current
    val today = f.today
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(degrees(c.temperature), fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 88.sp, lineHeight = 96.sp, color = colors.textPrimary)
                Text(c.kind.label(LocalContext.current, c.isDay), fontFamily = TesseraFontFamily, fontSize = 24.sp, color = colors.textPrimary)
            }
            Picture(c.kind, c.isDay, animate, Modifier.size(140.dp))
        }
        Spacer(Modifier.height(12.dp))
        Detail(stringResource(R.string.feels_like), degrees(c.feelsLike))
        today?.let { Detail("high / low", "${degrees(it.high)} / ${degrees(it.low)}") }
        Detail("humidity", "${c.humidity}%")
        Detail("wind", "${Math.round(c.wind)} ${f.windUnit.label}")
        today?.let { Detail("chance of rain", "${it.rainChance}%") }

        SectionTitle(stringResource(R.string.next_hours))
        f.hoursFrom(LocalDateTime.now()).take(12).forEach { HourRow(it) }
        Attribution()
    }
}

@Composable
private fun TomorrowPage(f: Forecast, animate: Boolean) {
    val colors = TesseraTheme.colors
    val day = f.tomorrow ?: return
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${degrees(day.high)} / ${degrees(day.low)}",
                    fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 56.sp, lineHeight = 64.sp, color = colors.textPrimary,
                )
                Text(day.kind.label(LocalContext.current, true), fontFamily = TesseraFontFamily, fontSize = 24.sp, color = colors.textPrimary)
                Text(dayName(day.date), fontFamily = TesseraFontFamily, fontSize = 16.sp, color = colors.textSecondary)
            }
            Picture(day.kind, true, animate, Modifier.size(140.dp))
        }
        Spacer(Modifier.height(12.dp))
        Detail("chance of rain", "${day.rainChance}%")
        day.sunrise?.let { Detail(stringResource(R.string.sunrise), clock(it)) }
        day.sunset?.let { Detail(stringResource(R.string.sunset), clock(it)) }
        SectionTitle(stringResource(R.string.through_day))
        f.hoursOn(day.date).filter { it.time.hour % 3 == 0 }.forEach { HourRow(it) }
        Attribution()
    }
}

@Composable
private fun WeekPage(f: Forecast) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        f.days.forEach { DayRow(it) }
        Attribution()
    }
}

// The scene, or a still icon when animations are off.
@Composable
private fun Picture(kind: WeatherKind, isDay: Boolean, animate: Boolean, modifier: Modifier) {
    if (animate) {
        WeatherScene(kind, isDay, modifier)
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            Icon(painterResource(kind.icon(isDay)), kind.label(LocalContext.current, isDay), tint = TesseraTheme.colors.textPrimary, modifier = Modifier.size(72.dp))
        }
    }
}

@Composable
private fun HourRow(h: HourWeather) {
    val colors = TesseraTheme.colors
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(clock(h.time), fontFamily = TesseraFontFamily, fontSize = 18.sp, color = colors.textSecondary, modifier = Modifier.width(84.dp))
        Icon(painterResource(h.kind.icon(h.isDay)), h.kind.label(LocalContext.current, h.isDay), tint = colors.textPrimary, modifier = Modifier.size(20.dp))
        Text(degrees(h.temperature), fontFamily = TesseraFontFamily, fontSize = 18.sp, color = colors.textPrimary, modifier = Modifier.padding(start = 16.dp).weight(1f))
        if (h.rainChance > 0) Text("${h.rainChance}%", fontFamily = TesseraFontFamily, fontSize = 16.sp, color = colors.accent)
    }
}

@Composable
private fun DayRow(d: DayWeather) {
    val colors = TesseraTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(d.kind.icon(true)), d.kind.label(LocalContext.current, true), tint = colors.textPrimary, modifier = Modifier.size(28.dp))
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(dayName(d.date), fontFamily = TesseraFontFamily, fontSize = 20.sp, color = colors.textPrimary)
            Text(
                d.kind.label(LocalContext.current, true) + if (d.rainChance > 0) " · " + stringResource(R.string.rain_chance, d.rainChance) else "",
                fontFamily = TesseraFontFamily, fontSize = 14.sp, color = colors.textSecondary,
            )
        }
        Text(degrees(d.high), fontFamily = TesseraFontFamily, fontSize = 22.sp, color = colors.textPrimary)
        Text(" / ${degrees(d.low)}", fontFamily = TesseraFontFamily, fontSize = 18.sp, color = colors.textSecondary)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlacesPage(forecasts: List<Forecast>, selected: Int, onSelect: (Int) -> Unit, onRemove: (Place) -> Unit) {
    val colors = TesseraTheme.colors
    var removing by remember { mutableStateOf<Place?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        forecasts.forEachIndexed { i, f ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = { onSelect(i) }, onLongClick = { if (!f.place.current) removing = f.place })
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (f.place.current) Icon(painterResource(TesseraIcons.Location), stringResource(R.string.your_location), tint = colors.accent, modifier = Modifier.padding(end = 6.dp).size(18.dp))
                        Text(
                            f.place.name.lowercase(Locale.getDefault()),
                            fontFamily = TesseraFontFamily, fontSize = 24.sp,
                            color = if (i == selected) colors.accent else colors.textPrimary,
                        )
                    }
                    Text(f.current.kind.label(LocalContext.current, f.current.isDay), fontFamily = TesseraFontFamily, fontSize = 14.sp, color = colors.textSecondary)
                }
                Text(degrees(f.current.temperature), fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 36.sp, color = colors.textPrimary)
            }
        }
        Body(stringResource(R.string.hold_remove))
    }
    removing?.let { place ->
        TesseraMessageBox(
            title = stringResource(R.string.remove_place),
            message = stringResource(R.string.remove_q, place.name),
            confirmLabel = stringResource(R.string.remove),
            onConfirm = { onRemove(place); removing = null },
            onCancel = { removing = null },
        )
    }
}

// Finding a place by name, as you type.
@Composable
private fun SearchPage(onPick: (Place) -> Unit) {
    val colors = TesseraTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        if (query.trim().length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(400)
        val found = withContext(Dispatchers.IO) { runCatching { OpenMeteo.search(query) } }
        failed = found.isFailure
        results = found.getOrDefault(emptyList())
    }
    TesseraPage(appTitle = stringResource(R.string.app_title), title = stringResource(R.string.add_place)) {
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            TesseraTextField(query, { query = it }, Modifier.fillMaxWidth())
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (failed) Body(stringResource(R.string.search_failed))
                results.forEach { place ->
                    Column(Modifier.fillMaxWidth().combinedClickable(onClick = { onPick(place) }).padding(vertical = 10.dp)) {
                        Text(place.name.lowercase(Locale.getDefault()), fontFamily = TesseraFontFamily, fontSize = 22.sp, color = colors.textPrimary)
                        if (place.region.isNotEmpty()) Text(place.region, fontFamily = TesseraFontFamily, fontSize = 14.sp, color = colors.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(store: WeatherStore, onPick: (Overlay) -> Unit, onAddPlace: () -> Unit, onChanged: () -> Unit, onLocation: () -> Unit) {
    var revision by remember { mutableIntStateOf(0) }
    revision.let { }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Label(stringResource(R.string.temperature))
        TesseraPickerField(store.unit.label, { onPick(Overlay.Unit) })
        Label(stringResource(R.string.wind_speed))
        TesseraPickerField(store.windUnit.label, { onPick(Overlay.Wind) })
        SwitchRow(stringResource(R.string.use_location), store.useLocation) {
            store.useLocation = it; revision++; onLocation(); onChanged()
        }
        Body(stringResource(R.string.loc_note))
        if (store.useLocation && store.canUseLocation()) {
            // Android grants this separately ("allow all the time"); on Android 11 and later only on
            // its own settings page, which asking opens. Taking it away is done there too.
            val context = LocalContext.current
            var background by remember { mutableStateOf(store.canLocateInBackground()) }
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { background = it }
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            DisposableEffect(lifecycle) {
                val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) background = store.canLocateInBackground() }
                lifecycle.addObserver(o)
                onDispose { lifecycle.removeObserver(o) }
            }
            SwitchRow(stringResource(R.string.bg_location), background) { on ->
                if (on) {
                    ask.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                } else {
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(android.net.Uri.fromParts("package", context.packageName, null)),
                    )
                }
            }
            Body(
                if (background) stringResource(R.string.bg_on)
                else stringResource(R.string.bg_off),
            )
        }
        SwitchRow(stringResource(R.string.animations), store.animations) { store.animations = it; revision++; onChanged() }
        Label(stringResource(R.string.places))
        TesseraPickerField(stringResource(R.string.add_place), onAddPlace)
        Spacer(Modifier.height(24.dp))
        Attribution()
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp).combinedClickable(onClick = { onChange(!checked) }),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontFamily = TesseraFontFamily, fontSize = 20.sp, color = TesseraTheme.colors.textPrimary)
        TesseraToggleSwitch(checked, onChange)
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, fontFamily = TesseraFontFamily, fontSize = 18.sp, color = TesseraTheme.colors.textSecondary, modifier = Modifier.weight(1f))
        Text(value, fontFamily = TesseraFontFamily, fontSize = 18.sp, color = TesseraTheme.colors.textPrimary)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 28.sp, color = TesseraTheme.colors.textPrimary, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
}

@Composable
private fun Label(text: String) {
    Text(text, fontFamily = TesseraFontFamily, fontSize = 14.sp, color = TesseraTheme.colors.textSecondary, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@Composable
private fun Body(text: String) {
    Text(text, fontFamily = TesseraFontFamily, fontSize = 15.sp, color = TesseraTheme.colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
}

// Open-Meteo's data is CC BY 4.0: credit it.
@Composable
private fun Attribution() {
    Text(OpenMeteo.ATTRIBUTION, fontFamily = TesseraFontFamily, fontSize = 13.sp, color = TesseraTheme.colors.textTertiary, modifier = Modifier.padding(vertical = 16.dp))
}

@Composable
private fun dayName(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> stringResource(R.string.pg_today)
        today.plusDays(1) -> stringResource(R.string.pg_tomorrow)
        else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).lowercase(Locale.getDefault())
    }
}

@Composable
private fun clock(time: LocalDateTime): String {
    val use24 = TesseraTheme.settings.use24Hour(LocalContext.current)
    return time.format(DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h a")).lowercase(Locale.getDefault())
}
