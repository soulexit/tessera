package tessera.people

import android.Manifest
import android.content.ContentUris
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

data class ContactSummary(
    val id: Long,
    val name: String,
    val photoUri: String?,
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
)

object ContactsRepository {
    fun canRead(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    // Group letter in the user's locale, so Turkish names get Ç, Ş, İ… groups of their own.
    fun groupLetter(name: String): String {
        val first = name.firstOrNull() ?: return "#"
        return if (first.isLetter()) first.toString().uppercase(Locale.getDefault()) else "#"
    }

    fun collator(): Collator = Collator.getInstance(Locale.getDefault())

    private val turkishAlphabet = listOf(
        "A", "B", "C", "Ç", "D", "E", "F", "G", "Ğ", "H", "I", "İ", "J", "K", "L", "M", "N",
        "O", "Ö", "P", "Q", "R", "S", "Ş", "T", "U", "Ü", "V", "W", "X", "Y", "Z",
    )

    // Letters for the jump grid: the phone language's alphabet plus any other initials in use.
    fun pickerLetters(usedLetters: Set<String>): List<String> {
        val base = if (Locale.getDefault().language == "tr") turkishAlphabet else ('A'..'Z').map { it.toString() }
        val collator = collator()
        return listOf("#") + (base + usedLetters.filter { it != "#" })
            .distinct()
            .sortedWith { a, b -> collator.compare(a, b) }
    }

    fun loadContacts(context: Context): List<ContactSummary> {
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
        )
        val contacts = mutableListOf<ContactSummary>()
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI, projection,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} IS NOT NULL", null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                contacts += ContactSummary(c.getLong(0), c.getString(1), c.getString(2))
            }
        }
        val collator = collator()
        return contacts.sortedWith { a, b -> collator.compare(a.name, b.name) }
    }

    fun loadDetails(context: Context, contactId: Long): ContactDetails? {
        val name = context.contentResolver.query(
            ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId),
            arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: return null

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
        return ContactDetails(contactId, name, phones.distinctBy { it.value }, emails.distinctBy { it.value })
    }

    fun contactUri(contactId: Long): Uri =
        ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)

    fun loadPhoto(context: Context, contactId: Long, large: Boolean): ImageBitmap? = runCatching {
        ContactsContract.Contacts.openContactPhotoInputStream(context.contentResolver, contactUri(contactId), large)
            ?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
    }.getOrNull()
}
