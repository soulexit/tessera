package tessera.files

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipeLeft
import java.io.File
import java.nio.file.Files
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraMenuItem
import tessera.controls.TesseraPage
import tessera.core.TesseraIcons
import tessera.testing.TesseraRender

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class FilesRenders {
    @get:Rule val tessera = TesseraRender()

    private val dir: File = Files.createTempDirectory("files").toFile().apply {
        File(this, "Camera").mkdir()
        File(this, "Camera/IMG_0001.jpg").writeBytes(ByteArray(10))
        File(this, "Telegram").mkdir()
        File(this, "Empty").mkdir()
        File(this, "holiday.mp4").writeBytes(ByteArray(48_000_000))
        File(this, "Report 2026.pdf").writeBytes(ByteArray(820_000))
        File(this, "song.mp3").writeBytes(ByteArray(4_200_000))
        File(this, "backup.zip").writeBytes(ByteArray(12_000))
        listFiles()!!.forEach { it.setLastModified(1_796_000_000_000L) }
    }

    @Composable
    private fun Folder(selecting: Boolean) {
        var menu by remember { mutableStateOf<String?>(null) }
        val entries = FileStore.list(dir, SortOrder(FileSort.Name))!!
        TesseraPage(appTitle = appTitle(), title = "download", appBar = {
            if (selecting) {
                TesseraAppBarButton(TesseraIcons.Share, "share") {}
                TesseraAppBarButton(TesseraIcons.Copy, "copy") {}
                TesseraAppBarButton(TesseraIcons.Cut, "move") {}
                TesseraAppBarButton(TesseraIcons.Delete, "delete") {}
            } else {
                TesseraAppBarButton(TesseraIcons.FolderAdd, "new folder") {}
                TesseraAppBarButton(TesseraIcons.Select, "select") {}
                TesseraAppBarButton(TesseraIcons.Sort, "sort") {}
            }
        }) {
            Column {
                Note("phone › Download")
                entries.forEach { entry ->
                    FileRow(
                        entry = entry,
                        selecting = selecting,
                        checked = selecting && entry.name.endsWith(".mp3") || selecting && entry.name == "Camera",
                        menuOpen = menu == entry.path,
                        menu = listOf("share", "copy", "move", "rename", "delete", "details").map { TesseraMenuItem(it) {} },
                        onClick = {},
                        onLongClick = { menu = entry.path },
                    )
                }
            }
        }
    }

    @Test fun folder() { tessera.render("files-folder") { Folder(selecting = false) } }

    @Test fun lightFolder() { tessera.render("light-files-folder", darkTheme = false) { Folder(selecting = false) } }

    @Test fun select() { tessera.render("files-select") { Folder(selecting = true) } }

    @Test fun menu() {
        tessera.filmstrip("files-menu", durationMs = 240, frames = 5, trigger = {
            tessera.compose.onNodeWithText("Report 2026.pdf").performTouchInput { longClick() }
        }) { Folder(selecting = false) }
    }

    @Test fun device() { tessera.render("files-device") {
        TesseraPage(appTitle = appTitle(), title = "this device") {
            Column {
                SectionLabel("storage")
                PlaceRow(TesseraIcons.Storage, "phone", "31.2 GB free of 128 GB") {}
                PlaceRow(TesseraIcons.Storage, "sd card", "12.0 GB free of 64 GB") {}
                SectionLabel("folders")
                listOf("downloads", "documents", "camera", "music").forEach { PlaceRow(TesseraIcons.Files, it, null) {} }
            }
        }
    } }

    // Two made-up pictures, to swipe between.
    private val pictures: List<File> = listOf(0xFF1E6FD9.toInt() to "sky.png", 0xFFE0A030.toInt() to "sand.png").map { (color, name) ->
        File(dir, name).apply {
            val bitmap = android.graphics.Bitmap.createBitmap(400, 300, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(bitmap).apply {
                drawColor(color)
                drawCircle(200f, 150f, 80f, android.graphics.Paint().apply { this.color = 0xFFFFFFFF.toInt() })
            }
            outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun viewer() { tessera.render("files-viewer", settleMs = 1500) {
        ImageViewer(pictures, start = 0, onClose = {}, onShare = {}, onDelete = {}, onOpenWith = {}, onDetails = {})
    } }

    @Test fun viewerSwipe() {
        tessera.filmstrip("files-viewer-swipe", durationMs = 400, frames = 5, trigger = {
            tessera.compose.onNodeWithTag("pictures").performTouchInput { swipeLeft() }
        }) {
            ImageViewer(pictures, start = 0, onClose = {}, onShare = {}, onDelete = {}, onOpenWith = {}, onDetails = {})
        }
    }

    @Test
    @Config(qualifiers = "tr-w360dp-h800dp-xxhdpi")
    fun turkish() {
        tessera.render("tr-files-folder") { Folder(selecting = true) }
    }
}
