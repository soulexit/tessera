package tessera.contacts

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import java.text.Collator
import java.util.Locale

/** How the contact list is ordered and grouped, as Windows Phone's "sort list by". */
enum class ContactSort { FirstName, LastName }

data class ContactSummary(
    val id: Long,
    /** The name as shown: first name first. */
    val name: String,
    /** What the list sorts and groups by: [name], or "surname, first name" when sorted by surname. */
    val sortName: String = name,
    val photoUri: String? = null,
    val starred: Boolean = false,
)

data class ContactValue(
    val label: String,
    val value: String,
)

data class ContactDetails(
    val id: Long,
    val name: String,
    val phones: List<ContactValue>,
    val emails: List<ContactValue>,
    val starred: Boolean,
)

/** The phone's contacts (Android's contacts provider). Blocking calls: run them off the main thread. */
object Contacts {
    fun canRead(context: Context) = granted(context, Manifest.permission.READ_CONTACTS)

    fun canWrite(context: Context) = granted(context, Manifest.permission.WRITE_CONTACTS)

    internal fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Group letter in the user's locale, so Turkish names get Ç, Ş, İ… groups of their own. */
    fun groupLetter(name: String): String {
        val first = name.firstOrNull() ?: return "#"
        return if (first.isLetter()) first.toString().uppercase(Locale.getDefault()) else "#"
    }

    fun collator(): Collator = Collator.getInstance(Locale.getDefault())

    private val turkishAlphabet = listOf(
        "A", "B", "C", "Ç", "D", "E", "F", "G", "Ğ", "H", "I", "İ", "J", "K", "L", "M", "N",
        "O", "Ö", "P", "Q", "R", "S", "Ş", "T", "U", "Ü", "V", "W", "X", "Y", "Z",
    )

    /** Letters for the jump grid: the phone language's alphabet plus any other initials in use. */
    fun pickerLetters(usedLetters: Set<String>): List<String> {
        val base = if (Locale.getDefault().language == "tr") turkishAlphabet else ('A'..'Z').map { it.toString() }
        val collator = collator()
        return listOf("#") + (base + usedLetters.filter { it != "#" })
            .distinct()
            .sortedWith { a, b -> collator.compare(a, b) }
    }

