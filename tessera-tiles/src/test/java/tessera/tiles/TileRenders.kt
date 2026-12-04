package tessera.tiles

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Row
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tessera.core.TesseraAccents
import tessera.core.TesseraIcons
import tessera.core.ViewSize
import tessera.testing.TesseraRender

// Run with ./gradlew render; images land in tessera-tiles/build/tessera-renders/.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class TileRenders {
    @get:Rule
    val tessera = TesseraRender()

    private val cell = 60.dp

    private val sampleTiles = listOf(
        TileData("phone", "Phone", TileSize.Medium, TesseraIcons.Phone, badge = 3, animation = TileAnimation.None),
        TileData("people", "People", TileSize.Medium, TesseraIcons.People, animation = TileAnimation.None),
        TileData("calendar", "Calendar", TileSize.Medium, accentOverride = TesseraAccents.Violet.color,
            frontTitle = "3", frontSubtitle = "december", animation = TileAnimation.None),
        TileData("messaging", "Messaging", TileSize.Wide, TesseraIcons.Messaging, animation = TileAnimation.None),
        TileData("camera", "Camera", TileSize.Small, TesseraIcons.Camera, animation = TileAnimation.None),
        TileData("music", "Music", TileSize.Small, TesseraIcons.Music, accentOverride = TesseraAccents.Magenta.color,
            animation = TileAnimation.None),
        TileData("maps", "Maps", TileSize.Medium, TesseraIcons.Maps, accentOverride = TesseraAccents.Emerald.color,
            animation = TileAnimation.None),
    )

    // Settings > display > view size: 8, 6 (today's) and 4 small tiles across a phone.
    @Test
    fun viewSizes() {
        ViewSize.entries.forEach { size ->
            tessera.render("view-size-${size.name.lowercase()}") {
                TileGrid(tiles = sampleTiles, columns = size.columns(336f))
            }
        }
    }

    @Test
    fun sizes() {
        tessera.render("tile-sizes") {
            TileGrid(tiles = sampleTiles + TileData("photos", "Photos", TileSize.Large, TesseraIcons.Photos,
                accentOverride = TesseraAccents.Teal.color, animation = TileAnimation.None))
        }
    }

    @Test
    fun lightTheme() {
        tessera.render("light-tile-edit-mode", darkTheme = false) { TileGrid(tiles = sampleTiles, editingTileId = "calendar") }
    }

    // A sunset-like gradient stands in for the user's photo.
    private fun samplePhoto(): ImageBitmap {
        val bitmap = Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, 1200f, intArrayOf(0xFF2B5876.toInt(), 0xFFF4A261.toInt(), 0xFF264653.toInt()), null, Shader.TileMode.CLAMP)
        }
        Canvas(bitmap).drawRect(0f, 0f, 540f, 1200f, paint)
        return bitmap.asImageBitmap()
    }

    @Test
    fun photoBackgrounds() {
        val photo = samplePhoto()
        tessera.render("tile-photo-through-tiles") {
            CompositionLocalProvider(LocalTileBackdrop provides TileBackdrop(photo, throughTiles = true)) {
                TileGrid(tiles = sampleTiles)
            }
        }
        tessera.render("tile-full-photo") {
            Box {
                Image(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                CompositionLocalProvider(LocalTileBackdrop provides TileBackdrop(photo, throughTiles = false)) {
                    TileGrid(tiles = sampleTiles)
                }
            }
        }
    }

    // Clock & Alarms and Calendar side by side: the same number size, a line under it, the name.
    @Test
    fun clockAndCalendar() {
        tessera.render("tile-clock-calendar") {
            TileGrid(tiles = listOf(
                TileData("clock", "Clock & Alarms", TileSize.Medium, frontTitle = "22:09", frontTitleSizeLike = "00:00",
                    frontSubtitle = "alarm 07:00", animation = TileAnimation.None),
                TileData("cal", "Calendar", TileSize.Medium, frontTitle = "4", frontTitleSizeLike = "00:00",
                    frontSubtitle = "aralık", animation = TileAnimation.None),
                TileData("clock-wide", "Clock & Alarms", TileSize.Wide, frontTitle = "22:09", frontTitleSizeLike = "00:00",
                    frontSubtitle = "alarm tomorrow 07:00", animation = TileAnimation.None),
                TileData("cal-wide", "Calendar", TileSize.Wide, frontTitle = "4", frontTitleSizeLike = "00:00",
                    frontSubtitle = "4 aralık 2026 perşembe", animation = TileAnimation.None),
            ))
        }
    }

    @Test
    fun frontText() {
        tessera.render("tile-front-text") {
            TileGrid(tiles = listOf(
                TileData("clock", "Clock & Alarms", TileSize.Medium, frontTitle = "09:08", animation = TileAnimation.None),
                TileData("clock-small", "Clock", TileSize.Small, frontTitle = "21:45", animation = TileAnimation.None),
                TileData("cal-wide", "Calendar", TileSize.Wide, accentOverride = TesseraAccents.Violet.color,
                    frontTitle = "4", frontSubtitle = "friday, december 2026", animation = TileAnimation.None),
                TileData("clock-wide", "Clock & Alarms", TileSize.Wide, frontTitle = "12:30", animation = TileAnimation.None),
            ))
        }
    }

    @Test
    fun weatherTiles() {
        tessera.render("tile-weather") {
            TileGrid(tiles = listOf(
                TileData("w-medium", "Weather", TileSize.Medium, frontTitle = "9°",
                    frontIcon = TesseraIcons.WeatherPartlyDay, animation = TileAnimation.None),
                TileData("w-medium2", "Weather", TileSize.Medium, frontTitle = "-16°", frontIcon = TesseraIcons.WeatherThunder, animation = TileAnimation.None),
                TileData("w-small", "Weather", TileSize.Small, frontTitle = "9°", frontIcon = TesseraIcons.WeatherMoon, animation = TileAnimation.None),
                TileData("w-small2", "Weather", TileSize.Small, frontTitle = "-12°", frontIcon = TesseraIcons.WeatherSnow, animation = TileAnimation.None),
                TileData("w-wide", "Weather", TileSize.Wide, frontTitle = "9°", frontSubtitle = "rain · 16° / 7°",
                    frontIcon = TesseraIcons.WeatherRain, animation = TileAnimation.None),
                TileData("w-large", "Weather", TileSize.Large, frontTitle = "24°", frontSubtitle = "sunny · 28° / 17°",
                    frontIcon = TesseraIcons.WeatherSunny, animation = TileAnimation.None),
            ))
        }
    }

    @Test
    fun countArrives() {
        tessera.filmstrip("tile-count-arrives", startMs = 200, durationMs = 1400, frames = 8) {
            var count by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(300); count = 3
                kotlinx.coroutines.delay(800); count = 12
            }
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                Tile(TileData("m", "Messaging", TileSize.Medium, TesseraIcons.Messaging, badge = count, animation = TileAnimation.None), cellSize = 60.dp)
                Tile(TileData("s", "Phone", TileSize.Small, TesseraIcons.Phone, badge = count, animation = TileAnimation.None), cellSize = 60.dp)
            }
        }
    }

    // Coloured squares with a number stand in for photos.
    private fun samplePictures(): List<ImageBitmap> = listOf(0xFF2B5876, 0xFFE76F51, 0xFF2A9D8F, 0xFFE9C46A, 0xFF8E44AD, 0xFF264653)
        .mapIndexed { i, color ->
            val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(color.toInt())
            canvas.drawText("${i + 1}", 80f, 120f, Paint().apply { textSize = 64f; setColor(android.graphics.Color.WHITE) })
            bitmap.asImageBitmap()
        }

    @Test
    fun liveImages() {
        val pictures = samplePictures()
        tessera.render("tile-live-images") {
            TileGrid(tiles = listOf(
                TileData("people", "People", TileSize.Medium, images = pictures, imageStyle = TileImageStyle.Mosaic, animation = TileAnimation.None),
                TileData("photos", "Photos", TileSize.Medium, images = pictures, animation = TileAnimation.None),
                TileData("people-wide", "People", TileSize.Wide, images = pictures, imageStyle = TileImageStyle.Mosaic, animation = TileAnimation.None),
            ))
        }
        val photos = TileData("photos", "Photos", TileSize.Medium, images = pictures, animation = TileAnimation.None)
        tessera.filmstrip("tile-slideshow", startMs = liveTileDelayMs(photos.id) + 6_000, durationMs = 600, frames = 5) {
            Box(Modifier.padding(8.dp)) { Tile(photos, cellSize = cell) }
        }
    }

    @Test
    fun editMode() {
        tessera.render("tile-edit-mode") { TileGrid(tiles = sampleTiles, editingTileId = "calendar", onChangeBackground = {}) }
    }

    @Test
    fun flip() = liveTile("tile-flip", TileAnimation.Flip, FLIP_MS)

    @Test
    fun peek() = liveTile("tile-peek", TileAnimation.Peek, PEEK_MS)

    private fun liveTile(name: String, animation: TileAnimation, animationMs: Int) {
        val tile = TileData("mail", "Mail", TileSize.Medium, TesseraIcons.Email,
            liveContent = "3 new messages\nfrom Alex", animation = animation)
        tessera.filmstrip(name, startMs = liveTileDelayMs(tile.id), durationMs = animationMs.toLong(), frames = 7) {
            Box(Modifier.padding(8.dp)) { Tile(tile, cellSize = cell) }
        }
    }

    @Test
    fun turnstile() {
        tessera.filmstrip(
            "tile-turnstile",
            durationMs = 600,
            frames = 7,
            trigger = { tessera.compose.onNodeWithText("Maps").performClick() },
        ) {
            TileGrid(tiles = sampleTiles)
        }
    }
}
