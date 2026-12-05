package tessera.core

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Windows Phone's PIN entry: a lowercase [title], a box showing a dot per digit, and a keypad of flat
 * square keys. [onSubmit] gets the digits when ok is pressed with at least [minLength] of them (the
 * entry then clears). [message] shows under the box, e.g. "wrong PIN". While [enabled] is false
 * (checking, or paused after wrong tries) the keys don't respond. With [autoSubmitLength], the digits
 * are submitted by themselves once that many have been typed, without ok.
 */
@Composable
fun TesseraPinPad(
    title: String,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    enabled: Boolean = true,
    minLength: Int = 4,
    maxLength: Int = 16,
    autoSubmitLength: Int? = null,
) {
    val colors = TesseraTheme.colors
    var digits by remember { mutableStateOf("") }

    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(
            text = title,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 28.sp,
            color = colors.textPrimary,
        )
        Box(
            modifier = Modifier
                .padding(top = 12.dp)
                .fillMaxWidth()
                .height(48.dp)
                .border(2.dp, colors.textPrimary)
                .padding(horizontal = 12.dp)
                .semantics { contentDescription = "${digits.length} digits entered" },
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = "●".repeat(digits.length),
                fontFamily = TesseraFontFamily,
                fontSize = 20.sp,
                letterSpacing = 4.sp,
                color = colors.textPrimary,
            )
        }
        Text(
            text = message.orEmpty(),
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp).height(22.dp),
        )

        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(BACKSPACE, "0", OK))
        Column(verticalArrangement = Arrangement.spacedBy(KEY_GAP)) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
                    row.forEach { key ->
                        PinKey(key, enabled) {
                            when (key) {
                                BACKSPACE -> digits = digits.dropLast(1)
                                OK -> if (digits.length >= minLength) {
                                    onSubmit(digits)
                                    digits = ""
                                }
                                else -> if (digits.length < maxLength) {
                                    digits += key
                                    if (digits.length == autoSubmitLength) {
                                        onSubmit(digits)
                                        digits = ""
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val BACKSPACE = "⌫"
private const val OK = "ok"
private val KEY_GAP = 6.dp

@Composable
private fun RowScope.PinKey(label: String, enabled: Boolean, onClick: () -> Unit) {
    val deleteLabel = stringResource(R.string.tessera_pin_delete)
    val colors = TesseraTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .weight(1f)
            .height(64.dp)
            // Metro press feedback: the key lights up in the accent colour.
            .background(if (pressed) colors.accent else colors.control)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = if (label == BACKSPACE) deleteLabel else label },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = if (label.length == 1 && label[0].isDigit()) 30.sp else 22.sp,
            color = if (pressed) colors.textOnAccent else colors.textPrimary,
        )
    }
}
