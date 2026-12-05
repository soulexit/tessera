package tessera.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tessera.testing.TesseraRender

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class MusicRenders {
    @get:Rule val tessera = TesseraRender()

    private val palette = listOf(
        0xFF2B5876 to 0xFF4E4376, 0xFFE76F51 to 0xFFF4A261, 0xFF2A9D8F to 0xFF264653,
        0xFFE9C46A to 0xFFF4A261, 0xFF8E44AD to 0xFF3498DB, 0xFF16A085 to 0xFFF4D03F,
    )

    private fun painted(seed: Int, px: Int): ImageBitmap {
        val (a, b) = palette[Math.floorMod(seed, palette.size)]
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawRect(0f, 0f, px.toFloat(), px.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, px.toFloat(), px.toFloat(), a.toInt(), b.toInt(), Shader.TileMode.CLAMP)
        })
        return bitmap.asImageBitmap()
    }

    // Album 30 has no cover, to show the accent square Windows Phone used.
    private val artwork = object : Artwork {
        override fun album(albumId: Long, px: Int): ImageBitmap? = if (albumId == 30L) null else painted(albumId.toInt(), px)
        override fun station(url: String, px: Int): ImageBitmap? = if (url.isEmpty()) null else painted(url.length, px)
    }

    private var nextId = 0L
    private fun album(albumId: Long, artist: String, album: String, vararg titles: String) = titles.mapIndexed { i, t ->
        val id = ++nextId
        Song(id, Uri.parse("content://media/external/audio/media/$id"), t, artist, album, albumId, 180_000L + id * 7_000, i + 1)
    }

    private val songs = album(10, "Daft Punk", "Discovery", "One More Time", "Aerodynamic", "Digital Love", "Harder, Better, Faster, Stronger") +
        album(20, "Barış Manço", "Sözüm Meclisten Dışarı", "Dönence", "Gülpembe", "Arkadaşım Eşek") +
        album(30, "Massive Attack", "Mezzanine", "Angel", "Risingson", "Teardrop") +
        album(40, "Nina Simone", "Pastel Blues", "Sinnerman", "Be My Husband") +
        album(50, "Sezen Aksu", "Gülümse", "Hadi Bakalım", "Gülümse") +
        album(60, "The Beatles", "Abbey Road", "Come Together", "Something", "Here Comes the Sun")

    private val stations = listOf(
        Station("1", "Radyo Eksen", "https://e", "https://eksen/logo.png", "rock,alternative", "Türkiye", "TR"),
        Station("2", "Açık Radyo", "https://a", "https://acik/l.png", "jazz,world,talk", "Türkiye", "TR"),
        Station("3", "Power Türk", "https://p", "", "pop,turkish", "Türkiye", "TR"),
        Station("4", "FIP", "https://f", "https://fip/logo-square.png", "eclectic,jazz", "France", "FR"),
        Station("5", "BBC Radio 6 Music", "https://b", "https://bbc/6.png", "alternative,indie", "The United Kingdom", "GB"),
    )
    private val radio = RadioLists(
        favourites = stations.take(1),
        near = stations.slice(1..2),
        country = "Türkiye",
        popular = stations.drop(3),
    )

    private val playing = NowPlaying(
        title = "Digital Love", artist = "Daft Punk", album = "Discovery",
        artwork = albumArtUri(10), playing = true, durationMs = 301_000, hasNext = true, hasPrevious = true,
    )
    private val player = object : PlayerActions {
        override fun position(): Long = 96_000
    }
    private val actions = MusicActions(
        folders = { listOf("Music/" to true, "Download/" to true, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/" to false) },
    )

    private fun music(
        now: NowPlaying? = playing,
        access: MusicAccess = MusicAccess.All,
        open: Int = 0,
    ): @Composable () -> Unit = {
        CompositionLocalProvider(LocalArtwork provides artwork) {
            MusicScreen(Library(songs), access, radio, now, player, actions, open)
        }
    }

    private fun settle() {
        tessera.compose.mainClock.advanceTimeBy(500)
        Thread.sleep(500)
        tessera.compose.mainClock.advanceTimeBy(500)
    }

    @Test fun artists() { tessera.render("music-artists", content = music()) }

    @Test fun light() { tessera.render("light-music-artists", darkTheme = false, content = music()) }

    @Test fun pages() {
        val content = music()
        tessera.render("music-artists", content = content)
        tessera.compose.onNodeWithText("albums").performClick()
        settle()
        tessera.render("music-albums", content = content)
        tessera.compose.onNodeWithText("Discovery").performClick()
        settle()
        tessera.render("music-album", content = content)
    }

    @Test fun songs() {
        val content = music()
        tessera.render("music-artists", content = content)
        tessera.compose.onNodeWithText("songs").performClick()
        settle()
        tessera.render("music-songs", content = content)
    }

    @Test fun artist() {
        val content = music()
        tessera.render("music-artists", content = content)
        tessera.compose.onNodeWithText("Barış Manço").performClick()
        settle()
        tessera.render("music-artist", content = content)
    }

    @Test fun radio() {
        val content = music()
        tessera.render("music-artists", content = content)
        tessera.compose.onNodeWithText("songs").performClick()
        settle()
        tessera.compose.onNodeWithText("radio").performClick()
        settle()
        tessera.render("music-radio", content = content)
    }

    @Test fun nowPlaying() {
        val content = music(open = 1)
        tessera.render("music-now-playing", content = content)
        settle()
        tessera.render("music-now-playing", content = content)
    }

    @Test fun nowPlayingRadio() {
        val station = stations[0]
        val content = music(
            now = NowPlaying(station.name, station.subtitle, artwork = Uri.parse(station.favicon), playing = true, radio = true, onAir = "Pixies - Where Is My Mind?", station = station),
            open = 1,
        )
        tessera.render("music-now-playing-radio", content = content)
        settle()
        tessera.render("music-now-playing-radio", content = content)
    }

    @Test fun lightNowPlaying() {
        val content = music(open = 1)
        tessera.render("light-music-now-playing", darkTheme = false, content = content)
        settle()
        tessera.render("light-music-now-playing", darkTheme = false, content = content)
    }

    @Test fun settings() {
        val content = music()
        tessera.render("music-artists", content = content)
        tessera.compose.onNodeWithContentDescription("settings").performClick()
        settle()
        tessera.render("music-settings", content = content)
    }

    @Test fun noAccess() { tessera.render("music-no-access", content = music(now = null, access = MusicAccess.None)) }

    @Test
    @Config(qualifiers = "w320dp-h570dp-xhdpi")
    fun narrow() {
        val content = music(open = 1)
        tessera.render("music-narrow-now-playing", content = content)
        settle()
        tessera.render("music-narrow-now-playing", content = content)
    }

    @Test
    @Config(qualifiers = "tr-w360dp-h800dp-xxhdpi")
    fun turkish() {
        val content = music()
        tessera.render("tr-music-artists", content = content)
    }
}
