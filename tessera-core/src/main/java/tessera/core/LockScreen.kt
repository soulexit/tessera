package tessera.core

// Phone shell: always dark, like Windows Phone's, whatever the app theme. tessera-check: allow-file hard-coded-color

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.text.format.DateFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The lock screen. [missedCalls], [messages] and [emails] are shown under the date when above zero,
 * as on Windows Phone. [background] is a photo behind it (cropped to fill), or plain black;
 * [backgroundContent] can draw over it (the weather), and [detail] adds a line under the date.
 */
@Composable
fun LockScreen(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
    missedCalls: Int = 0,
    messages: Int = 0,
    emails: Int = 0,
    background: ImageBitmap? = null,
    darkenBackground: Boolean = false,
    /** Drawn over the background and under the clock: e.g. the weather, moving. */
    backgroundContent: (@Composable BoxScope.() -> Unit)? = null,
    /** A line under the date, e.g. "9° partly cloudy". */
    detail: String? = null,
) {
    // The clock moves on at each new minute; the date is in the phone's language and order.
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = LocalDateTime.now()
        }
    }
    val use24Hour = TesseraTheme.settings.use24Hour(LocalContext.current)
    val locale = Locale.getDefault()
    val timeFormatter = remember(use24Hour) { DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm") }
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd"), locale)
    }

    val offsetY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    val enterAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enterAlpha.animateTo(1f, animationSpec = tween(500))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = offsetY.value.coerceAtMost(0f).coerceAtLeast(-size.height)
                alpha = if (offsetY.value < 0f) {
                    1f + (offsetY.value / 1000f)
                } else {
                    1f
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (offsetY.value < -size.height * 0.1f) {
                                offsetY.animateTo(
                                    -size.height.toFloat(),
                                    animationSpec = tween(300),
                                )
                                onUnlock()
                            } else {
                                offsetY.animateTo(
                                    0f,
                                    animationSpec = tween(450),
                                )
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
            .background(Color.Black),
    ) {
        if (background != null) {
            Image(
                bitmap = background,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (darkenBackground) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = TesseraBackgrounds.DARK_SHADE)))
        }
        backgroundContent?.invoke(this)
        // Bottom gradient for readability
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)),
                    )
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .graphicsLayer { alpha = enterAlpha.value },
        ) {
            Spacer(modifier = Modifier.weight(1f))

            // Time — 125% of 72sp = 90sp
            Text(
                text = now.format(timeFormatter),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = 90.sp,
                lineHeight = 92.sp,
                letterSpacing = (-2.5).sp,
                color = Color.White,
            )

            // Date — 125% of 20sp = 25sp
            Text(
                text = now.format(dateFormatter).replaceFirstChar { it.titlecase(locale) },
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 28.sp,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.padding(top = 0.dp),
            )
            if (detail != null) {
                Text(
                    text = detail,
                    fontFamily = TesseraFontFamily,
                    fontSize = 22.sp,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Status icons row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(25.dp),
            ) {
                if (missedCalls > 0) LockScreenStatusIcon(TesseraIcons.Phone, missedCalls.toString())
                if (messages > 0) LockScreenStatusIcon(TesseraIcons.Messaging, messages.toString())
                if (emails > 0) LockScreenStatusIcon(TesseraIcons.Email, emails.toString())
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun LockScreenStatusIcon(
    iconRes: Int,
    count: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = count,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 20.sp,
            color = Color.White,
        )
    }
}
