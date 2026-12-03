package tessera.core

// Phone shell: always dark, like Windows Phone's, whatever the app theme. tessera-check: allow-file hard-coded-color

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

data class QuickToggle(
    val label: String,
    val active: Boolean = false,
    val iconRes: Int = 0,
)

data class NotificationItem(
    val appName: String,
    val title: String,
    val text: String,
    val time: String,
    val iconRes: Int = 0,
)

@Composable
fun NotificationPanel(
    toggles: List<QuickToggle>,
    notifications: List<NotificationItem>,
    onToggleClick: (Int) -> Unit,
    onDismiss: () -> Unit,
    onClearAll: () -> Unit = {},
    onAllSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = TesseraTheme.colors
    val offsetY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var panelHeight by remember { mutableStateOf(0f) }
    var animatedIn by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(panelHeight) {
        if (panelHeight > 0f && !animatedIn) {
            animatedIn = true
            offsetY.snapTo(-panelHeight)
            offsetY.animateTo(0f, animationSpec = tween(400))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { panelHeight = it.height.toFloat() }
            .graphicsLayer {
                translationY = offsetY.value.coerceAtMost(0f).coerceAtLeast(-size.height)
            }
            .background(Color(0xFF1A1A1A))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Quick toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                toggles.take(4).forEach { toggle ->
                    val bgColor = if (toggle.active) colors.accent else Color(0xFF333333)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(70.dp)
                            .background(bgColor)
                            .clickable { onToggleClick(toggles.indexOf(toggle)) }
                            .padding(8.dp),
                    ) {
                        if (toggle.iconRes != 0) {
                            Icon(
                                painter = painterResource(toggle.iconRes),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .size(20.dp),
                            )
                        }
                        Text(
                            text = toggle.label,
                            fontFamily = TesseraFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 13.sp,
                            color = Color.White,
                            modifier = Modifier.align(Alignment.BottomStart),
                        )
                    }
                }
            }

            if (expanded && toggles.size > 4) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    toggles.drop(4).forEach { toggle ->
                        val bgColor = if (toggle.active) colors.accent else Color(0xFF333333)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(70.dp)
                                .background(bgColor)
                                .clickable { onToggleClick(toggles.indexOf(toggle)) }
                                .padding(8.dp),
                        ) {
                            if (toggle.iconRes != 0) {
                                Icon(
                                    painter = painterResource(toggle.iconRes),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .size(20.dp),
                                )
                            }
                            Text(
                                text = toggle.label,
                                fontFamily = TesseraFontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.sp,
                                color = Color.White,
                                modifier = Modifier.align(Alignment.BottomStart),
                            )
                        }
                    }
                    // Fill remaining slots so layout stays even
                    val remaining = 4 - (toggles.size - 4)
                    repeat(remaining.coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Expand/collapse link
            Text(
                text = if (expanded) "collapse" else "expand",
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.End)
                    .clickable { expanded = !expanded }
                    .padding(vertical = 8.dp),
            )

            // Action row: clear all (left) + all settings (right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .clickable { onClearAll() }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(TesseraIcons.Delete),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "clear all",
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 14.sp,
                        color = Color.White.copy(alpha = 0.6f),
                    )
                }
                Row(
                    modifier = Modifier
                        .clickable { onAllSettings() }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(TesseraIcons.Settings),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "all settings",
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 14.sp,
                        color = Color.White.copy(alpha = 0.6f),
                    )
                }
            }

            // Notifications
            if (notifications.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "no new notifications",
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.Light,
                        fontSize = 18.sp,
                        color = Color.White.copy(alpha = 0.4f),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    items(notifications) { notification ->
                        NotificationRow(notification, colors)
                    }
                }
            }

        }

        // Swipe handle
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .align(Alignment.BottomCenter)
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (offsetY.value < -panelHeight * 0.35f) {
                                    offsetY.animateTo(
                                        -panelHeight,
                                        animationSpec = tween(450),
                                    )
                                    onDismiss()
                                } else {
                                    offsetY.animateTo(0f, animationSpec = tween(400))
                                }
                            }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            scope.launch {
                                val newValue = (offsetY.value + dragAmount).coerceAtMost(0f)
                                offsetY.snapTo(newValue)
                            }
                        },
                    )
                }
                .background(colors.accent),
        )
    }
}

@Composable
private fun NotificationRow(
    notification: NotificationItem,
    colors: TesseraColorScheme,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (notification.iconRes != 0) {
            Icon(
                painter = painterResource(notification.iconRes),
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = notification.appName,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.6f),
                )
                Text(
                    text = notification.time,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.4f),
                )
            }

            Text(
                text = notification.title,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = notification.text,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
