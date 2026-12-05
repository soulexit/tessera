package tessera.camera

import androidx.compose.ui.res.stringResource
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.provider.MediaStore
import android.util.Size
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraMessageBox
import tessera.controls.TesseraPhotoViewer
import tessera.controls.TesseraPicture
import tessera.controls.TesseraPictures
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme

/** The photos and videos this app took. Android lets an app read its own without asking. */
object CameraRoll {
    fun load(context: Context): List<Capture> {
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_ADDED,
        )
        val selection = "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ? AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
        val args = arrayOf(
            context.packageName,
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )
        val captures = mutableListOf<Capture>()
        runCatching {
            context.contentResolver.query(uri, projection, selection, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val video = c.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    captures += Capture(ContentUris.withAppendedId(base, id), video, c.getLong(3) * 1000, c.getString(2).orEmpty())
                }
            }
        }
        return captures
    }
}

/** Pictures from the media store. */
class DeviceCaptureImages(private val context: Context) : CaptureImages {
    override fun thumbnail(capture: Capture, px: Int): ImageBitmap? =
        runCatching { context.contentResolver.loadThumbnail(capture.uri, Size(px, px), null) }.getOrNull()?.asImageBitmap()

    override fun picture(capture: Capture, target: Int): Bitmap? {
        val resolver = context.contentResolver
        if (capture.isVideo) return runCatching { resolver.loadThumbnail(capture.uri, Size(target, target), null) }.getOrNull()
        return TesseraPictures.decode(ImageDecoder.createSource(resolver, capture.uri), target)
            ?: TesseraPictures.decodeSampled({ resolver.openInputStream(capture.uri) }, target)
    }
}

/** Swiping through what was taken, as Lumia's camera roll did from the viewfinder. */
@Composable
fun RollViewer(
    captures: List<Capture>,
    onClose: () -> Unit,
    onShare: (Capture) -> Unit,
    onPlay: (Capture) -> Unit,
    onDelete: (Capture) -> Unit,
) {
    val images = tessera.camera.LocalCaptureImages.current
    val locale = Locale.getDefault()
    val format = remember(locale) { DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", locale) }
    var deleting by remember { mutableStateOf<Capture?>(null) }
    TesseraPhotoViewer(
        count = captures.size,
        start = 0,
        key = { captures[it].uri },
        title = { Instant.ofEpochMilli(captures[it].takenMs).atZone(ZoneId.systemDefault()).format(format).lowercase(locale) },
        onClose = onClose,
        buttons = { index ->
            val capture = captures[index]
            if (capture.isVideo) TesseraAppBarButton(TesseraIcons.Play, stringResource(R.string.play)) { onPlay(capture) }
            TesseraAppBarButton(TesseraIcons.Share, stringResource(R.string.share)) { onShare(capture) }
            TesseraAppBarButton(TesseraIcons.Delete, stringResource(R.string.delete)) { deleting = capture }
        },
    ) { index ->
        val capture = captures[index]
        Box(Modifier.fillMaxSize()) {
            TesseraPicture(capture.uri, capture.name) { target -> images.picture(capture, target) }
            if (capture.isVideo) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(72.dp)
                        // Round like the app bar's buttons. tessera-check: allow rounded-corners
                        .border(2.dp, TesseraTheme.colors.textPrimary, CircleShape)
                        .clickable { onPlay(capture) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(TesseraIcons.Play), stringResource(R.string.play), tint = TesseraTheme.colors.textPrimary, modifier = Modifier.size(32.dp))
                }
            }
        }
    }
    deleting?.let { capture ->
        TesseraTheme(darkTheme = true) {
            TesseraMessageBox(
                title = if (capture.isVideo) stringResource(R.string.delete_video) else stringResource(R.string.delete_photo),
                message = stringResource(R.string.removed_from_phone),
                confirmLabel = stringResource(R.string.delete),
                onConfirm = { deleting = null; onDelete(capture) },
                onCancel = { deleting = null },
            )
        }
    }
}
