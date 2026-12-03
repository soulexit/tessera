package tessera.messaging

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

data class SmsThread(
    val threadId: Long,
    val address: String,
    val name: String?,
    val snippet: String,
    val date: Long,
    val unreadCount: Int,
)

data class SmsMessage(
    val id: Long,
    val body: String,
    val date: Long,
    val outgoing: Boolean,
    val failed: Boolean = false,
    val pending: Boolean = false,
)

object MessagingRepository {
    val PERMISSIONS = arrayOf(
        Manifest.permission.READ_SMS,
        Manifest.permission.SEND_SMS,
        Manifest.permission.READ_CONTACTS,
    )

    private val nameCache = mutableMapOf<String, String?>()

    // Development aid: until the phone has a SIM and real texts, debug builds show these
    // labelled samples. They live only in memory and never touch the SMS store.
    fun showSamples(context: Context) =
        context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0

    fun isSample(threadId: Long) = threadId < 0

    private const val MINUTE = 60_000L

    fun sampleThreads(): List<SmsThread> {
        val now = System.currentTimeMillis()
        return listOf(
            SmsThread(-2, "+905550000002", "Courier (sample)",
                "Your package will arrive tomorrow between 10 and 12", now - 10 * MINUTE, unreadCount = 1),
            SmsThread(-1, "+905550000001", "Alex (sample)",
                "Perfect. See you there", now - 57 * MINUTE, unreadCount = 0),
        )
    }

    fun sampleMessages(threadId: Long): List<SmsMessage> {
        val now = System.currentTimeMillis()
        return when (threadId) {
            -1L -> listOf(
                SmsMessage(-11, "Hey, are we still on for tonight?", now - 60 * MINUTE, outgoing = false),
                SmsMessage(-12, "Yes! 8 pm at the usual place", now - 59 * MINUTE, outgoing = true),
                SmsMessage(-13, "Great, I'll bring the board games. Should I invite Deniz too?", now - 58 * MINUTE, outgoing = false),
                SmsMessage(-14, "Perfect. See you there", now - 57 * MINUTE, outgoing = true),
            )
            -2L -> listOf(
                SmsMessage(-21, "Your package will arrive tomorrow between 10 and 12", now - 10 * MINUTE, outgoing = false),
            )
            else -> emptyList()
        }
    }

    fun canRead(context: Context) = granted(context, Manifest.permission.READ_SMS)

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun contactName(context: Context, address: String): String? {
        if (address.isBlank() || !granted(context, Manifest.permission.READ_CONTACTS)) return null
        return synchronized(nameCache) {
            nameCache.getOrPut(address) {
                val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
                context.contentResolver.query(
                    uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null,
                )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }
        }
    }

    fun loadThreads(context: Context): List<SmsThread> {
        val projection = arrayOf(
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
            Telephony.Sms.READ,
        )
        val threads = LinkedHashMap<Long, SmsThread>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI, projection,
            "${Telephony.Sms.TYPE} != ?", arrayOf(Telephony.Sms.MESSAGE_TYPE_DRAFT.toString()),
            "${Telephony.Sms.DATE} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                val threadId = c.getLong(0)
                val unread = c.getInt(4) == Telephony.Sms.MESSAGE_TYPE_INBOX && c.getInt(5) == 0
                val existing = threads[threadId]
                if (existing == null) {
                    // Rows arrive newest first, so the first one per thread is its snippet.
                    threads[threadId] = SmsThread(
                        threadId = threadId,
                        address = c.getString(1).orEmpty(),
                        name = null,
                        snippet = c.getString(2).orEmpty(),
                        date = c.getLong(3),
                        unreadCount = if (unread) 1 else 0,
                    )
                } else if (unread) {
                    threads[threadId] = existing.copy(unreadCount = existing.unreadCount + 1)
                }
            }
        }
        return threads.values.map { it.copy(name = contactName(context, it.address)) }
    }

    fun loadMessages(context: Context, threadId: Long): List<SmsMessage> {
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
        )
        val messages = mutableListOf<SmsMessage>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI, projection,
            "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.TYPE} != ?",
            arrayOf(threadId.toString(), Telephony.Sms.MESSAGE_TYPE_DRAFT.toString()),
            "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val type = c.getInt(3)
                messages += SmsMessage(
                    id = c.getLong(0),
                    body = c.getString(1).orEmpty(),
                    date = c.getLong(2),
                    outgoing = type != Telephony.Sms.MESSAGE_TYPE_INBOX,
                    failed = type == Telephony.Sms.MESSAGE_TYPE_FAILED,
                    pending = type == Telephony.Sms.MESSAGE_TYPE_OUTBOX || type == Telephony.Sms.MESSAGE_TYPE_QUEUED,
                )
            }
        }
        return messages
    }

    fun threadIdFor(context: Context, address: String): Long? =
        runCatching { Telephony.Threads.getOrCreateThreadId(context, address) }.getOrNull()

    // As a non-default SMS app, the system records what we send in the SMS provider for us.
    fun send(context: Context, address: String, body: String): Boolean {
        if (!granted(context, Manifest.permission.SEND_SMS)) return false
        return try {
            val sms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val parts = sms.divideMessage(body)
            if (parts.size > 1) {
                sms.sendMultipartTextMessage(address, null, parts, null, null)
            } else {
                sms.sendTextMessage(address, null, body, null, null)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    // Calls onChange (on the main thread) whenever SMS data changes; returns an unregister function.
    fun observe(context: Context, onChange: () -> Unit): () -> Unit {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = onChange()
        }
        val resolver = context.contentResolver
        resolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
        resolver.registerContentObserver(Telephony.MmsSms.CONTENT_URI, true, observer)
        return { resolver.unregisterContentObserver(observer) }
    }
}

private val format24 = DateTimeFormatter.ofPattern("HH:mm")
private val format12 = DateTimeFormatter.ofPattern("h:mm a")

internal fun messageTimeLabel(millis: Long, use24Hour: Boolean, withTime: Boolean): String {
    val dateTime = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val date = dateTime.toLocalDate()
    val today = LocalDate.now()
    val time = dateTime.toLocalTime().format(if (use24Hour) format24 else format12).lowercase()
    val day = when {
        date == today -> return time
        date.isAfter(today.minusDays(7)) ->
            date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).lowercase()
        date.year == today.year -> "${date.dayOfMonth}.${date.monthValue}"
        else -> "${date.dayOfMonth}.${date.monthValue}.${date.year % 100}"
    }
    return if (withTime) "$day $time" else day
}
