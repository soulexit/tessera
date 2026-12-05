package tessera.clock

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import java.util.Locale
import tessera.controls.TesseraOption

/** The list picker value standing for "choose a file…", which opens Android's file picker. */
internal const val CHOOSE_FILE = "tessera:choose-file"

/** True for a sound the user picked from their own files (not one of the phone's alarm sounds). */
internal fun isOwnFile(uri: String?) = uri != null && uri.startsWith("content://") &&
    !uri.startsWith("content://media/internal") && !uri.startsWith("content://settings")

/** A file's name without its extension, lowercase like the rest of the list; null if it can't be read. */
internal fun soundFileName(context: Context, uri: String): String? = runCatching {
    context.contentResolver.query(Uri.parse(uri), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0)?.substringBeforeLast('.')?.lowercase(Locale.getDefault()) else null
    }
}.getOrNull()

/**
 * The options of a sound list: the phone's [sounds], the [current] file if it is one of the
 * user's own, and "choose a file…" at the end.
 */
internal fun soundOptions(context: Context, sounds: List<Pair<String, String>>, current: String?, defaultName: String): List<TesseraOption<String>> {
    val own = current?.takeIf { isOwnFile(it) && sounds.none { s -> s.second == it } }
    return sounds.map { (name, uri) -> TesseraOption(if (uri.isEmpty()) defaultName else name, uri) } +
        listOfNotNull(own?.let { TesseraOption(soundFileName(context, it) ?: context.tr(R.string.your_own_file), it) }) +
        TesseraOption(context.tr(R.string.choose_file), CHOOSE_FILE)
}

/** The sound to preview for a list value: "" is the phone's alarm sound. */
internal fun alarmPreviewUri(value: String): Uri? =
    if (value.isEmpty()) android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM) else Uri.parse(value)

/** The name to show for [uri] in a picker field. */
internal fun soundName(context: Context, sounds: List<Pair<String, String>>, uri: String?, defaultName: String): String = when {
    uri.isNullOrEmpty() -> defaultName
    else -> sounds.firstOrNull { it.second == uri }?.first
        ?: soundFileName(context, uri)
        ?: context.tr(R.string.your_own_file)
}

/**
 * Opens Android's file picker for an audio file and keeps the right to read it, so the alarm can
 * still play it after the phone restarts. Calls [onPicked] with its URI.
 */
@Composable
internal fun rememberSoundFilePicker(context: Context, onPicked: (String) -> Unit) =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            onPicked(uri.toString())
        }
    }
