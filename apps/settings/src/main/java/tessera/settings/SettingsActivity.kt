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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import tessera.controls.TesseraPage
import tessera.controls.TesseraToggleSwitch
import tessera.core.ClockFormat
import tessera.core.TesseraAccents
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme
import tessera.core.ThemeMode
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The settings pages, listed on the first page as in Windows Phone's settings. */
private enum class Category(val title: String, val summary: String) {
    StartTheme("start+theme", "background, accent color"),
    DateTime("date+time", "clock format"),
    LockScreen("lock screen", "Tessera's lock screen on every wake"),
    SystemBars("system bars", "status bar, action center, navigation bar"),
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
        Category.DateTime -> DateTimePage()
        Category.LockScreen -> LockScreenPage()
        Category.SystemBars -> SystemBarsPage()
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
    val vibration = TesseraTheme.settings.navBarVibration

    SettingsPage(Category.SystemBars.title) {
        SwitchRow("tessera system bars", enabled) { openNavBarServiceSettings(context) }
        SwitchRow("navigation bar vibration", vibration) { store.setNavBarVibration(it) }
        Footnote(
            "Tessera draws its own status bar, action center and navigation bar over Android's, in every app. " +
                "Pull the status bar down for the action center. The bars step aside when an app goes fullscreen. " +
                "Android asks you to turn this on in its accessibility settings: choose \"Tessera system bars\" there " +
                "and turn it on. Works best with Android's three-button navigation.",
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

    SettingsPage(Category.LockScreen.title) {
        SwitchRow("tessera lock screen", on) { store.setLockScreen(it) }
        if (!barsOn) {
            Footnote("Needs Tessera's system bars: turn them on under system bars first.")
        }
        Footnote(
            if (androidSecure) {
                "Android's lock still guards the phone: swipe Tessera's lock screen up, then unlock Android's " +
                    "with your PIN, pattern or fingerprint."
            } else {
                "Android's own lock is set to none or swipe. Tessera's lock screen is then only a screen: it " +
                    "doesn't stop anyone using the phone. To protect it, set a PIN in Android's security settings; " +
                    "Tessera's lock screen comes first and Android's PIN after it."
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
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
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

@Composable
private fun rememberStore(): SettingsStore {
    val context = LocalContext.current
    return remember { SettingsStore(context) }
}

@Composable
private fun SettingsPage(title: String, content: @Composable ColumnScope.() -> Unit) {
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
private fun SectionLabel(text: String) {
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
private fun Footnote(text: String) {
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
private fun Option(label: String, selected: Boolean, example: String?, onClick: () -> Unit) {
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
