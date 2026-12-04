package tessera.music

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.text.Collator
import java.util.Locale

/** A song on the phone, from Android's media store. */
data class Song(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    /** Disc and track, as the media store keeps them (1003 is disc 1, track 3). */
    val track: Int = 0,
    /** The folder it's in, like "Music/Daft Punk/". */
    val folder: String = "",
) {
    val albumArt: Uri get() = albumArtUri(albumId)
}

fun albumArtUri(albumId: Long): Uri = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId)

data class Album(val id: Long, val title: String, val artist: String, val songs: List<Song>)

data class Artist(val name: String, val albums: List<Album>, val songs: List<Song>)

/** Songs grouped as Windows Phone's music collection showed them: artists, albums, songs. */
class Library(songs: List<Song>, locale: Locale = Locale.getDefault()) {
    private val collator: Collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
    private val byName = Comparator<String> { a, b -> collator.compare(sortKey(a), sortKey(b)) }

    val songs: List<Song> = songs.sortedWith(compareBy(byName) { it.title })

    val albums: List<Album> = songs.groupBy { it.albumId }
        .map { (id, list) ->
            val sorted = list.sortedWith(compareBy<Song> { it.track }.thenBy(byName) { it.title })
            // The album's artist: the one most of its songs name (compilations say "various artists").
            val artists = list.groupingBy { it.artist }.eachCount()
            val artist = if (artists.size > 2) VARIOUS_ARTISTS else artists.maxBy { it.value }.key
            Album(id, list.first().album, artist, sorted)
        }
        .sortedWith(compareBy(byName) { it.title })

    val artists: List<Artist> = songs.groupBy { it.artist }
        .map { (name, list) ->
            val albumIds = list.map { it.albumId }.toSet()
            Artist(name, albums.filter { it.id in albumIds }, list.sortedWith(compareBy(byName) { it.title }))
        }
        .sortedWith(compareBy(byName) { it.name })

    fun album(id: Long): Album? = albums.firstOrNull { it.id == id }

    fun artist(name: String): Artist? = artists.firstOrNull { it.name == name }

    companion object {
        const val UNKNOWN_ARTIST = "unknown artist"
        const val VARIOUS_ARTISTS = "various artists"

        /** "The Beatles" sorts under B, as music players do. */
        fun sortKey(name: String): String = name.removePrefix("The ").removePrefix("the ")

        /** The group letter in the user's locale; "#" for numbers and symbols. */
        fun letter(name: String, locale: Locale = Locale.getDefault()): String {
            val first = sortKey(name).firstOrNull() ?: return "#"
            return if (first.isLetter()) first.toString().uppercase(locale) else "#"
        }
    }
}

/** What Music may read. */
enum class MusicAccess { None, All }

object MusicStore {
    val permission: String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun access(context: Context): MusicAccess =
        if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) MusicAccess.All else MusicAccess.None

    /**
     * Every song: music only (no ringtones, alarms, notification sounds or podcasts) and at least
     * [MIN_LENGTH_MS] long, so voice notes and app sounds stay out. Folders are filtered later,
     * by [MusicFolders]. Reads the media store: call off the main thread.
     */
    fun load(context: Context): List<Song> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.RELATIVE_PATH,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0" +
            " AND ${MediaStore.Audio.Media.IS_RINGTONE} = 0" +
            " AND ${MediaStore.Audio.Media.IS_NOTIFICATION} = 0" +
            " AND ${MediaStore.Audio.Media.IS_ALARM} = 0" +
            " AND ${MediaStore.Audio.Media.IS_PODCAST} = 0" +
            " AND ${MediaStore.Audio.Media.DURATION} >= $MIN_LENGTH_MS"
        val songs = mutableListOf<Song>()
        runCatching {
            context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    songs += Song(
                        id = id,
                        uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                        title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "untitled",
                        artist = c.getString(2)?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING } ?: Library.UNKNOWN_ARTIST,
                        album = c.getString(3)?.takeIf { it.isNotBlank() } ?: "unknown album",
                        albumId = c.getLong(4),
                        durationMs = c.getLong(5),
                        track = c.getInt(6),
                        folder = c.getString(7).orEmpty(),
                    )
                }
            }
        }
        return songs
    }

    const val MIN_LENGTH_MS = 30_000L
}

/**
 * Which folders Music plays from. Every folder is in, except ones that hold voice notes, call
 * recordings and app sounds; the user can turn any folder on or off.
 */
class MusicFolders(context: Context) {
    private val prefs = context.getSharedPreferences("folders", Context.MODE_PRIVATE)

    fun included(folder: String): Boolean = when (folder) {
        in set(KEY_IN) -> true
        in set(KEY_OUT) -> false
        else -> !outByDefault(folder)
    }

    fun set(folder: String, include: Boolean) {
        val inside = set(KEY_IN) - folder
        val outside = set(KEY_OUT) - folder
        prefs.edit()
            .putStringSet(KEY_IN, if (include) inside + folder else inside)
            .putStringSet(KEY_OUT, if (include) outside else outside + folder)
            .apply()
    }

    private fun set(key: String): Set<String> = prefs.getStringSet(key, emptySet()).orEmpty()

    companion object {
        private const val KEY_IN = "in"
        private const val KEY_OUT = "out"

        // WhatsApp's and Telegram's voice notes and audio, recorders, call recordings, system sounds.
        private val leftOut = listOf(
            "whatsapp", "telegram", "voice", "recorder", "recording", "callrecord", "call record",
            "ringtones", "notifications", "alarms", "podcasts",
        )

        fun outByDefault(folder: String): Boolean {
            val lower = folder.lowercase(Locale.ROOT)
            return leftOut.any { it in lower }
        }
    }
}
