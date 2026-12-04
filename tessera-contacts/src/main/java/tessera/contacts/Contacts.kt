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
