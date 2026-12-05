package tessera.files

import android.content.Context
import androidx.annotation.StringRes
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.util.Locale

/** What a file is, for its glyph and for the app that opens it. */
enum class FileKind { Folder, Image, Audio, Video, Archive, Document }

/** One file or folder in a listing. */
data class FileEntry(
    val file: File,
    val name: String = file.name,
    val isFolder: Boolean = file.isDirectory,
    val size: Long = if (isFolder) 0 else file.length(),
    val modified: Long = file.lastModified(),
    /** Items inside, for folders (hidden ones not counted). */
    val children: Int = if (isFolder) file.list()?.count { !it.startsWith('.') } ?: 0 else 0,
) {
    val path: String get() = file.absolutePath
    val mime: String? get() = mimeOf(name)
    val kind: FileKind get() = when {
        isFolder -> FileKind.Folder
        mime?.startsWith("image/") == true -> FileKind.Image
        mime?.startsWith("audio/") == true -> FileKind.Audio
        mime?.startsWith("video/") == true -> FileKind.Video
        extension(name) in ARCHIVES -> FileKind.Archive
        else -> FileKind.Document
    }
}

/** A place files live: the phone's own storage or a memory card. */
data class StorageRoot(val name: String, val dir: File, val removable: Boolean)

enum class FileSort(@StringRes val label: Int, @StringRes val reverseLabel: Int) {
    Name(R.string.sort_name, R.string.sort_name_r),
    Date(R.string.sort_date, R.string.sort_date_r),
    Size(R.string.sort_size, R.string.sort_size_r),
    Type(R.string.sort_type, R.string.sort_type_r),
}

/** A sort and its direction; [reversed] flips the usual order (folders still come first). */
data class SortOrder(val sort: FileSort, val reversed: Boolean = false) {
    @get:StringRes val label: Int get() = if (reversed) sort.reverseLabel else sort.label

    companion object {
        val all = FileSort.entries.flatMap { listOf(SortOrder(it), SortOrder(it, reversed = true)) }
    }
}

private val ARCHIVES = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "apk")

