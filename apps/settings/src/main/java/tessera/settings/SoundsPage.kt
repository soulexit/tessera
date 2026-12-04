package tessera.settings

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tessera.controls.TesseraSoundPickerPage
import tessera.controls.TesseraOption
import tessera.controls.TesseraPickerField
import tessera.core.TesseraFontFamily
import tessera.core.TesseraLevelBar
import tessera.core.TesseraSettings
import tessera.core.TesseraTheme

/** Which sound list is open. */
private enum class SoundKind(val type: Int, val title: String) {
    Ringtone(RingtoneManager.TYPE_RINGTONE, "ringtone"),
    Notification(RingtoneManager.TYPE_NOTIFICATION, "notification sound"),
    Alarm(RingtoneManager.TYPE_ALARM, "alarm tone"),
}

/**
 * Sounds: the volumes, the ringtone and notification sound (Android's own defaults, which need
 * Android's "modify system settings" permission for Tessera Settings), the alarm tone (shared with
 * Clock & Alarms), and vibrating for calls.
 */
@Composable
internal fun SoundsPage() {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var picking by rememberSaveable { mutableStateOf<SoundKind?>(null) }
    BackHandler(enabled = picking != null) { picking = null }
    // Re-read on return from Android's pages (the permission, or its own sound settings).
    var revision by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) revision++ }
        lifecycle.addObserver(o)
        onDispose { lifecycle.removeObserver(o) }
    }
    val canWrite = remember(revision) { Settings.System.canWrite(context) }
    val store = rememberStore()
    val settings = TesseraTheme.settings

    picking?.let { kind ->
        SoundPicker(kind, current = currentSound(context, kind, settings.alarmSound), onCancel = { picking = null }) { uri ->
            picking = null
            when (kind) {
                SoundKind.Alarm -> store.setAlarmSound(uri)
                else -> runCatching {
                    RingtoneManager.setActualDefaultRingtoneUri(
                        context, kind.type,
                        uri?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(kind.type),
                    )
                }.onFailure { Toast.makeText(context, "Couldn't change it", Toast.LENGTH_SHORT).show() }
            }
            revision++
        }
        return
    }

    SettingsPage(Category.Sounds.title) {
        SectionLabel("volume")
        revision.let { }
        VolumeRow(audio, AudioManager.STREAM_RING, "ringer + notifications")
        VolumeRow(audio, AudioManager.STREAM_MUSIC, "media + apps")
        VolumeRow(audio, AudioManager.STREAM_ALARM, "alarms")

        SectionLabel("ringtone")
        TesseraPickerField(soundName(context, currentSound(context, SoundKind.Ringtone, null), SoundKind.Ringtone), {
            if (canWrite) picking = SoundKind.Ringtone else askWrite(context)
        })
        SectionLabel("notification sound")
        TesseraPickerField(soundName(context, currentSound(context, SoundKind.Notification, null), SoundKind.Notification), {
            if (canWrite) picking = SoundKind.Notification else askWrite(context)
        })
        if (!canWrite) {
            Footnote("Android asks you once to let Tessera Settings change the ringtone and notification sound: turn on \"modify system settings\" for it.")
        }
        SectionLabel("alarm tone")
        TesseraPickerField(soundName(context, settings.alarmSound, SoundKind.Alarm), { picking = SoundKind.Alarm })
        Footnote("Used by Clock & Alarms for alarms set to the default sound. To use your own music file, choose it in Clock & Alarms' settings.")

        val vibrateCalls = remember(revision) { Settings.System.getInt(context.contentResolver, VIBRATE_WHEN_RINGING, 0) == 1 }
        SwitchRow("vibrate for calls", vibrateCalls) { on ->
            if (!canWrite) {
                askWrite(context)
            } else {
                runCatching { Settings.System.putInt(context.contentResolver, VIBRATE_WHEN_RINGING, if (on) 1 else 0) }
                revision++
            }
        }
        SwitchRow("navigation bar vibration", settings.navBarVibration) { store.setNavBarVibration(it) }
        ActionLink("more in Android's sound settings") {
            runCatching { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        }
    }
}

// Android's name for it (hidden in its API, the same string since Android 6).
private const val VIBRATE_WHEN_RINGING = "vibrate_when_ringing"

@Composable
private fun VolumeRow(audio: AudioManager?, stream: Int, label: String) {
    audio ?: return
    var level by remember { mutableIntStateOf(audio.getStreamVolume(stream)) }
    val max = remember { audio.getStreamMaxVolume(stream) }
    Text(
        text = "$label  ${if (level == 0) "off" else level.toString()}",
        fontFamily = TesseraFontFamily,
        fontSize = 18.sp,
        color = TesseraTheme.colors.textPrimary,
        modifier = Modifier.padding(top = 8.dp),
    )
    TesseraLevelBar(level, max, { value ->
        // Lowering the ringer to silent can need Do Not Disturb access; keep what Android allowed.
        runCatching { audio.setStreamVolume(stream, value, 0) }
        level = audio.getStreamVolume(stream)
    })
}

@Composable
private fun SoundPicker(kind: SoundKind, current: String?, onCancel: () -> Unit, onPick: (String?) -> Unit) {
    val context = LocalContext.current
    val sounds by produceState(listOf("phone's default" to ""), kind) {
        value = withContext(Dispatchers.IO) {
            val manager = RingtoneManager(context).apply { setType(kind.type) }
            val list = mutableListOf((if (kind == SoundKind.Alarm) "phone's alarm sound" else "none") to "")
            runCatching {
                manager.cursor.use { c ->
                    while (c.moveToNext()) list += c.getString(RingtoneManager.TITLE_COLUMN_INDEX) to manager.getRingtoneUri(c.position).toString()
                }
            }
            list
        }
    }
    var selected by rememberSaveable { mutableStateOf(current.orEmpty()) }
    TesseraSoundPickerPage(
        appTitle = "SETTINGS",
        title = kind.title,
        sounds = sounds.map { TesseraOption(it.first, it.second) },
        selected = selected,
        onSelect = { selected = it },
        onSave = { onPick(selected.ifEmpty { null }) },
        onCancel = onCancel,
        // "none" plays nothing; the alarm list's first entry is the phone's alarm sound.
        previewUri = { value ->
            when {
                value.isNotEmpty() -> Uri.parse(value)
                kind == SoundKind.Alarm -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                else -> null
            }
        },
        usage = when (kind) {
            SoundKind.Alarm -> AudioAttributes.USAGE_ALARM
            SoundKind.Notification -> AudioAttributes.USAGE_NOTIFICATION
            SoundKind.Ringtone -> AudioAttributes.USAGE_NOTIFICATION_RINGTONE
        },
    )
}

private fun currentSound(context: Context, kind: SoundKind, alarm: String?): String? = when (kind) {
    SoundKind.Alarm -> alarm
    else -> runCatching { RingtoneManager.getActualDefaultRingtoneUri(context, kind.type)?.toString() }.getOrNull()
}

private fun soundName(context: Context, uri: String?, kind: SoundKind): String {
    if (uri.isNullOrEmpty()) return if (kind == SoundKind.Alarm) "phone's alarm sound" else "none"
    // A file chosen in Clock & Alarms is readable only there.
    if (uri.startsWith("content://com.android.providers") || uri.startsWith("content://media")) {
        runCatching { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) }.getOrNull()?.let { return it }
    }
    return "your own file"
}

private fun askWrite(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
    }
}
