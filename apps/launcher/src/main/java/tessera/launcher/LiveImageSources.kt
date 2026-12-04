package tessera.launcher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.ContactsContract
import android.provider.MediaStore
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import tessera.tiles.TileData
import tessera.tiles.TileImageStyle

/** What pictures a tile can show as live images: the phone's photos, or contacts' photos. */
enum class LiveImageKind(val style: TileImageStyle) {
    Photos(TileImageStyle.Slideshow),
    People(TileImageStyle.Mosaic),
    ;

    /** The Android permission that reading these pictures needs. */
    val permission: String
        get() = when (this) {
            Photos -> if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
            People -> Manifest.permission.READ_CONTACTS
        }

    fun allowed(context: Context) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        private val galleries = setOf(
            "org.lineageos.glimpse", "com.android.gallery3d", "com.google.android.apps.photos", "com.sec.android.gallery3d",
        )
        private val contacts = setOf("tessera.people", "com.android.contacts", "com.google.android.contacts")

        /** The kind of pictures [tile] can show, or null if it has none. */
        fun of(tile: TileData): LiveImageKind? = when {
            tile.id == "photos" || tile.packageName in galleries -> Photos
            tile.id == "people" || tile.packageName in contacts -> People
            else -> null
        }
    }
}

/** Reads the pictures for live images, as small thumbnails. Blocking: call off the main thread. */
object LiveImageSources {
    private const val THUMB = 256

    fun load(context: Context, kind: LiveImageKind, max: Int = 24): List<ImageBitmap> {
        if (!kind.allowed(context)) return emptyList()
        return runCatching {
            when (kind) {
                LiveImageKind.Photos -> photos(context, max)
                LiveImageKind.People -> contacts(context, max)
            }
        }.getOrDefault(emptyList())
    }

    // The most recent photos, newest first.
    private fun photos(context: Context, max: Int): List<ImageBitmap> {
        val resolver = context.contentResolver
        val ids = mutableListOf<Long>()
        resolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Images.Media._ID),
            null,
            null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC",
        )?.use { c -> while (c.moveToNext() && ids.size < max) ids += c.getLong(0) }
        return ids.mapNotNull { id ->
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
            runCatching { resolver.loadThumbnail(uri, Size(THUMB, THUMB), null).asImageBitmap() }.getOrNull()
        }
    }

    // Favourites' photos, as Windows Phone's People tile showed; any contacts' when there are no favourites with one.
    private fun contacts(context: Context, max: Int): List<ImageBitmap> {
        val resolver = context.contentResolver
        fun photoUris(starredOnly: Boolean): List<String> {
            val uris = mutableListOf<String>()
            val filter = "${ContactsContract.Contacts.PHOTO_THUMBNAIL_URI} IS NOT NULL" +
                if (starredOnly) " AND ${ContactsContract.Contacts.STARRED} = 1" else ""
            resolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI),
                filter,
                null,
                null,
            )?.use { c -> while (c.moveToNext() && uris.size < max) c.getString(0)?.let { uris += it } }
            return uris
        }
        val uris = photoUris(starredOnly = true).ifEmpty { photoUris(starredOnly = false) }
        return uris.mapNotNull { uri ->
            runCatching {
                resolver.openInputStream(android.net.Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
            }.getOrNull()
        }
    }
}
