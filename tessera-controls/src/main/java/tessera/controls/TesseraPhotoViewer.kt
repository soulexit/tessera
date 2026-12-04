package tessera.controls

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tessera.core.TesseraFontFamily
import tessera.core.TesseraSystemBars
import tessera.core.TesseraTheme

/**
 * Pictures full screen, as Windows Phone's photo viewer showed them: swipe sideways for the next
 * or previous one, tap to hide or show the name and the app bar. Always dark.
 *
 * [page] draws one picture (usually a [TesseraPicture]); [buttons] and [menu] fill the app bar
 * for the picture in view. [subtitle] defaults to "3 of 12".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TesseraPhotoViewer(
    count: Int,
    start: Int,
    key: (index: Int) -> Any,
    title: (index: Int) -> String,
    onClose: () -> Unit,
    buttons: @Composable RowScope.(index: Int) -> Unit,
    menu: (index: Int) -> List<TesseraMenuItem> = { emptyList() },
    subtitle: (index: Int) -> String = { "${it + 1} of $count" },
    page: @Composable (index: Int) -> Unit,
) {
    BackHandler { onClose() }
    TesseraTheme(darkTheme = true) {
        TesseraSystemBars(dark = true)
        val pager = rememberPagerState(start.coerceIn(0, (count - 1).coerceAtLeast(0))) { count }
        var chrome by remember { mutableStateOf(true) }
        val current = pager.currentPage.takeIf { it < count }
        Box(Modifier.fillMaxSize().background(TesseraTheme.colors.background)) {
            HorizontalPager(
                state = pager,
                beyondBoundsPageCount = 1,
                key = { key(it) },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("pictures")
                    .pointerInput(Unit) { detectTapGestures { chrome = !chrome } },
            ) { index ->
                page(index)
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
                        text = title(current),
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = TesseraTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle(current),
                        fontFamily = TesseraFontFamily,
                        fontSize = 14.sp,
                        color = TesseraTheme.colors.textSecondary,
                    )
                }
                Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) {
                    TesseraAppBar(buttons = { buttons(current) }, menu = menu(current))
                }
            }
        }
    }
}

/**
 * One picture fitted to the screen. [decode] runs off the main thread with the screen's longest
 * side in pixels, so big camera photos are read at about screen size.
 */
@Composable
fun TesseraPicture(key: Any, description: String, decode: (targetPx: Int) -> Bitmap?) {
    val config = LocalConfiguration.current
    val target = with(LocalDensity.current) { maxOf(config.screenWidthDp, config.screenHeightDp).dp.roundToPx() }
    val image by produceState<ImageBitmap?>(null, key, target) {
        value = withContext(Dispatchers.IO) { runCatching { decode(target) }.getOrNull()?.asImageBitmap() }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        image?.let { Image(it, description, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
    }
}

/** Reading pictures at a size that fits the screen. */
object TesseraPictures {
    /** Decodes [source] no larger than [target] on its long side, turned the way the camera held it. */
    fun decode(source: ImageDecoder.Source, target: Int): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > target) {
                val scale = target.toFloat() / longest
                decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull()

    /** For what [decode] can't read: a quick downsampled decode (without the camera's turn). */
    fun decodeSampled(open: () -> java.io.InputStream?, target: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
        open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    }.getOrNull()
}
