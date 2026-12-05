package tessera.core

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Windows Phone's navigation bar: back, start and recent apps. Give it [height] to match the space
 * it fills; add `Modifier.navigationBarsPadding()` when it should sit above Android's own bar.
 * A pressed button lights up as a flat rectangle; [onTouchDown] runs as a finger lands on any
 * button (e.g. for vibration), and the button's action when it lifts.
 */
@Composable
fun TesseraNavBar(
    onBack: () -> Unit = {},
    onStart: () -> Unit = {},
    onRecents: () -> Unit = {},
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    onTouchDown: () -> Unit = {},
    /** Down a side of the screen (landscape): [height] is then its width, back at the bottom. */
    vertical: Boolean = false,
) {
    if (vertical) {
        Column(
            modifier = modifier
                .fillMaxHeight()
                .background(TesseraTheme.colors.systemBar)
                .width(height),
            // The buttons sit together in the middle, not spread to the ends.
            verticalArrangement = Arrangement.Center,
        ) {
            NavBarButton(TesseraIcons.Recents, stringResource(R.string.tessera_nav_recents), onTouchDown, onRecents, Modifier.height(NAV_BUTTON_SIZE).fillMaxWidth())
            NavBarButton(TesseraIcons.StartButton, stringResource(R.string.tessera_nav_start), onTouchDown, onStart, Modifier.height(NAV_BUTTON_SIZE).fillMaxWidth())
            NavBarButton(TesseraIcons.Back, stringResource(R.string.tessera_nav_back), onTouchDown, onBack, Modifier.height(NAV_BUTTON_SIZE).fillMaxWidth())
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(TesseraTheme.colors.systemBar)
                .height(height),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            NavBarButton(TesseraIcons.Back, stringResource(R.string.tessera_nav_back), onTouchDown, onBack, Modifier.width(NAV_BUTTON_SIZE).fillMaxHeight())
            NavBarButton(TesseraIcons.StartButton, stringResource(R.string.tessera_nav_start), onTouchDown, onStart, Modifier.width(NAV_BUTTON_SIZE).fillMaxHeight())
            NavBarButton(TesseraIcons.Recents, stringResource(R.string.tessera_nav_recents), onTouchDown, onRecents, Modifier.width(NAV_BUTTON_SIZE).fillMaxHeight())
        }
    }
}

@Composable
private fun NavBarButton(icon: Int, description: String, onTouchDown: () -> Unit, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    LaunchedEffect(pressed) { if (pressed) onTouchDown() }
    Box(
        modifier = modifier
            // Windows Phone's pressed state: the whole button lit as a flat rectangle, no ripple.
            .background(if (pressed) TesseraTheme.colors.textPrimary.copy(alpha = PRESSED_ALPHA) else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = TesseraTheme.colors.textPrimary,
            modifier = Modifier.size(20.dp),
        )
    }
}

private const val PRESSED_ALPHA = 0.2f

/** Each button's width (its height down a side): wide enough to hit, close enough to reach. */
private val NAV_BUTTON_SIZE = 96.dp
