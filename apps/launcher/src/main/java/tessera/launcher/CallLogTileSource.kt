package tessera.launcher

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Unseen missed calls for the Phone tile: [count] for the badge, [text] for its back face. */
data class MissedCalls(val count: Int, val text: String?)

// Read straight from Android's call log, so the tile works with any phone app.
object CallLogTileSource {
    private const val SHOWN_CALLS = 2

    fun canRead(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    /** The phone app to open from the tile: the user's default dialer if there is one. */
    fun dialerPackage(context: Context): String =
        runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
            ?: "com.android.dialer"

    /** Null without call log access; otherwise the missed calls the user hasn't looked at yet. */
    fun missedCalls(context: Context, use24Hour: Boolean): MissedCalls? {
        if (!canRead(context)) return null
        val calls = mutableListOf<Pair<String, Long>>()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.DATE),
                // NEW = 1: not yet seen in the phone app, which is what Windows Phone counted.
                "${CallLog.Calls.TYPE} = ${CallLog.Calls.MISSED_TYPE} AND ${CallLog.Calls.NEW} = 1",
                null,
                "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val who = c.getString(0)?.takeIf { it.isNotBlank() }
                        ?: c.getString(1)?.takeIf { it.isNotBlank() }
                        ?: context.tr(R.string.unknown)
                    calls += who to c.getLong(2)
                }
            }
        }
        if (calls.isEmpty()) return MissedCalls(0, null)
        val time = DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a")
        val lines = calls.take(SHOWN_CALLS).map { (who, date) ->
            "$who — " + Instant.ofEpochMilli(date).atZone(ZoneId.systemDefault()).toLocalTime()
                .format(time).lowercase(Locale.getDefault())
        }
        val heading = if (calls.size == 1) context.tr(R.string.missed_one) else context.tr(R.string.missed_many, calls.size)
        return MissedCalls(calls.size, (listOf(heading) + lines).joinToString("\n"))
    }
}
