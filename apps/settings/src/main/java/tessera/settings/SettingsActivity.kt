package tessera.settings

import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.controls.TesseraPage
import tessera.core.ClockFormat
import tessera.core.TesseraAccents
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme
import tessera.core.ThemeMode
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TesseraTheme {
                ThemeScreen()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    // Our own provider feeds this, so the page recolours the moment a new accent is picked.
    val settings = TesseraTheme.settings
    val selected = TesseraAccents.all.firstOrNull { it.color.toArgb() == settings.accent.toArgb() }

    TesseraPage(appTitle = "SETTINGS", title = "theme") {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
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

            SectionLabel("clock")
            val now = remember { LocalTime.now() }
            Option("follow phone", settings.clockFormat == ClockFormat.FollowPhone,
                now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")).lowercase(),
            ) { store.setClockFormat(ClockFormat.FollowPhone) }
            Option("12-hour", settings.clockFormat == ClockFormat.TwelveHour,
                now.format(DateTimeFormatter.ofPattern("h:mm a")).lowercase(),
            ) { store.setClockFormat(ClockFormat.TwelveHour) }
            Option("24-hour", settings.clockFormat == ClockFormat.TwentyFourHour,
                now.format(DateTimeFormatter.ofPattern("HH:mm")),
            ) { store.setClockFormat(ClockFormat.TwentyFourHour) }

            Text(
                text = "Every Tessera app uses these settings.",
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                color = TesseraTheme.colors.textTertiary,
                modifier = Modifier.padding(top = 24.dp, bottom = 24.dp),
            )
        }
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