private fun extension(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

// For when Android's own table doesn't know an extension.
private val COMMON_TYPES = mapOf(
    "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif", "webp" to "image/webp", "heic" to "image/heic",
    "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac", "ogg" to "audio/ogg", "opus" to "audio/opus", "flac" to "audio/flac", "wav" to "audio/wav",
    "mp4" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm", "3gp" to "video/3gpp", "mov" to "video/quicktime",
    "pdf" to "application/pdf", "txt" to "text/plain", "zip" to "application/zip", "apk" to "application/vnd.android.package-archive",
)

fun mimeOf(name: String): String? = extension(name).let { COMMON_TYPES[it] ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }

/** Reading, changing and finding files on the phone's shared storage. Blocking: call off the main thread. */
object FileStore {

    /** The phone's storage first, then any memory cards. */
    fun roots(context: Context): List<StorageRoot> {
        val phone = StorageRoot(context.getString(R.string.phone), Environment.getExternalStorageDirectory(), removable = false)
        // Each volume's app folder is <root>/Android/data/<package>/files: its root is four levels up.
        val cards = context.getExternalFilesDirs(null).drop(1).filterNotNull().mapNotNull { appDir ->
            generateSequence(appDir) { it.parentFile }.drop(4).firstOrNull()
        }.filter { it.canRead() }
        return listOf(phone) + cards.mapIndexed { i, dir ->
            StorageRoot(if (cards.size == 1) context.getString(R.string.sd_card) else context.getString(R.string.sd_card_n, i + 1), dir, removable = true)
        }
    }

    /** The folders people look in most, when they exist. */
    fun shortcuts(context: Context): List<Pair<String, File>> = listOf(
        R.string.downloads to Environment.DIRECTORY_DOWNLOADS,
        R.string.documents to Environment.DIRECTORY_DOCUMENTS,
        R.string.camera to Environment.DIRECTORY_DCIM,
        R.string.pictures to Environment.DIRECTORY_PICTURES,
        R.string.music to Environment.DIRECTORY_MUSIC,
        R.string.videos to Environment.DIRECTORY_MOVIES,
    ).map { (label, type) -> context.getString(label) to Environment.getExternalStoragePublicDirectory(type) }
        .filter { it.second.isDirectory }

    /** A folder's contents, folders first, hidden files left out. Null if it can't be read. */
    fun list(dir: File, order: SortOrder): List<FileEntry>? {
        val sort = order.sort
        val files = dir.listFiles() ?: return null
        val entries = files.filter { !it.name.startsWith('.') }.map { FileEntry(it) }
        val byName = compareBy<FileEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        val within = when (sort) {
            FileSort.Name -> byName
            FileSort.Date -> compareByDescending<FileEntry> { it.modified }.then(byName)
            FileSort.Size -> compareByDescending<FileEntry> { if (it.isFolder) it.children.toLong() else it.size }.then(byName)
            FileSort.Type -> compareBy<FileEntry> { extension(it.name) }.then(byName)
        }
        return entries.sortedWith(compareByDescending<FileEntry> { it.isFolder }.then(if (order.reversed) within.reversed() else within))
    }

    /** The newest files anywhere on the phone (needs access to all files). */
    fun recent(context: Context, max: Int = 60): List<FileEntry> = runCatching {
        val uri = MediaStore.Files.getContentUri("external")
        @Suppress("DEPRECATION") val dataColumn = MediaStore.Files.FileColumns.DATA
        context.contentResolver.query(
            uri,
            arrayOf(dataColumn),
            "${MediaStore.Files.FileColumns.MIME_TYPE} IS NOT NULL AND $dataColumn NOT LIKE '%/.%'",
            null,
            "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC",
        )?.use { c ->
            buildList {
                while (c.moveToNext() && size < max) {
                    val file = File(c.getString(0) ?: continue)
                    if (file.isFile) add(FileEntry(file))
                }
            }
        }
    }.getOrNull().orEmpty()

    /** A name not yet used in [dir]: "notes.txt", then "notes (2).txt", … */
    fun freeName(dir: File, name: String): String {
        if (!File(dir, name).exists()) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 && !File(dir, name).isDirectory } ?: name.length
        val base = name.substring(0, dot)
        val ext = name.substring(dot)
        return generateSequence(2) { it + 1 }.map { "$base ($it)$ext" }.first { !File(dir, it).exists() }
    }

    fun newFolder(dir: File, name: String): Boolean = File(dir, name.trim()).mkdir()

    fun rename(context: Context, file: File, name: String): File? {
        val target = File(file.parentFile, name.trim())
        if (target.exists() || !file.renameTo(target)) return null
        scan(context, file, target)
        return target
    }

    /** Deletes files and folders; returns how many couldn't be deleted. */
    fun delete(context: Context, files: List<File>): Int {
        val failed = files.count { !it.deleteRecursively() }
        scan(context, *files.toTypedArray())
        return failed
    }

    /** Copies or moves files into [dir], keeping both when a name is taken; returns how many failed. */
    fun paste(context: Context, files: List<File>, dir: File, move: Boolean): Int {
        var failed = 0
        val changed = mutableListOf<File>()
        for (file in files) {
            // A folder can't go inside itself.
            if (dir.absolutePath == file.absolutePath || dir.absolutePath.startsWith(file.absolutePath + File.separator)) {
                failed++; continue
            }
            if (move && file.parentFile?.absolutePath == dir.absolutePath) continue
            val target = File(dir, freeName(dir, file.name))
            val ok = runCatching {
                if (move && file.renameTo(target)) return@runCatching true
                file.copyRecursively(target, overwrite = false) && (!move || file.deleteRecursively())
            }.getOrDefault(false)
            if (ok) { changed += target; if (move) changed += file } else failed++
        }
        scan(context, *changed.toTypedArray())
        return failed
    }

    /** Tells Android's media library about changed files, so galleries and music players see them. */
    private fun scan(context: Context, vararg files: File) {
        val paths = files.flatMap { f -> if (f.isDirectory) f.walk().map { it.absolutePath }.toList() else listOf(f.absolutePath) }
        if (paths.isNotEmpty()) MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
    }
}
