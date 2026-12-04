package tessera.gallery

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** A photo or video on the phone, from Android's media store. */
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val name: String,
    /** When it was taken (or else added), in ms. */
    val takenMs: Long,
    val albumId: String,
    val album: String,
    val durationMs: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0,
    val mime: String = if (isVideo) "video/*" else "image/*",
    /** The folder it's in, like "DCIM/Camera/". */
    val folder: String = "",
) {
    val month: YearMonth get() = YearMonth.from(Instant.ofEpochMilli(takenMs).atZone(ZoneId.systemDefault()))
}

/** One album: a folder with photos or videos in it, newest first. */
data class Album(val id: String, val name: String, val items: List<MediaItem>) {
    val cover: MediaItem get() = items.first()
}

/** What Gallery may read. */
enum class MediaAccess { None, Some, All }

object MediaLibrary {
    /** The permissions to ask for, by Android version. */
    val permissions: Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun access(context: Context): MediaAccess {
        fun granted(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        return when {
            Build.VERSION.SDK_INT >= 33 && granted(Manifest.permission.READ_MEDIA_IMAGES) -> MediaAccess.All
            Build.VERSION.SDK_INT < 33 && granted(Manifest.permission.READ_EXTERNAL_STORAGE) -> MediaAccess.All
            // Android 14: the user shared only some photos.
            Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.Some
            else -> MediaAccess.None
        }
    }

    val filesUri: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

    /** Every photo and video, newest first. Reads the media store: call off the main thread. */
    fun load(context: Context): List<MediaItem> {
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )
        val items = mutableListOf<MediaItem>()
        runCatching {
            context.contentResolver.query(filesUri, projection, selection, args, null)?.use { c ->
                val id = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val type = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val name = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val taken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val added = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val bucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
                val bucketName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val duration = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
                val width = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val height = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val size = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val mime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val path = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                while (c.moveToNext()) {
                    val itemId = c.getLong(id)
                    val video = c.getInt(type) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val takenMs = c.getLong(taken).takeIf { it > 0 } ?: (c.getLong(added) * 1000)
                    items += MediaItem(
                        id = itemId,
                        uri = ContentUris.withAppendedId(base, itemId),
                        isVideo = video,
                        name = c.getString(name).orEmpty(),
                        takenMs = takenMs,
                        albumId = c.getString(bucket).orEmpty(),
                        album = c.getString(bucketName) ?: "photos",
                        durationMs = c.getLong(duration),
                        width = c.getInt(width),
                        height = c.getInt(height),
                        sizeBytes = c.getLong(size),
                        mime = c.getString(mime) ?: if (video) "video/*" else "image/*",
                        folder = c.getString(path).orEmpty(),
                    )
                }
            }
        }
        return items.sortedByDescending { it.takenMs }
    }

    /** Albums, the camera's first, then the rest by their newest photo. */
    fun albums(items: List<MediaItem>): List<Album> =
        items.groupBy { it.albumId }
            .map { (id, list) -> Album(id, list.first().album, list) }
            .sortedWith(compareByDescending<Album> { it.isCamera() }.thenByDescending { it.cover.takenMs })

    private fun Album.isCamera() = items.first().folder.startsWith("DCIM/Camera", ignoreCase = true)

    // Thumbnails stay in memory while the app runs; about a sixth of what the app may use.
    private val thumbnails = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun cachedThumbnail(item: MediaItem, px: Int): ImageBitmap? = thumbnails.get("${item.id}@$px")

    /** A square-ish thumbnail about [px] across. Slow: call off the main thread. */
    fun thumbnail(context: Context, item: MediaItem, px: Int): ImageBitmap? {
        val key = "${item.id}@$px"
        thumbnails.get(key)?.let { return it }
        val bitmap: Bitmap = runCatching { context.contentResolver.loadThumbnail(item.uri, Size(px, px), null) }.getOrNull()
            ?: return null
        return bitmap.asImageBitmap().also { thumbnails.put(key, it) }
    }
}

/** Favourites are Gallery's own list, kept on the phone. */
class Favourites(context: Context) {
    private val prefs = context.getSharedPreferences("favourites", Context.MODE_PRIVATE)

    fun all(): Set<Long> = prefs.getStringSet(KEY, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    fun set(id: Long, favourite: Boolean): Set<Long> {
        val next = if (favourite) all() + id else all() - id
        prefs.edit().putStringSet(KEY, next.map { it.toString() }.toSet()).apply()
        return next
    }

    private companion object {
        const val KEY = "ids"
    }
}
