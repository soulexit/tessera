package tessera.launcher

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import tessera.core.NotificationItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Turns the listener's notifications into action center rows and status bar icons. */
class NotificationItems(private val context: Context) {
    // Decoding a small icon is cheap, but not every frame; notifications keep their key.
    private val icons = mutableMapOf<String, ImageBitmap?>()
    private val labels = mutableMapOf<String, String>()

    fun icon(notification: ActiveNotification): ImageBitmap? = icons.getOrPut(notification.key) {
        runCatching { notification.smallIcon?.loadDrawable(context)?.toBitmap(72, 72)?.asImageBitmap() }.getOrNull()
    }

    fun rows(list: List<ActiveNotification>, now: Long, use24Hour: Boolean): List<NotificationItem> {
        icons.keys.retainAll(list.map { it.key }.toSet())
        return list.map { n ->
            NotificationItem(
                // App names use neutral casing (a Turkish locale would turn "i" into "İ").
                appName = label(n.packageName).uppercase(Locale.ROOT),
                title = n.title,
                text = n.text,
                time = relativeTime(context, n.postTime, now, use24Hour),
                icon = icon(n),
                key = n.key,
                clearable = !n.ongoing,
            )
        }
    }

    /** The app's name as Android knows it, or the package name. */
    fun label(packageName: String): String = labels.getOrPut(packageName) {
        runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault(packageName)
    }
}

/** "now", "5m ago", "3h ago", then the time of day, then the date: as compact as the action center needs. */
fun relativeTime(context: Context, postTime: Long, now: Long, use24Hour: Boolean): String {
    val minutes = ((now - postTime) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> context.tr(R.string.time_now)
        minutes < 60 -> context.tr(R.string.time_minutes, minutes.toInt())
        minutes < 6 * 60 -> context.tr(R.string.time_hours, (minutes / 60).toInt())
        else -> {
            val time = Instant.ofEpochMilli(postTime).atZone(ZoneId.systemDefault())
            if (time.toLocalDate() == LocalDate.now()) {
                time.toLocalTime().format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a")).lowercase(Locale.getDefault())
            } else {
                time.toLocalDate().format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())).lowercase(Locale.getDefault())
            }
        }
    }
}
