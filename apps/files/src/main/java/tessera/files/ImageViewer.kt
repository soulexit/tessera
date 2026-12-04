package tessera.files

import android.graphics.ImageDecoder
import androidx.compose.runtime.Composable
import java.io.File
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraMenuItem
import tessera.controls.TesseraPhotoViewer
import tessera.controls.TesseraPicture
import tessera.controls.TesseraPictures
import tessera.core.TesseraIcons

/** The pictures of one folder, full screen (Tessera's photo viewer). */
@Composable
fun ImageViewer(
    images: List<File>,
    start: Int,
    onClose: () -> Unit,
    onShare: (File) -> Unit,
    onDelete: (File) -> Unit,
    onOpenWith: (File) -> Unit,
    onDetails: (File) -> Unit,
) {
    TesseraPhotoViewer(
        count = images.size,
        start = start,
        key = { images[it].absolutePath },
        title = { images[it].name },
        onClose = onClose,
        buttons = { index ->
            TesseraAppBarButton(TesseraIcons.Share, "share") { onShare(images[index]) }
            TesseraAppBarButton(TesseraIcons.Delete, "delete") { onDelete(images[index]) }
        },
        menu = { index ->
            listOf(
                TesseraMenuItem("open in another app") { onOpenWith(images[index]) },
                TesseraMenuItem("details") { onDetails(images[index]) },
            )
        },
    ) { index ->
        val file = images[index]
        TesseraPicture(file.absolutePath, file.name) { target ->
            TesseraPictures.decode(ImageDecoder.createSource(file), target)
                ?: TesseraPictures.decodeSampled({ file.inputStream() }, target)
        }
    }
}
