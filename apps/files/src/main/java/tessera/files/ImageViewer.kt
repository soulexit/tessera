package tessera.files

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
    val context = LocalContext.current
    TesseraPhotoViewer(
        count = images.size,
        start = start,
        key = { images[it].absolutePath },
        title = { images[it].name },
        onClose = onClose,
        buttons = { index ->
            TesseraAppBarButton(TesseraIcons.Share, stringResource(R.string.share)) { onShare(images[index]) }
            TesseraAppBarButton(TesseraIcons.Delete, stringResource(R.string.delete)) { onDelete(images[index]) }
        },
        menu = { index ->
            listOf(
                TesseraMenuItem(context.getString(R.string.open_in_app)) { onOpenWith(images[index]) },
                TesseraMenuItem(context.getString(R.string.details)) { onDetails(images[index]) },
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
