package tessera.people

import android.content.ContentProviderOperation
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.Locale
import tessera.contacts.Contacts

/** One person read from a .vcf file. */
data class VCard(
    val name: String,
    val given: String? = null,
    val family: String? = null,
    val phones: List<Pair<Int, String>> = emptyList(),
    val emails: List<Pair<Int, String>> = emptyList(),
    val organization: String? = null,
    val photo: ByteArray? = null,
)

data class ImportResult(val added: Int, val skipped: Int)

/**
 * Reads vCard (.vcf) files, versions 2.1 to 4.0, including the quoted-printable names older phones
 * wrote (Turkish letters were often stored that way), and adds them to the phone's contacts.
 */
object VCardImport {
    /** Adds every person in the file at [uri], skipping names already in the contacts. Blocking. */
    fun import(context: Context, uri: Uri): ImportResult {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return ImportResult(0, 0)
        val cards = parse(bytes)
        val existing = Contacts.load(context).map { it.name.lowercase(Locale.getDefault()) }.toMutableSet()
        var added = 0
        var skipped = 0
        for (card in cards) {
            val key = card.name.lowercase(Locale.getDefault())
            if (card.name.isBlank() || key in existing) {
                skipped++
                continue
            }
            if (insert(context, card)) {
                added++
                existing += key
            } else {
                skipped++
            }
        }
        return ImportResult(added, skipped)
    }

    fun parse(bytes: ByteArray): List<VCard> {
        val text = String(bytes, Charsets.UTF_8).replace("\r\n", "\n").replace('\r', '\n')
        val cards = mutableListOf<VCard>()
        var lines = mutableListOf<String>()
        var inCard = false
        for (line in unfold(text)) {
            when {
                line.equals("BEGIN:VCARD", ignoreCase = true) -> { inCard = true; lines = mutableListOf() }
                line.equals("END:VCARD", ignoreCase = true) -> { if (inCard) card(lines)?.let { cards += it }; inCard = false }
                inCard -> lines += line
            }
        }
        return cards
    }

    // Joins continuation lines: a leading space or tab continues the line before, and in
    // quoted-printable values a line ending in "=" continues on the next.
    private fun unfold(text: String): List<String> {
        val out = mutableListOf<String>()
        for (raw in text.split('\n')) {
            val last = out.lastOrNull()
            when {
                raw.isEmpty() -> continue
                (raw[0] == ' ' || raw[0] == '\t') && last != null -> out[out.lastIndex] = last + raw.substring(1)
                last != null && last.endsWith("=") && last.contains("QUOTED-PRINTABLE", ignoreCase = true) ->
                    out[out.lastIndex] = last.dropLast(1) + raw
                else -> out += raw
            }
        }
        return out
    }

    private fun card(lines: List<String>): VCard? {
        var fn: String? = null
        var given: String? = null
        var family: String? = null
        val phones = mutableListOf<Pair<Int, String>>()
        val emails = mutableListOf<Pair<Int, String>>()
        var org: String? = null
        var photo: ByteArray? = null
        for (line in lines) {
            val colon = line.indexOf(':').takeIf { it > 0 } ?: continue
            val head = line.substring(0, colon)
            val parts = head.split(';')
            // "item1.TEL" style groups: the property is after the dot.
            val property = parts[0].substringAfterLast('.').uppercase(Locale.ROOT)
            val params = parts.drop(1).map { it.uppercase(Locale.ROOT) }
            val raw = line.substring(colon + 1)
            when (property) {
                "FN" -> fn = value(raw, params)
                "N" -> {
                    val n = value(raw, params).split(';')
                    family = n.getOrNull(0)?.takeIf { it.isNotBlank() }
                    given = n.getOrNull(1)?.takeIf { it.isNotBlank() }
                }
                "TEL" -> value(raw, params).takeIf { it.isNotBlank() }?.let { phones += phoneType(params) to it }
                "EMAIL" -> value(raw, params).takeIf { it.isNotBlank() }?.let { emails += emailType(params) to it }
                "ORG" -> org = value(raw, params).split(';').firstOrNull()?.takeIf { it.isNotBlank() }
                "PHOTO" -> if (params.any { "BASE64" in it || it == "ENCODING=B" }) {
                    photo = runCatching { Base64.decode(raw, Base64.DEFAULT) }.getOrNull()
                } else if (raw.startsWith("data:", ignoreCase = true)) {
                    photo = runCatching { Base64.decode(raw.substringAfter(','), Base64.DEFAULT) }.getOrNull()
                }
            }
        }
        val name = fn?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(given, family).joinToString(" ").takeIf { it.isNotBlank() }
            ?: org
            ?: phones.firstOrNull()?.second
            ?: return null
        return VCard(name.trim(), given, family, phones, emails, org, photo)
    }

