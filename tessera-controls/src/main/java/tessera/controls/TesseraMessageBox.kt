package tessera.controls

import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraTheme
import tessera.core.TesseraFontFamily

/**
 * Windows Phone's message box: a panel across the top of the screen with a title, a message
 * and two buttons, over a dimmed page. Tapping outside or pressing back cancels.
 * Draw it last in a `Box` so it covers the page.
 */
@Composable
fun TesseraMessageBox(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    cancelLabel: String = stringResource(R.string.tessera_cancel),
) {
    BackHandler { onCancel() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TesseraTheme.colors.scrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onCancel() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(TesseraTheme.colors.chrome)
                // Swallows taps so they don't reach the dimmed area behind and cancel.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp),
        ) {
            Text(
                text = title,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                color = TesseraTheme.colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = message,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                color = TesseraTheme.colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MessageBoxButton(confirmLabel, onConfirm, Modifier.weight(1f))
                MessageBoxButton(cancelLabel, onCancel, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MessageBoxButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .border(2.dp, TesseraTheme.colors.textPrimary)
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            color = TesseraTheme.colors.textPrimary,
        )
    }
}
