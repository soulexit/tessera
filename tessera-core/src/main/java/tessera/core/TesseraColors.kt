package tessera.core

// The colour definitions themselves. tessera-check: allow-file hard-coded-color

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class TesseraAccent(
    val name: String,
    val color: Color,
)

object TesseraAccents {
    val Lime = TesseraAccent("Lime", Color(0xFFA4C400))
    val Green = TesseraAccent("Green", Color(0xFF60A917))
    val Emerald = TesseraAccent("Emerald", Color(0xFF008A00))
    val Teal = TesseraAccent("Teal", Color(0xFF00ABA9))
    val Cyan = TesseraAccent("Cyan", Color(0xFF1BA1E2))
    val Cobalt = TesseraAccent("Cobalt", Color(0xFF0050EF))
    val Indigo = TesseraAccent("Indigo", Color(0xFF6A00FF))
    val Violet = TesseraAccent("Violet", Color(0xFFAA00FF))
    val Pink = TesseraAccent("Pink", Color(0xFFF472D0))
    val Magenta = TesseraAccent("Magenta", Color(0xFFD80073))
    val Red = TesseraAccent("Red", Color(0xFFE51400))
    val Amber = TesseraAccent("Amber", Color(0xFFF0A30A))
    val Gray = TesseraAccent("Gray", Color(0xFF6D6D6D))

    // Extended modern / pastel variants
    val SoftCyan = TesseraAccent("Soft Cyan", Color(0xFF7EC8E3))
    val SoftGreen = TesseraAccent("Soft Green", Color(0xFF98D8A8))
    val SoftViolet = TesseraAccent("Soft Violet", Color(0xFFB39DDB))
    val SoftPink = TesseraAccent("Soft Pink", Color(0xFFF48FB1))
    val SoftAmber = TesseraAccent("Soft Amber", Color(0xFFFFCC80))
    val SoftTeal = TesseraAccent("Soft Teal", Color(0xFF80CBC4))

    val classic = listOf(Lime, Green, Emerald, Teal, Cyan, Cobalt, Indigo, Violet, Pink, Magenta, Red, Amber, Gray)
    val pastel = listOf(SoftCyan, SoftGreen, SoftViolet, SoftPink, SoftAmber, SoftTeal)
    val all = classic + pastel
}

/** Every colour a Tessera screen uses. Read it through `TesseraTheme.colors`; never hard-code colours. */
@Immutable
data class TesseraColorScheme(
    val accent: Color,
    /** The page itself. */
    val background: Color,
    val tileBackground: Color,
    /** Text, icons, outlines and app bar buttons. */
    val textPrimary: Color,
    /** Labels and details under a title. */
    val textSecondary: Color,
    /** Hints, inactive pivot titles, empty-state messages. */
    val textTertiary: Color,
    /** Anything drawn on the accent colour (tiles, selected cells). */
    val textOnAccent: Color,
    /** Bars and panels: app bar, message box. */
    val chrome: Color,
    /** Inactive cells and switches: unselected wheel cells, unavailable letters. */
    val control: Color,
    val fieldBackground: Color,
    val fieldBackgroundFocused: Color,
    val fieldText: Color,
    /** Dims the page behind a message box. */
    val scrim: Color,
    /** The status bar and navigation bar: black in the dark theme, the app bar's grey in the light. */
    val systemBar: Color = background,
    /** The action center's panel (black in the dark theme, the app bar's grey in the light), and its quick actions that are off. */
    val panel: Color = chrome,
    val panelTile: Color = control,
)

fun tesseraDarkColorScheme(accent: Color = TesseraAccents.Cobalt.color) = TesseraColorScheme(
    accent = accent,
    background = Color.Black,
    tileBackground = accent,
    textPrimary = Color.White,
    textSecondary = Color.White.copy(alpha = 0.6f),
    textTertiary = Color.White.copy(alpha = 0.4f),
    textOnAccent = Color.White,
    chrome = Color(0xFF1F1F1F),
    control = Color(0xFF2E2E2E),
    fieldBackground = Color(0xFFBFBFBF),
    fieldBackgroundFocused = Color.White,
    fieldText = Color.Black,
    scrim = Color.Black.copy(alpha = 0.6f),
    panel = Color.Black,
    panelTile = Color(0xFF333333),
)

fun tesseraLightColorScheme(accent: Color = TesseraAccents.Cobalt.color) = TesseraColorScheme(
    accent = accent,
    background = Color.White,
    tileBackground = accent,
    textPrimary = Color.Black,
    textSecondary = Color.Black.copy(alpha = 0.6f),
    textTertiary = Color.Black.copy(alpha = 0.4f),
    textOnAccent = Color.White,
    chrome = Color(0xFFDDDDDD),
    control = Color(0xFFE2E2E2),
    fieldBackground = Color(0xFFE6E6E6),
    fieldBackgroundFocused = Color.White,
    fieldText = Color.Black,
    scrim = Color.Black.copy(alpha = 0.4f),
    systemBar = Color(0xFFDDDDDD),
    panel = Color(0xFFDDDDDD),
    panelTile = Color(0xFFC4C4C4),
)

val LocalTesseraColors = staticCompositionLocalOf { tesseraDarkColorScheme() }
