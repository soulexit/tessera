package tessera.music

import android.net.Uri
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryTest {
    private fun song(id: Long, title: String, artist: String, album: String, albumId: Long, track: Int = 0) =
        Song(id, Uri.parse("content://media/external/audio/media/$id"), title, artist, album, albumId, 200_000, track)

    private val songs = listOf(
        song(1, "Zebra", "The Beatles", "Abbey Road", 10, 2),
        song(2, "Come Together", "The Beatles", "Abbey Road", 10, 1),
        song(3, "Çiçek", "Barış Manço", "Sözüm Meclisten Dışarı", 20),
        song(4, "Around the World", "Daft Punk", "Homework", 30),
        song(5, "Mix 1", "A", "Hits", 40), song(6, "Mix 2", "B", "Hits", 40), song(7, "Mix 3", "C", "Hits", 40),
    )
    private val library = Library(songs, Locale("tr"))

    @Test fun artistsSortWithoutThe() {
        assertEquals(listOf("A", "B", "Barış Manço", "The Beatles", "C", "Daft Punk"), library.artists.map { it.name })
        assertEquals("B", Library.letter("The Beatles"))
    }

    @Test fun albumsKeepTrackOrder() {
        assertEquals(listOf("Come Together", "Zebra"), library.album(10)!!.songs.map { it.title })
        assertEquals("The Beatles", library.album(10)!!.artist)
        assertEquals(Library.VARIOUS_ARTISTS, library.album(40)!!.artist)
    }

    @Test fun turkishLettersSortInPlace() {
        val titles = library.songs.map { it.title }
        assertTrue(titles.indexOf("Çiçek") > titles.indexOf("Come Together"))
        assertEquals("Ç", Library.letter("Çiçek", Locale("tr")))
    }

    @Test fun voiceNotesAndRecordingsStartOut() {
        assertTrue(MusicFolders.outByDefault("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202649/"))
        assertTrue(MusicFolders.outByDefault("Recordings/Voice Recorder/"))
        assertTrue(MusicFolders.outByDefault("Sounds/CallRecord/"))
        assertFalse(MusicFolders.outByDefault("Music/Daft Punk/"))
        assertFalse(MusicFolders.outByDefault("Download/"))
    }

    @Test fun labels() {
        assertEquals("1 album, 2 songs", counts(1, 2))
        assertEquals("3:20", duration(200_000))
        assertEquals("1:01:01", duration(3_661_000))
    }

    @Test fun stationsFromRadioBrowser() {
        val json = """[
            {"stationuuid":"a","name":" Radyo Bir ","url":"http://x","url_resolved":"https://x/live","favicon":"https://x/i.png",
             "tags":"pop,rock,news,talk","country":"Türkiye","countrycode":"TR","codec":"MP3","bitrate":128},
            {"stationuuid":"b","name":"radyo bir","url_resolved":"https://y","countrycode":"TR"},
            {"stationuuid":"c","name":"","url_resolved":"https://z"},
            {"stationuuid":"d","name":"Jazz","url":"https://j"}
        ]"""
        val stations = RadioBrowser.parse(json)
        assertEquals(listOf("Radyo Bir", "Jazz"), stations.map { it.name })
        assertEquals("https://x/live", stations[0].url)
        assertEquals("pop, rock, news · Türkiye", stations[0].subtitle)
        assertEquals("https://j", stations[1].url)
        assertEquals(stations[0], RadioBrowser.station(stations[0].toJson()))
    }
}
