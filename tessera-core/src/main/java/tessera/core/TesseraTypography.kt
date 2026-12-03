package tessera.core

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import tessera.core.R

val TesseraFontFamily = FontFamily(
    Font(R.font.selawik_light, FontWeight.Light),
    Font(R.font.selawik_semilight, FontWeight.W300),
    Font(R.font.selawik_regular, FontWeight.Normal),
    Font(R.font.selawik_semibold, FontWeight.SemiBold),
    Font(R.font.selawik_bold, FontWeight.Bold),
)

@Immutable
data class TesseraTypography(
    // WP 8.1 type ramp
    val header: TextStyle,       // 46sp light — page titles ("start", "people", "messaging")
    val subheader: TextStyle,    // 26sp regular — section headers, pivot tabs
    val title: TextStyle,        // 20sp semibold — tile titles, list item primary
    val body: TextStyle,         // 15sp regular — body text, list item secondary
    val caption: TextStyle,      // 12sp regular — timestamps, status bar, tile captions
    val badge: TextStyle,        // 20sp semibold — notification counts on tiles
)

val DefaultTesseraTypography = TesseraTypography(
    header = TextStyle(
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 46.sp,
        lineHeight = 52.sp,
        letterSpacing = (-0.5).sp,
    ),
    subheader = TextStyle(
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp,
    ),
    title = TextStyle(
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.sp,
    ),
    body = TextStyle(
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    caption = TextStyle(
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    badge = TextStyle(
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    ),
)

val LocalTesseraTypography = staticCompositionLocalOf { DefaultTesseraTypography }
