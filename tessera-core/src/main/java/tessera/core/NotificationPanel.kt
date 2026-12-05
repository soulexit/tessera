package tessera.core

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs
import kotlin.math.sign
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.key
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlin.coroutines.EmptyCoroutineContext

/** A quick action tile. [id] identifies it in callbacks; [label] is what's shown (it may change, e.g. "mid"). */
data class QuickToggle(
    val label: String,
    val active: Boolean = false,
    val iconRes: Int = 0,
    val id: String = label,
    /** Shown instead of the icon, filling up with the real strength (Wi-Fi, mobile data). */
    val signal: Signal? = null,
)

/**
 * A notification row. [icon] is the posting app's own small icon when there is one (drawn in the
 * accent colour); otherwise [iconRes]. [key] identifies it in [NotificationPanel]'s callbacks.
 * Rows with the same [appName] are shown together under one header.
 */
data class NotificationItem(
    val appName: String,
    val title: String,
    val text: String,
    val time: String,
    val iconRes: Int = 0,
    val icon: ImageBitmap? = null,
    val key: String = "",
    /** False for ongoing ones (a call, USB mode): they spring back when swiped. */
    val clearable: Boolean = true,
)

/**
 * Where the notification panel is: 0 = hidden above the screen, 1 = fully open. Drags move it with
 * the finger; letting go opens it (past a third, or a downward flick) or puts it away.
 */
@Stable
class NotificationPanelState(private val scope: CoroutineScope) {
    var progress by mutableFloatStateOf(0f)
        private set

    /** True while any part of the panel is on screen. */
    val isVisible: Boolean get() = progress > 0f

    /**
     * Pixels a finger travels for a full open. The panel sets this to its height once laid out;
     * set it yourself if the panel isn't laid out before the first pull (e.g. in its own window).
     */
    var travelPx = 1f
    private var animation: Job? = null

    fun dragBy(deltaPx: Float) {
        animation?.cancel()
        progress = (progress + deltaPx / travelPx).coerceIn(0f, 1f)
    }

    /** Ends a drag: [velocityPx] is the finger's speed in px/s, positive downwards. */
    fun settle(velocityPx: Float) {
        val screensPerSecond = velocityPx / travelPx
        val open = when {
            screensPerSecond > FLICK_SPEED -> true
            screensPerSecond < -FLICK_SPEED -> false
            else -> progress > OPEN_THRESHOLD
        }
        animateTo(if (open) 1f else 0f)
    }

    fun open() = animateTo(1f)

    fun close() = animateTo(0f)

    private fun animateTo(target: Float) {
        animation?.cancel()
        val distance = kotlin.math.abs(target - progress)
        if (distance == 0f) return
        // Animations need a frame clock; Compose's scopes have one, a service's own scope doesn't.
        val clock = if (scope.coroutineContext[MonotonicFrameClock] == null) AndroidUiDispatcher.Main else EmptyCoroutineContext
        animation = scope.launch(clock) {
            animate(
                initialValue = progress,
                targetValue = target,
                animationSpec = tween((FULL_SLIDE_MS * distance).toInt().coerceAtLeast(120), easing = FastOutSlowInEasing),
            ) { value, _ -> progress = value }
        }
    }

    private companion object {
        const val OPEN_THRESHOLD = 0.33f
        const val FLICK_SPEED = 1.2f
        const val FULL_SLIDE_MS = 320
    }
}

@Composable
fun rememberNotificationPanelState(): NotificationPanelState {
    val scope = rememberCoroutineScope()
    return remember { NotificationPanelState(scope) }
}

/**
 * Makes this area pull the notification panel down, e.g. a strip under the status bar.
 * (The status bar itself belongs to the system, so a pull has to start just below it.)
 */
fun Modifier.pullsDownNotificationPanel(state: NotificationPanelState, enabled: Boolean = true): Modifier = composed {
    draggable(
        state = rememberDraggableState { state.dragBy(it) },
        orientation = Orientation.Vertical,
        enabled = enabled,
        onDragStopped = { velocity -> state.settle(velocity) },
    )
}

/**
 * Windows Phone's action center: quick actions on top, notifications below. While [state] is hidden
 * it waits above the screen (laid out, so a pull knows its height, but out of sight and out of reach).
 */
