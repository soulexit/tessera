package tessera.contacts

import android.content.Context
import android.provider.ContactsContract
import java.text.Normalizer
import java.util.Locale

/** One phone number of a contact, as the keypad searches them. */
data class PhoneEntry(
    val contactId: Long,
    val name: String,
    val number: String,
    val label: String,
) {
    internal val digits = number.filter { it.isDigit() }
    internal val nameKeys: List<String> = keypadWords(name)
}

/**
 * Every contact's phone numbers, for the keypad's matches (Windows Phone's smart dial): typed
 * digits match part of a number, or a name spelled with the keypad letters (2 = abc, …).
 */
class PhoneBook private constructor(private val entries: List<PhoneEntry>) {

    /** People matching the typed digits, best first, one number each; empty under three digits. */
    fun match(typed: String, max: Int = 4): List<PhoneEntry> {
        val digits = typed.filter { it.isDigit() }
        if (digits.length < MIN_DIGITS) return emptyList()
        val byName = entries.filter { entry -> entry.nameKeys.any { it.startsWith(digits) } }
        val byNumber = entries.filter { it.digits.contains(digits) }
        return (byName + byNumber).distinctBy { it.contactId }.take(max)
    }

    companion object {
        const val MIN_DIGITS = 3

        /** Reads the phone book. Blocking: call off the main thread. */
        fun load(context: Context): PhoneBook {
            if (!Contacts.canRead(context)) return PhoneBook(emptyList())
            val entries = mutableListOf<PhoneEntry>()
            val res = context.resources
            runCatching {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        ContactsContract.CommonDataKinds.Phone.LABEL,
                    ),
                    null, null, null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val number = c.getString(2)?.takeIf { it.isNotBlank() } ?: continue
                        val type = if (c.isNull(3)) 0 else c.getInt(3)
                        val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(res, type, c.getString(4))
                        entries += PhoneEntry(c.getLong(0), c.getString(1) ?: number, number, label.toString().lowercase(Locale.getDefault()))
                    }
                }
            }
            val collator = Contacts.collator()
            return PhoneBook(entries.sortedWith { a, b -> collator.compare(a.name, b.name) })
        }
    }
}

private val keypad = mapOf(
    'a' to '2', 'b' to '2', 'c' to '2', 'd' to '3', 'e' to '3', 'f' to '3',
    'g' to '4', 'h' to '4', 'i' to '4', 'j' to '5', 'k' to '5', 'l' to '5',
    'm' to '6', 'n' to '6', 'o' to '6', 'p' to '7', 'q' to '7', 'r' to '7', 's' to '7',
    't' to '8', 'u' to '8', 'v' to '8', 'w' to '9', 'x' to '9', 'y' to '9', 'z' to '9',
)

/**
 * A name as keypad digits, once from each word on ("Ali Yılmaz" → "254", "945629", and the whole
 * "254945629"), so typing a first or last name finds the person. Turkish and other accented
 * letters count as their plain letter (ç → c, ı → i, ş → s).
 */
internal fun keypadWords(name: String): List<String> {
    val plain = Normalizer.normalize(name.replace('ı', 'i').replace('İ', 'I'), Normalizer.Form.NFD)
        .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        .lowercase(Locale.ROOT)
    val words = plain.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    val keys = words.map { word -> word.map { keypad[it] ?: it }.joinToString("") }
    return keys.indices.map { i -> keys.drop(i).joinToString("") }
}
