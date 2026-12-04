package tessera.controls

import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme

/**
 * A full-screen list of sounds to listen to before choosing one: tapping a name selects it (in the
 * accent colour), the app bar plays or stops it, and saves or cancels. The caller holds [selected]
 * so it can handle special entries (such as "choose a file…") itself in [onSelect].
 * [previewUri] gives the sound to play for a value (null: nothing to play, e.g. "none");
 * [usage] is how it plays, e.g. [AudioAttributes.USAGE_ALARM] for alarm tones.
 */
@Composable
fun TesseraSoundPickerPage(
    appTitle: String,
    title: String,
    sounds: List<TesseraOption<String>>,
    selected: String,
    onSelect: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    previewUri: (String) -> Uri? = { value -> value.takeIf { it.isNotEmpty() }?.let(Uri::parse) },
    usage: Int = AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
) {
    val context = LocalContext.current
    var ringtone by remember { mutableStateOf<Ringtone?>(null) }
    fun stop() {
        ringtone?.stop()
        ringtone = null
    }
    fun play() {
        stop()
        val uri = previewUri(selected) ?: return
        ringtone = runCatching {
            RingtoneManager.getRingtone(context, uri)?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(usage).build()
                play()
            }
        }.getOrNull()
    }
    // Shows "play" again when a short sound ends by itself.
    LaunchedEffect(ringtone) {
        while (ringtone != null) {
            delay(300)
            if (ringtone?.isPlaying == false) ringtone = null
        }
    }
    DisposableEffect(Unit) { onDispose { ringtone?.stop() } }
    BackHandler { stop(); onCancel() }

    val accent = TesseraTheme.colors.accent
    TesseraPage(
        appTitle = appTitle,
        title = title,
        appBar = {
            if (ringtone != null) {
                TesseraAppBarButton(TesseraIcons.Pause, "stop") { stop() }
            } else {
                TesseraAppBarButton(TesseraIcons.Play, "play", enabled = previewUri(selected) != null) { play() }
            }
            TesseraAppBarButton(TesseraIcons.Check, "save") { stop(); onSave() }
            TesseraAppBarButton(TesseraIcons.Close, "cancel") { stop(); onCancel() }
        },
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) {
            items(sounds) { option ->
                Text(
                    text = option.label,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 28.sp,
                    color = if (option.value == selected) accent else TesseraTheme.colors.textPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { stop(); onSelect(option.value) }
                        .padding(vertical = 10.dp),
                )
            }
        }
    }
}
