package tessera.files

import android.content.Context
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Size
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tessera.controls.TesseraContextMenu
import tessera.controls.TesseraMenuItem
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme

fun FileKind.icon(): Int = when (this) {
    FileKind.Folder -> TesseraIcons.Files
    FileKind.Image -> TesseraIcons.Photos
    FileKind.Audio -> TesseraIcons.Music
    FileKind.Video -> TesseraIcons.Video
    FileKind.Archive -> TesseraIcons.Archive
    FileKind.Document -> TesseraIcons.Document
}

/** "12 items", or "2.4 MB, 3 dec" for a file. */
fun describe(context: Context, entry: FileEntry): String = if (entry.isFolder) {
    when (entry.children) {
        0 -> context.getString(R.string.empty)
        1 -> context.getString(R.string.item_1)
        else -> context.getString(R.string.items_n, entry.children)
    }
} else {
    "${size(context, entry.size)}, ${date(context, entry.modified)}"
}

fun size(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

fun date(context: Context, ms: Long): String =
    DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
        .lowercase(Locale.getDefault())

/**
 * One file or folder: its glyph on an accent square (or a picture's thumbnail), the name, and a
 * line about it. In selection mode a check box slides in on the left. [menu] unrolls below on a
 * long press.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(
    entry: FileEntry,
    selecting: Boolean,
    checked: Boolean,
    menuOpen: Boolean,
    menu: List<TesseraMenuItem>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    detail: String = describe(LocalContext.current, entry),
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (selecting) CheckBox(checked)
            FileGlyph(entry)
            Column(Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 20.sp,
                    color = TesseraTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = detail,
                    fontFamily = TesseraFontFamily,
                    fontSize = 14.sp,
                    color = TesseraTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TesseraContextMenu(menuOpen, menu)
    }
}

/** A plain place in the list (a storage or a shortcut folder): glyph, name and a line. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaceRow(icon: Int, name: String, detail: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GlyphSquare(icon)
        Column(Modifier.weight(1f)) {
            Text(name, fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 20.sp, color = TesseraTheme.colors.textPrimary)
            if (detail != null) {
                Text(detail, fontFamily = TesseraFontFamily, fontSize = 14.sp, color = TesseraTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
private fun GlyphSquare(icon: Int) {
    Box(Modifier.size(48.dp).background(TesseraTheme.colors.accent), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, tint = TesseraTheme.colors.textOnAccent, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun FileGlyph(entry: FileEntry) {
    val kind = entry.kind
    val preview = LocalInspectionMode.current
    // Pictures and videos show a small thumbnail, made off the main thread once per file.
    val thumb by produceState<ImageBitmap?>(null, entry.path, entry.modified) {
        if (preview || (kind != FileKind.Image && kind != FileKind.Video)) return@produceState
        value = withContext(Dispatchers.IO) { thumbnail(entry, kind)?.asImageBitmap() }
    }
    val image = thumb
    if (image != null) {
        Image(image, entry.name, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp))
    } else {
        GlyphSquare(kind.icon())
    }
}

private fun thumbnail(entry: FileEntry, kind: FileKind): Bitmap? = runCatching {
    val size = Size(144, 144)
    if (kind == FileKind.Image) ThumbnailUtils.createImageThumbnail(entry.file, size, null)
    else ThumbnailUtils.createVideoThumbnail(entry.file, size, null)
}.getOrNull()

/** Windows Phone's square check box: an outline, filled with the accent and a tick when checked. */
@Composable
private fun CheckBox(checked: Boolean) {
    val colors = TesseraTheme.colors
    Box(
        modifier = Modifier
            .size(28.dp)
            .background(if (checked) colors.accent else colors.background)
            .border(2.dp, if (checked) colors.accent else colors.textPrimary),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(painterResource(TesseraIcons.Check), null, tint = colors.textOnAccent, modifier = Modifier.size(20.dp))
    }
}

/** A small grey heading above a group of rows. */
@Composable
fun SectionLabel(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontSize = 16.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** A line of secondary text, for empty folders and explanations. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontSize = 18.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}
