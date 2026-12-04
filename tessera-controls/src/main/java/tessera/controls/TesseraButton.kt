package tessera.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme

/**
 * Windows Phone's button: a square-cornered outline with a lowercase label; it fills with the
 * accent colour while pressed. Give it a width (e.g. `Modifier.weight(1f)`) to fill a row.
 */
@Composable
fun TesseraButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = TesseraTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val content = if (enabled) colors.textPrimary else colors.textTertiary
    Box(
        modifier = modifier
            .heightIn(min = 56.dp)
            .background(if (pressed) colors.accent else colors.background)
            .border(3.dp, if (pressed) colors.accent else content)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            color = if (pressed) colors.textOnAccent else content,
        )
    }
}
