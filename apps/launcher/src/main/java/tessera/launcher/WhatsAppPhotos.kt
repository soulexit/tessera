package tessera.launcher

import android.app.Notification
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.service.notification.StatusBarNotification
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import tessera.contacts.Contacts
import tessera.core.TesseraSettings

/**
 * Gives contacts without a photo the profile picture WhatsApp shows in its message notifications.
 * WhatsApp shares no photos with other apps, but its notifications carry the sender's picture.
 * Only fills empty photos; never replaces one the user chose. Off until the user agrees.
 */
internal object WhatsAppPhotos {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Contacts already handled since the launcher started, so each is looked at once.
    private val handled = mutableSetOf<Long>()

    private const val MIN_SIZE = 64

    fun onPosted(context: Context, sbn: StatusBarNotification) {
        if (sbn.packageName != Contacts.WHATSAPP && sbn.packageName != WHATSAPP_BUSINESS) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val app = context.applicationContext
        scope.launch {
            // Only when the user said yes (asked once on the start screen; a switch in Tessera Settings).
            if (TesseraSettings.read(app).whatsAppPhotos != true || !Contacts.canWrite(app)) return@launch
            candidates(app, sbn).forEach { (contactId, icon) ->
                synchronized(handled) { if (!handled.add(contactId)) return@forEach }
                val jpeg = jpeg(app, icon) ?: return@forEach
                if (Contacts.setPhotoIfMissing(app, contactId, jpeg)) android.util.Log.i("TesseraPhotos", "WhatsApp picture set for contact $contactId")
            }
        }
    }

    // Who the pictures in this notification belong to: each message's sender (group chats too),
    // or, for a one-to-one chat, the chat itself with the notification's large picture.
    private fun candidates(context: Context, sbn: StatusBarNotification): List<Pair<Long, Icon>> {
        val n = sbn.notification
        val extras = n.extras
        val found = mutableListOf<Pair<Long, Icon>>()

        // Each message is a bundle; its sender is under "sender_person" (Android's own key, read
        // directly because the helper for it only arrived in Android 11).
        val senders = runCatching {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(Notification.EXTRA_MESSAGES).orEmpty()
                .mapNotNull { (it as? android.os.Bundle)?.getParcelable<Person>("sender_person") }
        }.getOrDefault(emptyList())
        for (person in senders) {
            val icon = person.icon ?: continue
            contactFor(context, person)?.let { found += it to icon }
        }

        val group = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) ||
            sbn.notification.shortcutId?.endsWith("@g.us") == true
        val large = n.getLargeIcon()
        if (!group && large != null && found.isEmpty()) {
            val chat = sbn.notification.shortcutId?.takeIf { it.endsWith("@s.whatsapp.net") }
                ?.let { Contacts.forWhatsAppId(context, it) }
                ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.let { Contacts.forExactName(context, it) }
            chat?.let { found += it to large }
        }
        return found.distinctBy { it.first }
    }

    private fun contactFor(context: Context, person: Person): Long? {
        person.uri?.let { uri ->
            when {
                uri.startsWith("content://com.android.contacts") -> Contacts.forUri(context, android.net.Uri.parse(uri))?.let { return it }
                uri.startsWith("tel:") -> Contacts.lookup(context, uri.removePrefix("tel:"))?.id?.let { return it }
            }
        }
        person.key?.takeIf { it.endsWith("@s.whatsapp.net") }?.let { jid -> Contacts.forWhatsAppId(context, jid)?.let { return it } }
        return person.name?.toString()?.let { Contacts.forExactName(context, it) }
    }

    // The picture as a square JPEG. WhatsApp often sends it already cut into a circle; then the
    // square inside the circle is kept, so tiles don't get black corners.
    private fun jpeg(context: Context, icon: Icon): ByteArray? = runCatching {
        val drawable = icon.loadDrawable(context) ?: return null
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: return null
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: return null
        if (minOf(w, h) < MIN_SIZE) return null
        val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(Canvas(full))
        val side = minOf(w, h)
        val round = Color.alpha(full.getPixel(1, 1)) < 128 && Color.alpha(full.getPixel(w - 2, h - 2)) < 128
        val cropSide = if (round) (side / Math.sqrt(2.0)).roundToInt() else side
        val square = Bitmap.createBitmap(full, (w - cropSide) / 2, (h - cropSide) / 2, cropSide, cropSide)
        ByteArrayOutputStream().use { out ->
            square.compress(Bitmap.CompressFormat.JPEG, 92, out)
            out.toByteArray()
        }
    }.getOrNull()

    private const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    private object Color {
        fun alpha(pixel: Int) = pixel ushr 24
    }
}
