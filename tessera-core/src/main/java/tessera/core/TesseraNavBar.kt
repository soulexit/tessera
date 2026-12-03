package tessera.core

// Phone shell: always dark, like Windows Phone's, whatever the app theme. tessera-check: allow-file hard-coded-color

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

@Composable
fun TesseraNavBar(
    onBack: () -> Unit = {},
    onStart: () -> Unit = {},
    onSearch: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = TesseraTheme.colors

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.85f))
            .navigationBarsPadding()
            .height(72.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavBarButton(onClick = onBack) {
            Icon(
                painter = painterResource(TesseraIcons.Back),
                contentDescription = "Back",
                tint = colors.textPrimary,
                modifier = Modifier.size(20.dp),
            )
        }

        NavBarButton(onClick = onStart) {
            Icon(
                painter = painterResource(TesseraIcons.Start),
                contentDescription = "Start",
                tint = colors.textPrimary,
                modifier = Modifier.size(20.dp),
            )
        }

        NavBarButton(onClick = onSearch) {
            Icon(
                painter = painterResource(TesseraIcons.Search),
                contentDescription = "Search",
                tint = colors.textPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun NavBarButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(60.dp)
            .clip(CircleShape) // Round touch area, never drawn. tessera-check: allow rounded-corners
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
