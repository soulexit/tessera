package tessera.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme

/** One line of a [TesseraContextMenu]. */
data class TesseraMenuItem(val label: String, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * Windows Phone's long-press menu: a chrome strip of lowercase actions that unrolls downwards
 * under the item that was pressed. Put it right below that item; [visible] shows it.
 */
@Composable
fun TesseraContextMenu(visible: Boolean, items: List<TesseraMenuItem>, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(tween(180), expandFrom = Alignment.Top) + fadeIn(tween(120)),
        exit = shrinkVertically(tween(140), shrinkTowards = Alignment.Top) + fadeOut(tween(100)),
    ) {
        Column(Modifier.fillMaxWidth().background(TesseraTheme.colors.chrome)) {
            items.forEach { item ->
                Text(
                    text = item.label,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 18.sp,
                    color = if (item.enabled) TesseraTheme.colors.textPrimary else TesseraTheme.colors.textTertiary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = item.enabled) { item.onClick() }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
    }
}
