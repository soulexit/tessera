package tessera.settings

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import tessera.core.TesseraBackgrounds
import tessera.core.StartBackground
import tessera.core.LockBackground
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import android.widget.Toast
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import tessera.controls.TesseraListPickerPage
import tessera.controls.TesseraMessageBox
import tessera.controls.TesseraOption
import tessera.controls.TesseraPage
import tessera.controls.TesseraPickerField
import tessera.controls.TesseraToggleSwitch
import tessera.core.BatteryStyle
import tessera.core.ClockFormat
import tessera.core.QuickActionInfo
import tessera.core.TesseraQuickActions
import tessera.core.TesseraAccents
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme
import tessera.core.ThemeMode
import tessera.core.ViewSize
import tessera.core.Language
import tessera.core.TesseraLanguage
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The settings pages, listed on the first page as in Windows Phone's settings. */
internal enum class Category(@StringRes val title: Int, @StringRes val summary: Int) {
    StartTheme(R.string.cat_starttheme, R.string.cat_starttheme_summary),
    Display(R.string.cat_display, R.string.cat_display_summary),
    DateTime(R.string.cat_datetime, R.string.cat_datetime_summary),
    LanguageRegion(R.string.cat_languageregion, R.string.cat_languageregion_summary),
    LockScreen(R.string.cat_lockscreen, R.string.cat_lockscreen_summary),
    NotificationsActions(R.string.cat_notificationsactions, R.string.cat_notificationsactions_summary),
    SystemBars(R.string.cat_systembars, R.string.cat_systembars_summary),
    Sounds(R.string.cat_sounds, R.string.cat_sounds_summary),
}

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TesseraTheme {
                SettingsApp()
            }
        }
    }
}

@Composable
private fun SettingsApp() {
    var open by rememberSaveable { mutableStateOf<Category?>(null) }
    BackHandler(enabled = open != null) { open = null }

    when (open) {
        null -> CategoryList(onOpen = { open = it })
        Category.StartTheme -> StartThemePage()
        Category.Display -> DisplayPage()
        Category.DateTime -> DateTimePage()
        Category.LanguageRegion -> LanguageRegionPage()
        Category.LockScreen -> LockScreenPage()
        Category.NotificationsActions -> NotificationsActionsPage()
        Category.SystemBars -> SystemBarsPage()
        Category.Sounds -> SoundsPage()
    }
}

