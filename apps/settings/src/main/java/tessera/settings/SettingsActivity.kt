package tessera.settings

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
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The settings pages, listed on the first page as in Windows Phone's settings. */
internal enum class Category(val title: String, val summary: String) {
    StartTheme("start+theme", "background, accent color"),
    Display("display", "view size"),
    DateTime("date+time", "clock format"),
    LockScreen("lock screen", "Tessera's lock screen on every wake"),
    NotificationsActions("notifications+actions", "quick actions, contact photos from whatsapp"),
    SystemBars("system bars", "status bar, action center, navigation bar, volume bar"),
    Sounds("sounds", "volume, ringtone, notification sound, alarm tone, vibration"),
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
        Category.LockScreen -> LockScreenPage()
        Category.NotificationsActions -> NotificationsActionsPage()
        Category.SystemBars -> SystemBarsPage()
        Category.Sounds -> SoundsPage()
    }
}

@Composable
private fun CategoryList(onOpen: (Category) -> Unit) {
    SettingsPage("system") {
        Category.entries.forEach { category ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(category) }
                    .padding(vertical = 8.dp),
            ) {
                Text(
                    text = category.title,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 28.sp,
                    color = TesseraTheme.colors.textPrimary,
                )
                Text(
                    text = category.summary,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    color = TesseraTheme.colors.textTertiary,
                )
            }
        }
        Footnote("Every Tessera app uses these settings.")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StartThemePage() {
    val store = rememberStore()
    val scope = rememberCoroutineScope()
    // After a start photo is chosen: offer it for the lock screen too.
    var askLockToo by remember { mutableStateOf(false) }
    // Our own provider feeds this, so the page recolours the moment something is picked.
    val settings = TesseraTheme.settings
    val selected = TesseraAccents.all.firstOrNull { it.color.toArgb() == settings.accent.toArgb() }

    SettingsPage(Category.StartTheme.title) {
        SectionLabel("background")
        Option("dark", settings.themeMode == ThemeMode.Dark, null) { store.setThemeMode(ThemeMode.Dark) }
        Option("light", settings.themeMode == ThemeMode.Light, null) { store.setThemeMode(ThemeMode.Light) }
        Option("follow phone", settings.themeMode == ThemeMode.FollowPhone,
            if (isSystemInDarkTheme()) "dark right now" else "light right now",
        ) { store.setThemeMode(ThemeMode.FollowPhone) }

        val chooseStart = rememberPhotoChooser<StartBackground>(TesseraBackgrounds.START) {
            store.setStartBackground(it)
            askLockToo = true
        }
        SectionLabel("start background")
        Option("theme color", settings.startBackground == StartBackground.Theme, null) {
            store.setStartBackground(StartBackground.Theme)
        }
        Option("photo through tiles", settings.startBackground == StartBackground.PhotoThroughTiles, "Windows Phone 8.1: the photo shows in accent tiles") {
            if (settings.startPhotoVersion == 0L) chooseStart(StartBackground.PhotoThroughTiles) else store.setStartBackground(StartBackground.PhotoThroughTiles)
        }
        Option("full-screen photo", settings.startBackground == StartBackground.FullPhoto, "Windows 10 Mobile: the photo behind see-through tiles") {
            if (settings.startPhotoVersion == 0L) chooseStart(StartBackground.FullPhoto) else store.setStartBackground(StartBackground.FullPhoto)
        }
        ActionLink("choose photo") {
            chooseStart(if (settings.startBackground == StartBackground.Theme) StartBackground.PhotoThroughTiles else settings.startBackground)
        }
        SwitchRow("darken photo", settings.darkenStartPhoto) { store.setDarkenStartPhoto(it) }

        SectionLabel("app icons")
        SwitchRow("metro glyphs for other apps", settings.appGlyphs) { store.setAppGlyphs(it) }
        Footnote("Popular apps show their logo and the phone's own apps what they are, in white on the accent color, on start and in the app list. Off: their own icons.")

        SectionLabel("accent color")
        Text(
            text = selected?.name?.lowercase() ?: "custom",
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
            title = "lock screen too?",
            message = "Use this photo for the lock screen as well?",
            confirmLabel = "yes",
            cancelLabel = "no",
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

    SettingsPage(Category.DateTime.title) {
        SectionLabel("clock")
        Option("follow phone", settings.clockFormat == ClockFormat.FollowPhone,
            now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")).lowercase(),
        ) { store.setClockFormat(ClockFormat.FollowPhone) }
        Option("12-hour", settings.clockFormat == ClockFormat.TwelveHour,
            now.format(DateTimeFormatter.ofPattern("h:mm a")).lowercase(),
        ) { store.setClockFormat(ClockFormat.TwelveHour) }
        Option("24-hour", settings.clockFormat == ClockFormat.TwentyFourHour,
            now.format(DateTimeFormatter.ofPattern("HH:mm")),
        ) { store.setClockFormat(ClockFormat.TwentyFourHour) }
    }
}

@Composable
private fun SystemBarsPage() {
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

    SettingsPage(Category.SystemBars.title) {
        SwitchRow("tessera system bars", enabled) { openNavBarServiceSettings(context) }
        SwitchRow("navigation bar", navBar) { store.setNavBar(it) }
        if (navBar) SwitchRow("navigation bar vibration", vibration) { store.setNavBarVibration(it) }
        SwitchRow("volume bar", TesseraTheme.settings.volumeBar) { store.setVolumeBar(it) }
        SectionLabel("battery in the status bar")
        val battery = TesseraTheme.settings.batteryStyle
        Option("icon", battery == BatteryStyle.Icon, null) { store.setBatteryStyle(BatteryStyle.Icon) }
        Option("percentage", battery == BatteryStyle.Percent, null) { store.setBatteryStyle(BatteryStyle.Percent) }
        Option("icon and percentage", battery == BatteryStyle.Both, null) { store.setBatteryStyle(BatteryStyle.Both) }
        Footnote(
            "Tessera draws its own status bar, action center and navigation bar over Android's, in every app. " +
                "Pull the status bar down for the action center. The bars step aside when an app goes fullscreen. " +
                "Android asks you to turn this on in its accessibility settings: choose \"Tessera system bars\" there " +
                "and turn it on. Works best with Android's three-button navigation. " +
                "With the navigation bar off, Android's own stays, and Tessera draws only the status bar and action center. " +
                "The volume bar replaces Android's volume panel when you press the volume keys.",
        )
    }
}

@Composable
internal fun DisplayPage() {
    val store = rememberStore()
    val size = TesseraTheme.settings.viewSize
    SettingsPage(Category.Display.title) {
        SectionLabel("view size")
        Option("small", size == ViewSize.Small, "more tiles on the start screen") { store.setViewSize(ViewSize.Small) }
        Option("medium", size == ViewSize.Medium, null) { store.setViewSize(ViewSize.Medium) }
        Option("large", size == ViewSize.Large, "bigger tiles, easier to read") { store.setViewSize(ViewSize.Large) }
        ViewSizePreview(size)
        Footnote("View size changes how many tiles fit across the start screen; tiles and their text grow or shrink with it.")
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
private fun NotificationsActionsPage() {
    val store = rememberStore()
    val settings = TesseraTheme.settings
    val slots = settings.quickActionSlots
    var picking by rememberSaveable { mutableStateOf<Int?>(null) }
    BackHandler(enabled = picking != null) { picking = null }

    picking?.let { slot ->
        TesseraListPickerPage(
            appTitle = "SETTINGS",
            title = "choose quick action",
            options = TesseraQuickActions.all.map { TesseraOption(it.label, it.id) },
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

    SettingsPage(Category.NotificationsActions.title) {
        SectionLabel("quick actions")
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
            "Tap a slot to choose what goes there; choosing one that's already in another slot swaps them. " +
                "The first row shows when the action center is collapsed, all rows when it's expanded.",
        )

        SectionLabel("rows when expanded")
        TesseraQuickActions.rowChoices.forEach { rows ->
            Option("$rows rows", settings.quickActionRows == rows, null) { store.setQuickActionRows(rows) }
        }

        SwitchRow("contact photos from whatsapp", settings.whatsAppPhotos == true) { store.setWhatsAppPhotos(it) }
        Footnote(
            "Contacts without a photo get the profile picture WhatsApp shows in their message notifications. " +
                "Photos you chose are never replaced, and the pictures stay on this phone (not in your Google account).",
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
            text = info.label,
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
private fun LockScreenPage() {
    val context = LocalContext.current
    val store = rememberStore()
    val on = TesseraTheme.settings.lockScreen
    val barsOn = remember { isNavBarServiceOn(context) }
    val androidSecure = remember { context.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true }

    val settings = TesseraTheme.settings
    val chooseLock = rememberPhotoChooser<Unit>(TesseraBackgrounds.LOCK) { store.setLockBackground(LockBackground.Photo) }

    SettingsPage(Category.LockScreen.title) {
        SwitchRow("tessera lock screen", on) { store.setLockScreen(it) }

        SectionLabel("background")
        Option("none", settings.lockBackground == LockBackground.None, null) { store.setLockBackground(LockBackground.None) }
        Option("photo", settings.lockBackground == LockBackground.Photo, null) {
            if (settings.lockPhotoVersion == 0L) chooseLock(Unit) else store.setLockBackground(LockBackground.Photo)
        }
        Option("Bing", settings.lockBackground == LockBackground.Bing, "Bing's image of the day; downloads once a day") {
            store.setLockBackground(LockBackground.Bing)
        }
        // Only with Tessera Weather installed: it fetches the forecast the lock screen shows.
        val weatherInstalled = remember { runCatching { context.packageManager.getPackageInfo("tessera.weather", 0) }.isSuccess }
        if (weatherInstalled || settings.lockBackground == LockBackground.Weather) {
            Option("weather", settings.lockBackground == LockBackground.Weather, "the weather now, moving, from Tessera Weather") {
                store.setLockBackground(LockBackground.Weather)
            }
        }
        ActionLink("choose photo") { chooseLock(Unit) }
        SwitchRow("darken photo", settings.darkenLockPhoto) { store.setDarkenLockPhoto(it) }

        SectionLabel("PIN")
        // The launcher keeps the PIN and asks for the current one before changing or removing it.
        fun pinSetup(action: String) {
            runCatching {
                context.startActivity(
                    Intent().setClassName("tessera.launcher", "tessera.launcher.PinSetupActivity")
                        .putExtra("tessera.extra.PIN_ACTION", action),
                )
            }.onFailure { Toast.makeText(context, "Needs Tessera's launcher", Toast.LENGTH_SHORT).show() }
        }
        SwitchRow("PIN", settings.pinSet) { on -> pinSetup(if (on) "set" else "remove") }
        if (settings.pinSet) {
            SwitchRow("unlock without pressing ok", settings.pinAutoUnlock) { store.setPinAutoUnlock(it) }
            ActionLink("change PIN") { pinSetup("change") }
        }

        if (!barsOn) {
            Footnote("Needs Tessera's system bars: turn them on under system bars first.")
        }
        Footnote(
            if (androidSecure) {
                "Android's own lock is on too, so after Tessera's you'll also unlock Android's. For one lock, " +
                    "set Android's screen lock to none and use a Tessera PIN."
            } else {
                "With a PIN, swiping the lock screen up asks for it. Calls and alarms still come through; the lock " +
                    "returns when they end. A Tessera PIN keeps out someone who picks up the phone, but it isn't " +
                    "Android's lock: it doesn't take part in Android's storage encryption, and safe mode skips it."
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

/** A Windows Phone setting: label above, "on"/"off" and the switch below. */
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
            text = if (checked) "on" else "off",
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
            if (saved) onSaved(then) else Toast.makeText(context, "Couldn't read that photo", Toast.LENGTH_SHORT).show()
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
    TesseraPage(appTitle = "SETTINGS", title = title) {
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
