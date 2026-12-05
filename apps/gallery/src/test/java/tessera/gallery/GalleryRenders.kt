package tessera.gallery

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
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.time.LocalDateTime
import java.time.ZoneId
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
class GalleryRenders {
    @get:Rule val tessera = TesseraRender()

    // Pictures painted in two colours, so each thumbnail is told apart.
    private val palette = listOf(
        0xFF2B5876 to 0xFF4E4376, 0xFFE76F51 to 0xFFF4A261, 0xFF2A9D8F to 0xFF264653,
        0xFFE9C46A to 0xFFF4A261, 0xFF8E44AD to 0xFF3498DB, 0xFF16A085 to 0xFFF4D03F,
    )

    private fun painted(index: Int, width: Int, height: Int): Bitmap {
        val (a, b) = palette[index % palette.size]
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawRect(
            0f, 0f, width.toFloat(), height.toFloat(),
            Paint().apply { shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), a.toInt(), b.toInt(), Shader.TileMode.CLAMP) },
        )
        return bitmap
    }

    private val images = object : MediaImages {
        override fun thumbnail(item: MediaItem, px: Int): ImageBitmap = painted(item.id.toInt(), px, px).asImageBitmap()
        override fun picture(item: MediaItem, target: Int): Bitmap = painted(item.id.toInt(), target, target * 3 / 4)
    }

    private fun at(month: Int, day: Int) = LocalDateTime.of(2026, month, day, 18, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val items: List<MediaItem> = buildList {
        repeat(7) { i -> add(item(i, at(12, 4 - i % 3), "Camera", "DCIM/Camera/", video = i == 2)) }
        repeat(5) { i -> add(item(10 + i, at(11, 20 - i), "Camera", "DCIM/Camera/")) }
        repeat(3) { i -> add(item(20 + i, at(11, 12 - i), "WhatsApp Images", "Pictures/WhatsApp Images/")) }
        repeat(4) { i -> add(item(30 + i, at(10, 8 - i), "Screenshots", "Pictures/Screenshots/")) }
    }.sortedByDescending { it.takenMs }

    private fun item(id: Int, taken: Long, album: String, folder: String, video: Boolean = false) = MediaItem(
        id = id.toLong(),
        uri = Uri.parse("content://media/external/${if (video) "video" else "images"}/media/$id"),
        isVideo = video,
        name = "IMG_$id.jpg",
        takenMs = taken,
        albumId = album,
        album = album,
        durationMs = if (video) 42_000 else 0,
        width = 4000,
        height = 3000,
        sizeBytes = 3_400_000,
        folder = folder,
    )

    // Pictures load on background threads, outside the test's clock; give them a moment.
    private fun settle() {
        tessera.compose.mainClock.advanceTimeBy(500)
        Thread.sleep(500)
        tessera.compose.mainClock.advanceTimeBy(500)
    }

    private fun gallery(favourites: Set<Long> = setOf(10, 21), access: MediaAccess = MediaAccess.All): @Composable () -> Unit = {
        CompositionLocalProvider(LocalMediaImages provides images) {
            GalleryScreen(items, favourites, access, GalleryActions())
        }
    }

    @Test
    fun collection() {
        tessera.render("gallery-collection", content = gallery())
    }

    @Test
    fun light() {
        tessera.render("light-gallery-collection", darkTheme = false, content = gallery())
    }

    @Test
    fun albums() {
        val content = gallery()
        tessera.render("gallery-collection", content = content)
        tessera.compose.onNodeWithText("albums").performClick()
        settle()
        tessera.render("gallery-albums", content = content)
        tessera.compose.onNodeWithText("whatsapp images").performClick()
        settle()
        tessera.render("gallery-album", content = content)
    }

    @Test
    fun favourites() {
        val content = gallery()
        tessera.render("gallery-collection", content = content)
        tessera.compose.onNodeWithText("favourites").performClick()
        settle()
        tessera.render("gallery-favourites", content = content)
    }

    @Test
    fun viewer() {
        val content = gallery()
        tessera.render("gallery-collection", content = content)
        tessera.compose.onAllNodesWithContentDescription("IMG_0.jpg").onFirst().performClick()
        settle()
        tessera.render("gallery-viewer", content = content)
    }

    @Test
    fun video() {
        val content = gallery()
        tessera.render("gallery-collection", content = content)
        tessera.compose.onAllNodesWithContentDescription("IMG_2.jpg").onFirst().performClick()
        settle()
        tessera.render("gallery-video", content = content)
    }

    @Test
    fun noAccess() {
        tessera.render("gallery-no-access", content = gallery(access = MediaAccess.None))
    }

    @Test
    @Config(qualifiers = "w320dp-h570dp-xhdpi")
    fun narrow() {
        tessera.render("gallery-narrow", content = gallery())
    }

    @Test
    @Config(qualifiers = "tr-w360dp-h800dp-xxhdpi")
    fun turkish() {
        tessera.render("tr-gallery-collection", content = gallery())
    }
}
