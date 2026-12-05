package tessera.clock

import androidx.compose.ui.res.stringResource
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.controls.TesseraButton
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme

/**
 * The ringing page, over the lock screen (Windows Phone 8.1): the time, the alarm's name, and snooze
 * and dismiss. It closes itself once the alarm stops, from here or from its notification.
 */
class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TesseraTheme(darkTheme = true) {
                val ringing by RingService.ringing.collectAsState()
                LaunchedEffect(ringing) { if (ringing == null) finish() }
                val ring = ringing ?: return@TesseraTheme
                val context = LocalContext.current
                val use24Hour = TesseraTheme.settings.use24Hour(context)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.app_title),
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = TesseraTheme.colors.textPrimary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = timeText(context, ring.time, use24Hour),
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.Light,
                        fontSize = 80.sp,
                        color = TesseraTheme.colors.textPrimary,
                    )
                    Text(
                        text = ring.title,
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 28.sp,
                        color = TesseraTheme.colors.textPrimary,
                    )
                    ring.snoozeMinutes?.let {
                        Text(
                            text = stringResource(R.string.snooze_for_n, it),
                            fontFamily = TesseraFontFamily,
                            fontSize = 16.sp,
                            color = TesseraTheme.colors.textSecondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (ring.snoozeMinutes != null) {
                            TesseraButton(stringResource(R.string.snooze), { RingService.send(context, RingService.ACTION_SNOOZE) }, Modifier.weight(1f))
                        }
                        TesseraButton(stringResource(R.string.dismiss), { RingService.send(context, RingService.ACTION_DISMISS) }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