@Composable
fun NotificationPanel(
    state: NotificationPanelState,
    toggles: List<QuickToggle>,
    notifications: List<NotificationItem>,
    onToggleClick: (QuickToggle) -> Unit,
    onNotificationClick: (NotificationItem) -> Unit = {},
    /** Swiped away: one notification, or a whole app's (only the clearable ones are passed). */
    onDismiss: (List<NotificationItem>) -> Unit = {},
    onClearAll: () -> Unit = {},
    onAllSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** Quick actions per row (e.g. 8 on a wide landscape screen). */
    togglesPerRow: Int = 4,
    /** Notification columns (e.g. 2 on a wide landscape screen). */
    notificationColumns: Int = 1,
    handleHeight: Dp = 28.dp,
) {
    val colors = TesseraTheme.colors
    var expanded by remember { mutableStateOf(false) }
    // The notification list scrolls; once it can't go further, the rest of the drag moves the panel.
    val listOverscroll = remember(state) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.Drag || available.y == 0f) return Offset.Zero
                if (available.y > 0f && state.progress >= 1f) return Offset.Zero
                state.dragBy(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (state.progress >= 1f) return Velocity.Zero
                state.settle(available.y)
                return available
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { state.travelPx = it.height.toFloat().coerceAtLeast(1f) }
            .graphicsLayer { translationY = -(1f - state.progress) * size.height }
            .background(TesseraTheme.colors.panel)
            .nestedScroll(listOverscroll)
            // Drag anywhere else to push it back up.
            .draggable(
                state = rememberDraggableState { state.dragBy(it) },
                orientation = Orientation.Vertical,
                onDragStopped = { state.settle(it) },
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            val rows = toggles.chunked(togglesPerRow)
            (if (expanded) rows else rows.take(1)).forEachIndexed { i, row ->
                if (i > 0) Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    row.forEach { toggle -> ToggleTile(toggle, Modifier.weight(1f)) { onToggleClick(toggle) } }
                    // Keep a short last row on the same grid.
                    repeat(togglesPerRow - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (rows.size > 1) {
                Text(
                    text = stringResource(if (expanded) R.string.tessera_panel_collapse else R.string.tessera_panel_expand),
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    color = TesseraTheme.colors.textSecondary,
                    modifier = Modifier
                        .align(Alignment.End)
                        .clickable { expanded = !expanded }
                        .padding(vertical = 8.dp),
                )
            }

            // Action row: clear all (left) + all settings (right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PanelAction(TesseraIcons.Delete, stringResource(R.string.tessera_panel_clear_all), onClearAll)
                PanelAction(TesseraIcons.Settings, stringResource(R.string.tessera_qa_all_settings), onAllSettings)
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
                        text = stringResource(R.string.tessera_panel_no_notifications),
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.Light,
                        fontSize = 18.sp,
                        color = TesseraTheme.colors.textTertiary,
                    )
                }
            } else {
                // Swiped ones go at once, before the listener confirms; they'd flash back otherwise.
                val gone = remember { mutableStateMapOf<String, Boolean>() }
                val dismiss: (List<NotificationItem>) -> Unit = { items ->
                    val clearable = items.filter { it.clearable }
                    clearable.forEach { gone[it.key] = true }
                    if (clearable.isNotEmpty()) onDismiss(clearable)
                }
                // Each app's notifications under its name, apps in the order of their newest.
                val groups = remember(notifications, gone.size) {
                    notifications.filter { it.key.isEmpty() || gone[it.key] != true }
                        .groupBy { it.appName }.map { (app, list) -> NotificationGroup(app, list) }
                }
                if (notificationColumns <= 1) {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(groups, key = { "app_${it.appName}" }) { group ->
                            GroupBlock(group, colors, onNotificationClick, dismiss)
                        }
                    }
                } else {
                    // Apps take turns across the columns (first app left, second right, third left again...).
                    val columns = remember(groups, notificationColumns) {
                        List(notificationColumns) { column -> groups.filterIndexed { i, _ -> i % notificationColumns == column } }
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        columns.forEach { column ->
                            Column(Modifier.weight(1f)) {
                                column.forEach { group ->
                                    key(group.appName) { GroupBlock(group, colors, onNotificationClick, dismiss) }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(handleHeight))
        }

        // The accent handle at the bottom, as on Windows Phone.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(handleHeight)
                .align(Alignment.BottomCenter)
                .background(colors.accent),
        )
    }
}


@Composable
private fun ToggleTile(toggle: QuickToggle, modifier: Modifier, onClick: () -> Unit) {
    val ink = if (toggle.active) TesseraTheme.colors.textOnAccent else TesseraTheme.colors.textPrimary
    Box(
        modifier = modifier
            .height(70.dp)
            .background(if (toggle.active) TesseraTheme.colors.accent else TesseraTheme.colors.panelTile)
            .clickable { onClick() }
            .padding(8.dp),
    ) {
        val signal = toggle.signal
        if (signal != null) {
            val level by animateFloatAsState(signal.level.toFloat(), tween(600, easing = FastOutSlowInEasing), label = "signal")
            SignalGlyph(signal.kind, level, ink, Modifier.align(Alignment.TopStart).size(width = 24.dp, height = 19.dp))
        } else if (toggle.iconRes != 0) {
            Icon(
                painter = painterResource(toggle.iconRes),
                contentDescription = null,
                tint = ink,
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
            color = ink,
            maxLines = 2,
            lineHeight = 14.sp,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

@Composable
private fun PanelAction(icon: Int, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = TesseraTheme.colors.textSecondary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            color = TesseraTheme.colors.textSecondary,
        )
    }
}

private class NotificationGroup(val appName: String, val items: List<NotificationItem>)

/**
 * One app's notifications under its name, as Windows 10 Mobile showed them. Swipe a notification
 * sideways to dismiss it, or the app's name to dismiss them all.
 */
@Composable
private fun GroupBlock(
    group: NotificationGroup,
    colors: TesseraColorScheme,
    onClick: (NotificationItem) -> Unit,
    onDismiss: (List<NotificationItem>) -> Unit,
) {
    SwipeAway(enabled = group.items.any { it.clearable }, onSwiped = { onDismiss(group.items) }) {
        Column(Modifier.fillMaxWidth()) {
            val first = group.items.first()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Always the same slot, so names line up even when an app has no icon.
                Box(modifier = Modifier.size(20.dp)) {
                    when {
                        first.icon != null -> Icon(bitmap = first.icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                        first.iconRes != 0 -> Icon(painter = painterResource(first.iconRes), contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = group.appName,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = TesseraTheme.colors.textSecondary,
                )
            }
            group.items.forEach { notification ->
                key(notification.key.ifEmpty { notification.hashCode().toString() }) {
                    SwipeAway(enabled = notification.clearable, onSwiped = { onDismiss(listOf(notification)) }) {
                        NotificationRow(notification) { onClick(notification) }
                    }
                }
            }
        }
    }
}

/**
 * Slides with a sideways drag; let go past 40% of the width (or flick) and it slides out and
 * [onSwiped] is called. While not [enabled] it only gives a little, and springs back.
 */
@Composable
private fun SwipeAway(enabled: Boolean, onSwiped: () -> Unit, content: @Composable () -> Unit) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(1) }
    Box(
        Modifier
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(enabled) {
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = {
                        val velocity = tracker.calculateVelocity().x
                        val far = abs(offset.value) > width * 0.4f
                        val flung = abs(velocity) > 1200f && sign(velocity) == sign(offset.value)
                        scope.launch {
                            if (enabled && (far || flung)) {
                                offset.animateTo(sign(offset.value) * width, tween(160, easing = FastOutSlowInEasing))
                                onSwiped()
                                // What's left (an ongoing call in a swiped group) comes back.
                                offset.snapTo(0f)
                            } else {
                                offset.animateTo(0f, tween(200, easing = FastOutSlowInEasing))
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f, tween(200)) } },
                ) { change, dx ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    scope.launch { offset.snapTo(offset.value + if (enabled) dx else dx * 0.2f) }
                }
            }
            .graphicsLayer {
                translationX = offset.value
                alpha = 1f - (abs(offset.value) / width).coerceIn(0f, 1f) * 0.7f
            },
    ) { content() }
}

@Composable
private fun NotificationRow(
    notification: NotificationItem,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            // Lines up with the app's name, past the icon.
            .padding(start = 32.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = notification.title,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                color = TesseraTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = notification.time,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = 13.sp,
                color = TesseraTheme.colors.textTertiary,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (notification.text.isNotEmpty()) {
            Text(
                text = notification.text,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = 14.sp,
                color = TesseraTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
