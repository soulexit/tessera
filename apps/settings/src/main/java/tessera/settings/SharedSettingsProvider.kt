package tessera.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import tessera.core.TesseraBackgrounds
import tessera.core.TesseraSettings
import java.io.FileNotFoundException

// Publishes the shared settings as key/value rows. Readable by any app; Tessera's own apps (the
// manifest's write permission) may change the few in TesseraSettings.WRITABLE_KEYS.
class SharedSettingsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val cursor = MatrixCursor(arrayOf(TesseraSettings.COLUMN_KEY, TesseraSettings.COLUMN_VALUE))
        SettingsStore(checkNotNull(context)).all().forEach { (key, value) -> cursor.addRow(arrayOf(key, value)) }
        cursor.setNotificationUri(checkNotNull(context).contentResolver, TesseraSettings.CONTENT_URI)
        return cursor
    }

    override fun getType(uri: Uri): String =
        if (backgroundName(uri) != null) "image/jpeg" else "vnd.android.cursor.dir/vnd.tessera.settings"

    // The chosen start and lock photos, read-only. The manifest limits /background to Tessera's own apps.
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException("Backgrounds are read-only")
        val name = backgroundName(uri) ?: throw FileNotFoundException(uri.toString())
        val file = SettingsStore.backgroundFile(checkNotNull(context), name)
        if (!file.exists()) throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun backgroundName(uri: Uri): String? = uri.pathSegments.takeIf { it.size == 2 && it[0] == "background" }
        ?.get(1)?.takeIf { it == TesseraBackgrounds.START || it == TesseraBackgrounds.LOCK }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Shared settings are read-only")

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
        val key = values?.getAsString(TesseraSettings.COLUMN_KEY) ?: return 0
        val value = values.getAsString(TesseraSettings.COLUMN_VALUE) ?: return 0
        return if (SettingsStore(checkNotNull(context)).setFromApp(key, value)) 1 else 0
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Shared settings are read-only")
}