    /** Every contact with a name, sorted by [sort]. */
    fun load(context: Context, sort: ContactSort = ContactSort.FirstName): List<ContactSummary> {
        if (!canRead(context)) return emptyList()
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.DISPLAY_NAME_ALTERNATIVE,
            ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
            ContactsContract.Contacts.STARRED,
        )
        val contacts = mutableListOf<ContactSummary>()
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI, projection,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} IS NOT NULL", null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1)
                val alternative = c.getString(2)?.takeIf { it.isNotBlank() } ?: name
                contacts += ContactSummary(
                    id = c.getLong(0),
                    name = name,
                    sortName = if (sort == ContactSort.LastName) alternative else name,
                    photoUri = c.getString(3),
                    starred = c.getInt(4) == 1,
                )
            }
        }
        val collator = collator()
        return contacts.sortedWith { a, b -> collator.compare(a.sortName, b.sortName) }
    }

    /** The favourites (Android's "starred" contacts, which other apps see too). */
    fun favourites(context: Context): List<ContactSummary> = load(context).filter { it.starred }

    /** Makes a contact a favourite or not. Needs WRITE_CONTACTS; false if it couldn't. */
    fun setStarred(context: Context, contactId: Long, starred: Boolean): Boolean = runCatching {
        val values = ContentValues().apply { put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0) }
        context.contentResolver.update(contactUri(contactId), values, null, null) > 0
    }.getOrDefault(false)

    fun loadDetails(context: Context, contactId: Long): ContactDetails? {
        if (!canRead(context)) return null
        val (name, starred) = context.contentResolver.query(
            contactUri(contactId),
            arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, ContactsContract.Contacts.STARRED), null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) to (c.getInt(1) == 1) else null } ?: return null

        val phones = mutableListOf<ContactValue>()
        val emails = mutableListOf<ContactValue>()
        val res = context.resources
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(
                ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1,
                ContactsContract.Data.DATA2,
                ContactsContract.Data.DATA3,
            ),
            "${ContactsContract.Data.CONTACT_ID} = ?", arrayOf(contactId.toString()),
            "${ContactsContract.Data.IS_PRIMARY} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                val value = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                val type = if (c.isNull(2)) 0 else c.getInt(2)
                val custom = c.getString(3)
                when (c.getString(0)) {
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                        val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(res, type, custom)
                        phones += ContactValue(label.toString().lowercase(Locale.getDefault()), value)
                    }
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> {
                        val label = ContactsContract.CommonDataKinds.Email.getTypeLabel(res, type, custom)
                        emails += ContactValue(label.toString().lowercase(Locale.getDefault()), value)
                    }
                }
            }
        }
        // The same number is often stored twice ("+90 555…" and "0555…"): keep one.
        val distinctPhones = phones.distinctBy { normalize(it.value).takeLast(10) }
        return ContactDetails(contactId, name, distinctPhones, emails.distinctBy { it.value }, starred)
    }

    /** The contact a phone number belongs to, or null for an unknown number. */
    fun lookup(context: Context, number: String): ContactSummary? {
        if (number.isBlank() || !canRead(context)) return null
        return runCatching {
            context.contentResolver.query(
                Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(
                    ContactsContract.PhoneLookup._ID,
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI,
                    ContactsContract.PhoneLookup.STARRED,
                ),
                null, null, null,
            )?.use { c ->
                if (c.moveToFirst()) ContactSummary(c.getLong(0), c.getString(1) ?: number, photoUri = c.getString(2), starred = c.getInt(3) == 1) else null
            }
        }.getOrNull()
    }

    /**
     * The contact's WhatsApp number (digits with country code, as wa.me wants it), or null if
     * WhatsApp hasn't listed this contact as one of its users. WhatsApp adds its own entries to the
     * phone's contacts for people who use it.
     */
    fun whatsAppNumber(context: Context, contactId: Long): String? {
        if (!canRead(context)) return null
        return runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.DATA1),
                "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(contactId.toString(), WHATSAPP_PROFILE),
                null,
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.substringBefore('@')?.filter { it.isDigit() }?.takeIf { it.isNotEmpty() } else null
            }
        }.getOrNull()
    }

    /** Whether WhatsApp is installed (the app must list "com.whatsapp" in its manifest's queries). */
    fun hasWhatsAppInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(WHATSAPP, 0); true }.getOrDefault(false)

    /** The contact behind a WhatsApp ID ("905551112233@s.whatsapp.net"), by WhatsApp's own entry or the number. */
    fun forWhatsAppId(context: Context, jid: String): Long? {
        if (!canRead(context)) return null
        val byEntry = runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.CONTACT_ID),
                "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.Data.DATA1} = ?",
                arrayOf(WHATSAPP_PROFILE, jid),
                null,
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        }.getOrNull()
        if (byEntry != null) return byEntry
        val digits = jid.substringBefore('@').filter { it.isDigit() }
        return if (digits.length >= 7) lookup(context, "+$digits")?.id else null
    }

    /** The contact a contacts link points to (content://com.android.contacts/…), if it still exists. */
    fun forUri(context: Context, uri: Uri): Long? = runCatching {
        val resolved = ContactsContract.Contacts.lookupContact(context.contentResolver, uri) ?: uri
        context.contentResolver.query(resolved, arrayOf(ContactsContract.Contacts._ID), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    }.getOrNull()

    /** The only contact with exactly this name, or null when there's none or several. */
    fun forExactName(context: Context, name: String): Long? {
        if (name.isBlank() || !canRead(context)) return null
        return runCatching {
            context.contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID),
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} = ?",
                arrayOf(name),
                null,
            )?.use { c -> if (c.count == 1 && c.moveToFirst()) c.getLong(0) else null }
        }.getOrNull()
    }

    fun hasPhoto(context: Context, contactId: Long): Boolean = runCatching {
        context.contentResolver.query(contactUri(contactId), arrayOf(ContactsContract.Contacts.PHOTO_ID), null, null, null)
            ?.use { c -> c.moveToFirst() && !c.isNull(0) && c.getLong(0) > 0 } ?: true
    }.getOrDefault(true)

    /**
     * Gives a contact without a photo this one (a JPEG). Never replaces a photo. It's stored on the
     * phone's own entry for the person, or WhatsApp's, never on a Google-synced one, so other
     * people's pictures don't end up in the user's online account. Needs WRITE_CONTACTS.
     */
    fun setPhotoIfMissing(context: Context, contactId: Long, jpeg: ByteArray): Boolean {
        if (!canWrite(context) || hasPhoto(context, contactId)) return false
        val rawContacts = mutableListOf<Pair<Long, String?>>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_TYPE),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(contactId.toString()),
                null,
            )?.use { c -> while (c.moveToNext()) rawContacts += c.getLong(0) to c.getString(1) }
        }
        fun online(type: String?) = type != null && (type.contains("google") || type.contains("exchange") || type.contains("cloud") || type.contains("sync"))
        // SIM entries can't hold a photo.
        fun sim(type: String?) = type != null && type.contains("sim")
        val target = rawContacts.firstOrNull { !online(it.second) && !sim(it.second) && it.second != WHATSAPP }
            ?: rawContacts.firstOrNull { it.second == WHATSAPP }
            ?: return false
        return runCatching {
            val values = ContentValues().apply {
                put(ContactsContract.Data.RAW_CONTACT_ID, target.first)
                put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
                put(ContactsContract.CommonDataKinds.Photo.PHOTO, jpeg)
            }
            context.contentResolver.insert(ContactsContract.Data.CONTENT_URI, values) != null
        }.getOrDefault(false)
    }

    fun contactUri(contactId: Long): Uri =
        ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)

    fun loadPhoto(context: Context, contactId: Long, large: Boolean): ImageBitmap? = runCatching {
        ContactsContract.Contacts.openContactPhotoInputStream(context.contentResolver, contactUri(contactId), large)
            ?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
    }.getOrNull()

    /** Digits only, with a leading + kept, for comparing numbers. */
    fun normalize(number: String): String =
        number.filterIndexed { i, ch -> ch.isDigit() || (i == 0 && ch == '+') }

    const val WHATSAPP = "com.whatsapp"
    private const val WHATSAPP_PROFILE = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
}
