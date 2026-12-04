package tessera.files

import android.graphics.ImageDecoder
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tessera.controls.TesseraAppBar
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraMenuItem
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraSystemBars
import tessera.core.TesseraTheme

/**
 * The pictures of one folder, full screen: swipe sideways for the next or previous one, tap to
 * hide or show the name and the app bar. Always dark, as Windows Phone's photo viewer was.
 */
@OptIn(ExperimentalFoundationApi::class)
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
    BackHandler { onClose() }
    TesseraTheme(darkTheme = true) {
        TesseraSystemBars(dark = true)
        val pager = rememberPagerState(start.coerceIn(0, (images.size - 1).coerceAtLeast(0))) { images.size }
        var chrome by remember { mutableStateOf(true) }
        val current = images.getOrNull(pager.currentPage)
        Box(Modifier.fillMaxSize().background(TesseraTheme.colors.background)) {
            HorizontalPager(
                state = pager,
                beyondBoundsPageCount = 1,
                key = { images[it].absolutePath },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("pictures")
                    .pointerInput(Unit) { detectTapGestures { chrome = !chrome } },
            ) { page ->
                Picture(images[page])
            }
            if (chrome && current != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(TesseraTheme.colors.scrim)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = current.name,
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = TesseraTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${pager.currentPage + 1} of ${images.size}",
                        fontFamily = TesseraFontFamily,
                        fontSize = 14.sp,
                        color = TesseraTheme.colors.textSecondary,
                    )
                }
                Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) {
                    TesseraAppBar(
                        buttons = {
                            TesseraAppBarButton(TesseraIcons.Share, "share") { onShare(current) }
                            TesseraAppBarButton(TesseraIcons.Delete, "delete") { onDelete(current) }
                        },
                        menu = listOf(
                            TesseraMenuItem("open in another app") { onOpenWith(current) },
                            TesseraMenuItem("details") { onDetails(current) },
                        ),
                    )
                }
            }
        }
    }
}

// One picture, fitted to the screen. Decoded off the main thread at about screen size (so big camera
// photos don't fill the memory), turned the way the camera held it.
@Composable
private fun Picture(file: File) {
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val target = with(density) { maxOf(config.screenWidthDp, config.screenHeightDp).dp.roundToPx() }
    val image by produceState<ImageBitmap?>(null, file.absolutePath, target) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > target) {
                        val scale = target.toFloat() / longest
                        decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }.asImageBitmap()
            }.getOrNull() ?: decodeSampled(file, target)?.asImageBitmap()
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        image?.let { Image(it, file.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
    }
}

// For what ImageDecoder can't read: a quick downsampled decode (without the camera's turn).
private fun decodeSampled(file: File, target: Int): android.graphics.Bitmap? = runCatching {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
    android.graphics.BitmapFactory.decodeFile(file.absolutePath, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()
