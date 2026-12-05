package tessera.phone

import tessera.core.TesseraLanguage
import androidx.compose.ui.res.stringResource
import android.app.role.RoleManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.BlockedNumberContract
import android.telephony.SmsManager
import org.json.JSONArray
import tessera.contacts.Contacts

/** The Phone app's own settings: quick replies. */
internal object PhonePrefs {
    private fun prefs(context: Context) = context.getSharedPreferences("phone", Context.MODE_PRIVATE)

    // In Tessera's language, until the user changes them.
    private fun defaultReplies(context: Context) =
        listOf(R.string.reply_0, R.string.reply_1, R.string.reply_2, R.string.reply_3).map { TesseraLanguage.string(context, it) }

    fun replies(context: Context): List<String> {
        val stored = prefs(context).getString("replies", null) ?: return defaultReplies(context)
        return runCatching { JSONArray(stored).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(defaultReplies(context))
    }

    fun setReplies(context: Context, replies: List<String>) =
        prefs(context).edit().putString("replies", JSONArray(replies).toString()).apply()
}

/** Whether Tessera is the phone's default phone app, and asking to become it. */
internal object DefaultPhoneApp {
    fun isDefault(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_DIALER) == true

    fun requestIntent(context: Context): Intent? =
        context.getSystemService(RoleManager::class.java)
            ?.takeIf { it.isRoleAvailable(RoleManager.ROLE_DIALER) }
            ?.createRequestRoleIntent(RoleManager.ROLE_DIALER)
}

/**
 * Blocked numbers, in Android's own list (so calls and texts from them are stopped by the system,
 * and other apps see the same list). Only the default phone or SMS app may change it.
 */
internal object BlockedNumbers {
    fun canUse(context: Context): Boolean = runCatching { BlockedNumberContract.canCurrentUserBlockNumbers(context) }.getOrDefault(false) &&
        DefaultPhoneApp.isDefault(context)

    fun list(context: Context): List<String> {
        if (!canUse(context)) return emptyList()
        val numbers = mutableListOf<String>()
        runCatching {
            context.contentResolver.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                arrayOf(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER),
                null, null, null,
            )?.use { c -> while (c.moveToNext()) c.getString(0)?.let { numbers += it } }
        }
        return numbers
    }

    fun block(context: Context, number: String): Boolean = runCatching {
        val values = ContentValues().apply { put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number) }
        context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values) != null
    }.getOrDefault(false)

    fun unblock(context: Context, number: String) {
        runCatching { BlockedNumberContract.unblock(context, number) }
    }
}

/** Sends a quick reply: by text message, or by opening WhatsApp's chat with the text typed in. */
internal object QuickReply {
    fun sms(number: String, text: String): Boolean = runCatching {
        @Suppress("DEPRECATION")
        SmsManager.getDefault().sendTextMessage(number, null, text, null, null)
        true
    }.getOrDefault(false)

    /** WhatsApp has no way for another app to send by itself: the chat opens with the text, and the user taps send. */
    fun whatsAppIntent(waNumber: String, text: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$waNumber?text=${Uri.encode(text)}"))
            .setPackage(Contacts.WHATSAPP)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
