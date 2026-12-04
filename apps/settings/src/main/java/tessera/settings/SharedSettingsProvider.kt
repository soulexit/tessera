package tessera.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import tessera.core.TesseraSettings

// Publishes the shared settings as key/value rows. Read-only: other apps can't change them.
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

    override fun getType(uri: Uri): String = "vnd.android.cursor.dir/vnd.tessera.settings"

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Shared settings are read-only")

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Shared settings are read-only")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Shared settings are read-only")
}