@Composable
internal fun CategoryList(onOpen: (Category) -> Unit) {
    SettingsPage(stringResource(R.string.system)) {
        Category.entries.forEach { category ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(category) }
                    .padding(vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(category.title),
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 28.sp,
                    color = TesseraTheme.colors.textPrimary,
                )
                Text(
                    text = stringResource(category.summary),
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    color = TesseraTheme.colors.textTertiary,
                )
            }
        }
        Footnote(stringResource(R.string.every_app))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StartThemePage() {
    val store = rememberStore()
    val scope = rememberCoroutineScope()
    // After a start photo is chosen: offer it for the lock screen too.
    var askLockToo by remember { mutableStateOf(false) }
    // Our own provider feeds this, so the page recolours the moment something is picked.
    val settings = TesseraTheme.settings
    val selected = TesseraAccents.all.firstOrNull { it.color.toArgb() == settings.accent.toArgb() }

    SettingsPage(stringResource(Category.StartTheme.title)) {
        SectionLabel(stringResource(R.string.background))
        Option(stringResource(R.string.theme_dark), settings.themeMode == ThemeMode.Dark, null) { store.setThemeMode(ThemeMode.Dark) }
        Option(stringResource(R.string.theme_light), settings.themeMode == ThemeMode.Light, null) { store.setThemeMode(ThemeMode.Light) }
        Option(stringResource(R.string.follow_phone), settings.themeMode == ThemeMode.FollowPhone,
            if (isSystemInDarkTheme()) stringResource(R.string.dark_now) else stringResource(R.string.light_now),
        ) { store.setThemeMode(ThemeMode.FollowPhone) }

        val chooseStart = rememberPhotoChooser<StartBackground>(TesseraBackgrounds.START) {
            store.setStartBackground(it)
            askLockToo = true
        }
        SectionLabel(stringResource(R.string.start_background))
        Option(stringResource(R.string.theme_color), settings.startBackground == StartBackground.Theme, null) {
            store.setStartBackground(StartBackground.Theme)
        }
        Option(stringResource(R.string.photo_through_tiles), settings.startBackground == StartBackground.PhotoThroughTiles, stringResource(R.string.photo_through_tiles_hint)) {
            if (settings.startPhotoVersion == 0L) chooseStart(StartBackground.PhotoThroughTiles) else store.setStartBackground(StartBackground.PhotoThroughTiles)
        }
        Option(stringResource(R.string.full_photo), settings.startBackground == StartBackground.FullPhoto, stringResource(R.string.full_photo_hint)) {
            if (settings.startPhotoVersion == 0L) chooseStart(StartBackground.FullPhoto) else store.setStartBackground(StartBackground.FullPhoto)
        }
        ActionLink(stringResource(R.string.choose_photo)) {
            chooseStart(if (settings.startBackground == StartBackground.Theme) StartBackground.PhotoThroughTiles else settings.startBackground)
        }
        SwitchRow(stringResource(R.string.darken_photo), settings.darkenStartPhoto) { store.setDarkenStartPhoto(it) }

        SectionLabel(stringResource(R.string.app_icons))
        SwitchRow(stringResource(R.string.metro_glyphs), settings.appGlyphs) { store.setAppGlyphs(it) }
        Footnote(stringResource(R.string.metro_glyphs_note))

        SectionLabel(stringResource(R.string.accent_color))
        Text(
            text = stringResource(accentName(selected?.name)),
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 24.sp,
            color = TesseraTheme.colors.textPrimary,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        // Four squares per row, filling the page width.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val gap = 8.dp
            val square = (maxWidth - gap * 3) / 4
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                TesseraAccents.all.forEach { accent ->
                    Box(
                        modifier = Modifier
                            .size(square)
                            .background(accent.color)
                            .then(if (accent == selected) Modifier.border(3.dp, TesseraTheme.colors.textPrimary) else Modifier)
                            .clickable { store.setAccent(accent.color) },
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    if (askLockToo) {
        TesseraMessageBox(
            title = stringResource(R.string.lock_too_title),
            message = stringResource(R.string.lock_too_message),
            confirmLabel = stringResource(R.string.yes),
            cancelLabel = stringResource(R.string.no),
            onConfirm = {
                askLockToo = false
                scope.launch { withContext(Dispatchers.IO) { store.useStartPhotoForLock() } }
            },
            onCancel = { askLockToo = false },
        )
    }
}

@Composable
private fun DateTimePage() {
    val context = LocalContext.current
    val store = rememberStore()
    val settings = TesseraTheme.settings
    val now = remember { LocalTime.now() }

    SettingsPage(stringResource(Category.DateTime.title)) {
        SectionLabel(stringResource(R.string.clock))
        Option(stringResource(R.string.follow_phone), settings.clockFormat == ClockFormat.FollowPhone,
            now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")).lowercase(),
        ) { store.setClockFormat(ClockFormat.FollowPhone) }
        Option(stringResource(R.string.h12), settings.clockFormat == ClockFormat.TwelveHour,
            now.format(DateTimeFormatter.ofPattern("h:mm a")).lowercase(),
        ) { store.setClockFormat(ClockFormat.TwelveHour) }
        Option(stringResource(R.string.h24), settings.clockFormat == ClockFormat.TwentyFourHour,
            now.format(DateTimeFormatter.ofPattern("HH:mm")),
        ) { store.setClockFormat(ClockFormat.TwentyFourHour) }
    }
}

@Composable
internal fun SystemBarsPage() {
    val context = LocalContext.current
    // Android owns the switch for accessibility services, so read it again whenever we come back.
    var enabled by remember { mutableStateOf(isNavBarServiceOn(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) enabled = isNavBarServiceOn(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val store = rememberStore()
    val navBar = TesseraTheme.settings.navBar
    val vibration = TesseraTheme.settings.navBarVibration

    SettingsPage(stringResource(Category.SystemBars.title)) {
        SwitchRow(stringResource(R.string.system_bars_switch), enabled) { openNavBarServiceSettings(context) }
        SwitchRow(stringResource(R.string.navigation_bar), navBar) { store.setNavBar(it) }
        if (navBar) SwitchRow(stringResource(R.string.nav_vibration), vibration) { store.setNavBarVibration(it) }
        SwitchRow(stringResource(R.string.volume_bar), TesseraTheme.settings.volumeBar) { store.setVolumeBar(it) }
        SectionLabel(stringResource(R.string.battery_in_bar))
        val battery = TesseraTheme.settings.batteryStyle
        Option(stringResource(R.string.icon), battery == BatteryStyle.Icon, null) { store.setBatteryStyle(BatteryStyle.Icon) }
        Option(stringResource(R.string.percentage), battery == BatteryStyle.Percent, null) { store.setBatteryStyle(BatteryStyle.Percent) }
        Option(stringResource(R.string.icon_and_percentage), battery == BatteryStyle.Both, null) { store.setBatteryStyle(BatteryStyle.Both) }
        Footnote(
            stringResource(R.string.bars_note),
        )
    }
}

@Composable
internal fun LanguageRegionPage() {
    val store = rememberStore()
    val settings = TesseraTheme.settings
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = picking != null) { picking = null }
    val here = java.util.Locale.getDefault()
    fun regionName(code: String) = java.util.Locale("", code).getDisplayCountry(here)
    val phonesLanguage = stringResource(R.string.phones_language)
    fun languageName(language: Language) = when (language) {
        Language.FollowPhone -> phonesLanguage
        // Each language in its own words, so anyone can find theirs.
        Language.English -> "English"
        Language.Turkish -> "Türkçe"
    }

    when (picking) {
        "language" -> {
            TesseraListPickerPage(
                appTitle = stringResource(R.string.app_title),
                title = stringResource(R.string.language),
                options = Language.entries.map { TesseraOption(languageName(it), it) },
                selected = settings.language,
                onSelect = { store.setLanguage(it); picking = null },
            )
            return
        }
        "region" -> {
            TesseraListPickerPage(
                appTitle = stringResource(R.string.app_title),
                title = stringResource(R.string.region_format),
                options = listOf(TesseraOption<String?>(stringResource(R.string.phones_region), null)) +
                    TesseraLanguage.regions.map { TesseraOption<String?>(regionName(it), it) }.sortedBy { it.label },
                selected = settings.region,
                onSelect = { store.setRegion(it); picking = null },
            )
            return
        }
    }

    SettingsPage(stringResource(Category.LanguageRegion.title)) {
        SectionLabel(stringResource(R.string.language))
        TesseraPickerField(value = languageName(settings.language), onClick = { picking = "language" })
        SectionLabel(stringResource(R.string.region_format))
        TesseraPickerField(value = settings.region?.let(::regionName) ?: stringResource(R.string.phones_region), onClick = { picking = "region" })
        val sample = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", here))
        Footnote(stringResource(R.string.dates_sample, sample))
        Footnote(stringResource(R.string.lang_note))
    }
}

@Composable
internal fun DisplayPage() {
    val store = rememberStore()
    val size = TesseraTheme.settings.viewSize
    SettingsPage(stringResource(Category.Display.title)) {
        SectionLabel(stringResource(R.string.view_size))
        Option(stringResource(R.string.small), size == ViewSize.Small, stringResource(R.string.small_hint)) { store.setViewSize(ViewSize.Small) }
        Option(stringResource(R.string.medium), size == ViewSize.Medium, null) { store.setViewSize(ViewSize.Medium) }
        Option(stringResource(R.string.large), size == ViewSize.Large, stringResource(R.string.large_hint)) { store.setViewSize(ViewSize.Large) }
        ViewSizePreview(size)
        Footnote(stringResource(R.string.view_size_note))
    }
}

/** The start screen in miniature: a medium, two small and a wide tile, at the chosen size. */
@Composable
private fun ViewSizePreview(size: ViewSize) {
    val accent = TesseraTheme.colors.accent
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val columns = size.columns(minOf(configuration.screenWidthDp, configuration.screenHeightDp) - 24f)
    androidx.compose.foundation.Canvas(
        Modifier
            .padding(top = 16.dp)
            .fillMaxWidth(0.6f)
            .aspectRatio(0.75f),
    ) {
        val cell = this.size.width / columns
        val gap = cell * 0.08f
        // A start screen's usual mix: mediums, a block of four smalls, wides.
        val m = 2 to 2
        val s = 1 to 1
        val w = 4 to 2
        val sizes = listOf(m, m, s, s, s, s, w, m, m, m, s, s, s, s, w, m, m, w, m, m)
        val heights = IntArray(columns)
        sizes.forEach { (w, h) ->
            val width = w.coerceAtMost(columns)
            // First place from the top where it fits, left to right.
            var bestCol = 0
            var bestRow = Int.MAX_VALUE
            for (c in 0..(columns - width)) {
                val r = (c until c + width).maxOf { heights[it] }
                if (r < bestRow) { bestRow = r; bestCol = c }
            }
            val col = bestCol
            for (c in col until col + width) heights[c] = bestRow + h
            val top = bestRow * cell
            if (top + h * cell <= this.size.height + 0.5f) {
                drawRect(
                    color = accent,
                    topLeft = androidx.compose.ui.geometry.Offset(col * cell + gap / 2, top + gap / 2),
                    size = androidx.compose.ui.geometry.Size(width * cell - gap, h * cell - gap),
                )
            }
        }
    }
}

@Composable
internal fun NotificationsActionsPage() {
    val store = rememberStore()
    val settings = TesseraTheme.settings
    val slots = settings.quickActionSlots
    var picking by rememberSaveable { mutableStateOf<Int?>(null) }
    BackHandler(enabled = picking != null) { picking = null }

    picking?.let { slot ->
        TesseraListPickerPage(
            appTitle = stringResource(R.string.app_title),
            title = stringResource(R.string.choose_quick_action),
            options = TesseraQuickActions.all.map { TesseraOption(stringResource(it.label), it.id) },
            selected = slots[slot],
            onSelect = { id ->
                // Picking one that's already in another slot swaps the two, which is also how to reorder.
                val updated = slots.toMutableList()
                val other = updated.indexOf(id)
                if (other >= 0) updated[other] = updated[slot]
                updated[slot] = id
                store.setQuickActions(updated)
                picking = null
            },
        )
        return
    }

    SettingsPage(stringResource(Category.NotificationsActions.title)) {
        SectionLabel(stringResource(R.string.quick_actions))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 6.dp)) {
            slots.chunked(TesseraQuickActions.PER_ROW).forEachIndexed { row, ids ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ids.forEachIndexed { column, id ->
                        val info = TesseraQuickActions.info(id) ?: return@forEachIndexed
                        QuickActionSlot(info, Modifier.weight(1f)) { picking = row * TesseraQuickActions.PER_ROW + column }
                    }
                }
            }
        }
        Footnote(
            stringResource(R.string.quick_note),
        )

        SectionLabel(stringResource(R.string.rows_expanded))
        TesseraQuickActions.rowChoices.forEach { rows ->
            Option(stringResource(R.string.rows_n, rows), settings.quickActionRows == rows, null) { store.setQuickActionRows(rows) }
        }

        SwitchRow(stringResource(R.string.whatsapp_photos), settings.whatsAppPhotos == true) { store.setWhatsAppPhotos(it) }
        Footnote(
            stringResource(R.string.whatsapp_note),
        )
        Spacer(Modifier.height(24.dp))
    }
}

/** A slot as the action center shows it: accent square, icon top-left, label bottom-left. */
@Composable
private fun QuickActionSlot(info: QuickActionInfo, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(70.dp)
            .background(TesseraTheme.colors.accent)
            .clickable { onClick() }
            .padding(8.dp),
    ) {
        Icon(
            painter = painterResource(info.icon),
            contentDescription = null,
            tint = TesseraTheme.colors.textOnAccent,
            modifier = Modifier.align(Alignment.TopStart).size(20.dp),
        )
        Text(
            text = stringResource(info.label),
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            color = TesseraTheme.colors.textOnAccent,
            maxLines = 2,
            lineHeight = 14.sp,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

@Composable
internal fun LockScreenPage() {
    val context = LocalContext.current
    val store = rememberStore()
    val on = TesseraTheme.settings.lockScreen
    val barsOn = remember { isNavBarServiceOn(context) }
    val androidSecure = remember { context.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true }

    val settings = TesseraTheme.settings
    val chooseLock = rememberPhotoChooser<Unit>(TesseraBackgrounds.LOCK) { store.setLockBackground(LockBackground.Photo) }

    SettingsPage(stringResource(Category.LockScreen.title)) {
        SwitchRow(stringResource(R.string.lock_switch), on) { store.setLockScreen(it) }

        SectionLabel(stringResource(R.string.background))
        Option(stringResource(R.string.none), settings.lockBackground == LockBackground.None, null) { store.setLockBackground(LockBackground.None) }
        Option(stringResource(R.string.photo), settings.lockBackground == LockBackground.Photo, null) {
            if (settings.lockPhotoVersion == 0L) chooseLock(Unit) else store.setLockBackground(LockBackground.Photo)
        }
        Option("Bing", settings.lockBackground == LockBackground.Bing, stringResource(R.string.bing_hint)) {
            store.setLockBackground(LockBackground.Bing)
        }
        // Only with Tessera Weather installed: it fetches the forecast the lock screen shows.
        val weatherInstalled = remember { runCatching { context.packageManager.getPackageInfo("tessera.weather", 0) }.isSuccess }
        if (weatherInstalled || settings.lockBackground == LockBackground.Weather) {
            Option(stringResource(R.string.weather), settings.lockBackground == LockBackground.Weather, stringResource(R.string.weather_hint)) {
                store.setLockBackground(LockBackground.Weather)
            }
        }
        ActionLink(stringResource(R.string.choose_photo)) { chooseLock(Unit) }
        SwitchRow(stringResource(R.string.darken_photo), settings.darkenLockPhoto) { store.setDarkenLockPhoto(it) }

        SectionLabel(stringResource(R.string.pin))
        // The launcher keeps the PIN and asks for the current one before changing or removing it.
        fun pinSetup(action: String) {
            runCatching {
                context.startActivity(
                    Intent().setClassName("tessera.launcher", "tessera.launcher.PinSetupActivity")
                        .putExtra("tessera.extra.PIN_ACTION", action),
                )
            }.onFailure { Toast.makeText(context, context.getString(R.string.needs_launcher), Toast.LENGTH_SHORT).show() }
        }
        SwitchRow(stringResource(R.string.pin), settings.pinSet) { on -> pinSetup(if (on) "set" else "remove") }
        if (settings.pinSet) {
            SwitchRow(stringResource(R.string.pin_auto), settings.pinAutoUnlock) { store.setPinAutoUnlock(it) }
            ActionLink(stringResource(R.string.change_pin)) { pinSetup("change") }
        }

        if (!barsOn) {
            Footnote(stringResource(R.string.needs_bars))
        }
        Footnote(
            if (androidSecure) {
                stringResource(R.string.lock_android_secure)
            } else {
                stringResource(R.string.lock_pin_note)
            },
        )
    }
}

private const val NAV_BAR_SERVICE = "tessera.launcher/tessera.launcher.NavBarService"

private fun isNavBarServiceOn(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
    return enabled.split(':').any { ComponentName.unflattenFromString(it)?.flattenToString() == NAV_BAR_SERVICE }
}

// Straight to the service's own page where Android offers one, else the accessibility list.
private fun openNavBarServiceSettings(context: Context) {
    val details = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
        .putExtra(Intent.EXTRA_COMPONENT_NAME, NAV_BAR_SERVICE)
    val opened = runCatching { context.startActivity(details) }.isSuccess
    if (!opened) context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
}

/** A Windows Phone setting: label above, stringResource(R.string.on)/stringResource(R.string.off) and the switch below. */
@Composable
internal fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    SectionLabel(label)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = if (checked) stringResource(R.string.on) else stringResource(R.string.off),
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 24.sp,
            color = TesseraTheme.colors.textPrimary,
        )
        TesseraToggleSwitch(checked = checked, onCheckedChange = onChange)
    }
}

/** An accent-coloured text action, like Windows Phone's links in settings. */
@Composable
internal fun ActionLink(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        color = TesseraTheme.colors.accent,
        modifier = Modifier
            .clickable { onClick() }
            .padding(vertical = 10.dp),
    )
}

/**
 * Opens Android's photo picker (no storage permission needed) and saves the photo for [which];
 * then calls [onSaved] with whatever was passed when it was opened.
 */
@Composable
private fun <T : Any> rememberPhotoChooser(which: String, onSaved: (T) -> Unit): (T) -> Unit {
    val context = LocalContext.current
    val store = rememberStore()
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<T?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val then = pending
        pending = null
        if (uri == null || then == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) { store.saveBackground(which, uri) }
            if (saved) onSaved(then) else Toast.makeText(context, context.getString(R.string.couldnt_read_photo), Toast.LENGTH_SHORT).show()
        }
    }
    return { then ->
        pending = then
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
}

