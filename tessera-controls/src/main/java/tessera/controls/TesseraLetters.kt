package tessera.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.annotation.DrawableRes
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme
import java.util.Locale

/** "#" (for numbers and symbols) followed by A–Z. */
val TesseraLatinLetters: List<String> = listOf("#") + ('A'..'Z').map { it.toString() }

/**
 * The accent-outlined square that starts each letter group in an alphabetical list.
 * Tapping it should open [TesseraLetterPicker]. Pass the user's [locale] for names
 * (so Turkish "I" shows as "ı"); keep [Locale.ROOT] for app names.
 */
@Composable
fun TesseraLetterHeader(
    letter: String,
    onClick: () -> Unit,
    locale: Locale = Locale.ROOT,
) {
    val accent = TesseraTheme.colors.accent
    Box(
        modifier = Modifier
            .padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
            .size(40.dp)
            .border(2.dp, accent)
            .clickable { onClick() },
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(
            text = letter.lowercase(locale),
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 26.sp,
            color = accent,
            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
        )
    }
}

/**
 * A group header showing an icon instead of a letter, e.g. a history icon over recently used items.
 * Same accent-outlined square as [TesseraLetterHeader]; [description] is for accessibility only.
 */
@Composable
fun TesseraIconHeader(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
) {
    val accent = TesseraTheme.colors.accent
    Box(
        modifier = Modifier
            .padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
            .size(40.dp)
            .border(2.dp, accent)
            .clickable { onClick() },
        contentAlignment = Alignment.BottomStart,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = accent,
            modifier = Modifier
                .padding(start = 7.dp, bottom = 7.dp)
                .size(20.dp),
        )
    }
}

/**
 * Full-screen grid of letters for jumping through an alphabetical list. Letters in
 * [activeLetters] are accent-coloured and tappable; the rest are greyed out.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TesseraLetterPicker(
    activeLetters: Set<String>,
    onLetterSelected: (String) -> Unit,
    onDismiss: () -> Unit,
    letters: List<String> = TesseraLatinLetters,
    locale: Locale = Locale.ROOT,
) {
    val colors = TesseraTheme.colors

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .clickable { onDismiss() }
            .statusBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            for (letter in letters) {
                val displayLetter = if (letter == "#") "0-9" else letter.lowercase(locale)
                val active = letter in activeLetters

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(if (active) colors.accent else colors.control)
                        .clickable { if (active) onLetterSelected(letter) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = displayLetter,
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.Light,
                        fontSize = if (letter == "#") 14.sp else 22.sp,
                        color = if (active) colors.textOnAccent else colors.textTertiary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
