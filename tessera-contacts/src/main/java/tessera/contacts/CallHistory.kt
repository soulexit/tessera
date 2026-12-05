package tessera.contacts

import tessera.core.TesseraLanguage
import android.Manifest
import android.content.Context
import android.provider.CallLog

enum class CallKind { Incoming, Outgoing, Missed, Declined, Blocked }

/**
 * One line of the call history: the latest call with a number, and how many calls in a row
 * ([count]) it stands for, as Windows Phone grouped them.
 */
data class CallEntry(
    val id: Long,
    val number: String,
    val kind: CallKind,
    val dateMillis: Long,
    val durationSeconds: Long,
    val count: Int = 1,
    val contact: ContactSummary? = null,
    /** Every call this line stands for, to delete them together. */
    val ids: List<Long> = listOf(id),
) {
    /** The contact's name, or the number (or "private number" when it was hidden). */
    fun title(context: Context): String =
        contact?.name ?: number.ifBlank { TesseraLanguage.string(context, R.string.tessera_private_number) }
}

/** The phone's call log. Blocking calls: run them off the main thread. */
object CallHistory {
    fun canRead(context: Context) = Contacts.granted(context, Manifest.permission.READ_CALL_LOG)

    /** The most recent calls, newest first, with runs of calls to or from one number grouped. */
    fun load(context: Context, max: Int = 200): List<CallEntry> {
        if (!canRead(context)) return emptyList()
        val raw = mutableListOf<CallEntry>()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION),
                null, null, "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext() && raw.size < max * 3) {
                    raw += CallEntry(
                        id = c.getLong(0),
                        number = c.getString(1).orEmpty(),
                        kind = kind(c.getInt(2)),
                        dateMillis = c.getLong(3),
                        durationSeconds = c.getLong(4),
                    )
                }
            }
        }
        val grouped = mutableListOf<CallEntry>()
        for (call in raw) {
            val last = grouped.lastOrNull()
            if (last != null && same(last.number, call.number) && last.kind == call.kind) {
                grouped[grouped.lastIndex] = last.copy(count = last.count + 1, ids = last.ids + call.id)
            } else {
                if (grouped.size == max) break
                grouped += call
            }
        }
        // One contact lookup per number, not per call.
        val contacts = grouped.map { it.number }.distinct().associateWith { Contacts.lookup(context, it) }
        return grouped.map { it.copy(contact = contacts[it.number]) }
    }

    /** People called or calling recently, newest first, one entry each. */
    fun recentPeople(context: Context, max: Int = 20): List<ContactSummary> =
        load(context, max * 4).mapNotNull { it.contact }.distinctBy { it.id }.take(max)

    /** Removes these calls from the history. Needs WRITE_CALL_LOG. */
    fun delete(context: Context, ids: List<Long>) {
        if (ids.isEmpty()) return
        runCatching {
            context.contentResolver.delete(
                CallLog.Calls.CONTENT_URI,
                "${CallLog.Calls._ID} IN (${ids.joinToString(",")})",
                null,
            )
        }
    }

    private fun same(a: String, b: String) =
        Contacts.normalize(a).takeLast(10) == Contacts.normalize(b).takeLast(10)

    private fun kind(type: Int): CallKind = when (type) {
        CallLog.Calls.OUTGOING_TYPE -> CallKind.Outgoing
        CallLog.Calls.MISSED_TYPE -> CallKind.Missed
        CallLog.Calls.REJECTED_TYPE -> CallKind.Declined
        CallLog.Calls.BLOCKED_TYPE -> CallKind.Blocked
        else -> CallKind.Incoming
    }
}