@Composable
internal fun rememberStore(): SettingsStore {
    val context = LocalContext.current
    return remember { SettingsStore(context) }
}

@Composable
internal fun SettingsPage(title: String, content: @Composable ColumnScope.() -> Unit) {
    TesseraPage(appTitle = stringResource(R.string.app_title), title = title) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            content = content,
        )
    }
}

@Composable
internal fun SectionLabel(text: String) {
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
internal fun Footnote(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = TesseraTheme.colors.textTertiary,
        modifier = Modifier.padding(top = 24.dp, bottom = 24.dp),
    )
}

@Composable
internal fun Option(label: String, selected: Boolean, example: String?, onClick: () -> Unit) {
    val accent = TesseraTheme.colors.accent
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 24.sp,
            color = if (selected) accent else TesseraTheme.colors.textPrimary,
        )
        if (example != null) {
            Text(
                text = example,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                color = TesseraTheme.colors.textTertiary,
            )
        }
    }
}

/** An accent's name in the app's language. */
private fun accentName(name: String?): Int = when (name) {
    "Accent Color" -> R.string.accent_color
    "Lime" -> R.string.accent_lime
    "Green" -> R.string.accent_green
    "Emerald" -> R.string.accent_emerald
    "Teal" -> R.string.accent_teal
    "Cyan" -> R.string.accent_cyan
    "Cobalt" -> R.string.accent_cobalt
    "Indigo" -> R.string.accent_indigo
    "Violet" -> R.string.accent_violet
    "Pink" -> R.string.accent_pink
    "Magenta" -> R.string.accent_magenta
    "Red" -> R.string.accent_red
    "Amber" -> R.string.accent_amber
    "Gray" -> R.string.accent_gray
    "Soft Cyan" -> R.string.accent_soft_cyan
    "Soft Green" -> R.string.accent_soft_green
    "Soft Violet" -> R.string.accent_soft_violet
    "Soft Pink" -> R.string.accent_soft_pink
    "Soft Amber" -> R.string.accent_soft_amber
    "Soft Teal" -> R.string.accent_soft_teal
    else -> R.string.custom
}
