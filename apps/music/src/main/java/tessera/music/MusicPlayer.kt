package tessera.music

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/** What's playing, for the now playing page and the strip under the lists. */
data class NowPlaying(
    val title: String,
    val artist: String,
    val album: String = "",
    /** An album cover (content://) or a station's logo (https://). */
    val artwork: Uri? = null,
    val playing: Boolean = false,
    val durationMs: Long = 0,
    val radio: Boolean = false,
    /** What a radio station says is on now, when it says. */
    val onAir: String? = null,
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.Off,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    /** The station, when it's the radio. */
    val station: Station? = null,
)

enum class Repeat { Off, All, One }

/** What the playback buttons do: the app's player, or nothing in renders. */
interface PlayerActions {
    fun playSongs(songs: List<Song>, start: Int = 0, shuffle: Boolean = false) {}
    fun playStation(station: Station) {}
    fun toggle() {}
    fun next() {}
    fun previous() {}
    fun seekTo(ms: Long) {}
    fun setShuffle(on: Boolean) {}
    fun setRepeat(repeat: Repeat) {}
    fun position(): Long = 0
}

/** Talks to [MusicService] through a media controller. */
class MusicPlayer(private val context: Context) : PlayerActions {
    var now by mutableStateOf<NowPlaying?>(null)
        private set

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = update(player)
    }

    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            update(c)
            pending.forEach { it(c) }
            pending.clear()
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
    }

    private fun withController(block: (MediaController) -> Unit) {
        controller?.let(block) ?: run {
            pending += block
            connect()
        }
    }

    private fun update(player: Player) {
        val item = player.currentMediaItem
        if (item == null) {
            now = null
            return
        }
        val meta = item.mediaMetadata
        val radio = item.mediaId.startsWith(RADIO)
        // A station's stream names the song on air (ICY); the item keeps the station's own name.
        val live = player.mediaMetadata.title?.toString()?.takeIf { radio && it.isNotBlank() && it != meta.title?.toString() }
        now = NowPlaying(
            title = meta.title?.toString().orEmpty(),
            artist = meta.artist?.toString().orEmpty(),
            album = meta.albumTitle?.toString().orEmpty(),
            artwork = meta.artworkUri,
            playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
            durationMs = player.duration.takeIf { it > 0 } ?: 0,
            radio = radio,
            onAir = live,
            shuffle = player.shuffleModeEnabled,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> Repeat.All
                Player.REPEAT_MODE_ONE -> Repeat.One
                else -> Repeat.Off
            },
            hasNext = player.hasNextMediaItem(),
            hasPrevious = !radio,
            station = if (radio) meta.extras?.getString(STATION)?.let { runCatching { RadioBrowser.station(org.json.JSONObject(it)) }.getOrNull() } else null,
        )
    }

    override fun playSongs(songs: List<Song>, start: Int, shuffle: Boolean) = withController { c ->
        c.shuffleModeEnabled = shuffle
        c.setMediaItems(songs.map { it.toMediaItem() }, if (shuffle) (songs.indices).random() else start, 0)
        c.prepare()
        c.play()
    }

    override fun playStation(station: Station) = withController { c ->
        c.shuffleModeEnabled = false
        c.setMediaItem(station.toMediaItem())
        c.prepare()
        c.play()
        Thread { RadioBrowser.click(station) }.start()
    }

    override fun toggle() = withController { c -> if (c.playWhenReady) c.pause() else { if (c.playbackState == Player.STATE_ENDED) c.seekTo(0, 0); c.play() } }

    override fun next() = withController { it.seekToNext() }

    override fun previous() = withController { it.seekToPrevious() }

    override fun seekTo(ms: Long) = withController { it.seekTo(ms) }

    override fun setShuffle(on: Boolean) = withController { it.shuffleModeEnabled = on }

    override fun setRepeat(repeat: Repeat) = withController {
        it.repeatMode = when (repeat) {
            Repeat.Off -> Player.REPEAT_MODE_OFF
            Repeat.All -> Player.REPEAT_MODE_ALL
            Repeat.One -> Player.REPEAT_MODE_ONE
        }
    }

    override fun position(): Long = controller?.currentPosition ?: 0

    companion object {
        const val SONG = "song:"
        const val RADIO = "radio:"
        const val STATION = "tessera.station"
    }
}

fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(MusicPlayer.SONG + id)
    .setUri(uri)
    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(albumArt)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build(),
    )
    .build()

fun Station.toMediaItem(): MediaItem {
    val uri = Uri.parse(url)
    return MediaItem.Builder()
        .setMediaId(MusicPlayer.RADIO + uuid)
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(name)
                .setArtist(subtitle)
                .setArtworkUri(favicon.takeIf { it.startsWith("http") }?.let(Uri::parse))
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                .setExtras(Bundle().apply { putString(MusicPlayer.STATION, toJson().toString()) })
                .build(),
        )
        .build()
}
