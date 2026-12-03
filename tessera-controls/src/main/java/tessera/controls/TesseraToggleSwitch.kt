package tessera.controls

import tessera.core.TesseraTheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun TesseraToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = TesseraTheme.colors.accent
    val thumbOffset by animateDpAsState(if (checked) 34.dp else 0.dp, tween(150), label = "thumb")
    val fill by animateColorAsState(if (checked) accent else Color.Transparent, tween(150), label = "fill")

    Box(
        modifier = modifier
            .size(width = 48.dp, height = 22.dp)
            .clickable { onCheckedChange(!checked) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(2.dp, TesseraTheme.colors.textPrimary)
                .padding(4.dp)
                .background(fill),
        )
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(width = 14.dp, height = 22.dp)
                .background(TesseraTheme.colors.textPrimary),
        )
    }
}