    // Decodes quoted-printable and the charset it names, and vCard's escaped characters.
    private fun value(raw: String, params: List<String>): String {
        val charset = params.firstOrNull { it.startsWith("CHARSET=") }?.substringAfter('=')
            ?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
        val decoded = if (params.any { it.contains("QUOTED-PRINTABLE") }) {
            String(quotedPrintable(raw), charset)
        } else {
            raw
        }
        return decoded.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")
    }

    private fun quotedPrintable(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '=' && i + 3 <= text.length) {
                val byte = text.substring(i + 1, i + 3).toIntOrNull(16)
                if (byte != null) {
                    out.write(byte)
                    i += 3
                    continue
                }
            }
            out.write(ch.code and 0xFF)
            i++
        }
        return out.toByteArray()
    }

    private fun phoneType(params: List<String>): Int {
        val all = params.joinToString(",")
        return when {
            "CELL" in all -> CommonDataKinds.Phone.TYPE_MOBILE
            "HOME" in all -> CommonDataKinds.Phone.TYPE_HOME
            "WORK" in all -> CommonDataKinds.Phone.TYPE_WORK
            else -> CommonDataKinds.Phone.TYPE_OTHER
        }
    }

    private fun emailType(params: List<String>): Int {
        val all = params.joinToString(",")
        return when {
            "HOME" in all -> CommonDataKinds.Email.TYPE_HOME
            "WORK" in all -> CommonDataKinds.Email.TYPE_WORK
            else -> CommonDataKinds.Email.TYPE_OTHER
        }
    }

    // Adds the person to the phone's own contacts (no sync account).
    private fun insert(context: Context, card: VCard): Boolean = runCatching {
        val ops = arrayListOf<ContentProviderOperation>()
        ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
            .build()
        fun data(mime: String) = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, mime)
        ops += data(CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
            .withValue(CommonDataKinds.StructuredName.DISPLAY_NAME, card.name)
            .withValue(CommonDataKinds.StructuredName.GIVEN_NAME, card.given)
            .withValue(CommonDataKinds.StructuredName.FAMILY_NAME, card.family)
            .build()
        card.phones.distinctBy { Contacts.normalize(it.second) }.forEach { (type, number) ->
            ops += data(CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                .withValue(CommonDataKinds.Phone.NUMBER, number)
                .withValue(CommonDataKinds.Phone.TYPE, type)
                .build()
        }
        card.emails.distinctBy { it.second }.forEach { (type, address) ->
            ops += data(CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                .withValue(CommonDataKinds.Email.ADDRESS, address)
                .withValue(CommonDataKinds.Email.TYPE, type)
                .build()
        }
        card.organization?.let {
            ops += data(CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
                .withValue(CommonDataKinds.Organization.COMPANY, it)
                .build()
        }
        card.photo?.takeIf { it.size < MAX_PHOTO_BYTES }?.let {
            ops += data(CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
                .withValue(CommonDataKinds.Photo.PHOTO, it)
                .build()
        }
        context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        true
    }.getOrDefault(false)

    private const val MAX_PHOTO_BYTES = 900_000
}
