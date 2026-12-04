package tessera.contacts

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme

/**
 * A contact's photo, square, or the accent square with a person glyph Windows Phone used without
 * one. [contactId] null (an unknown number) always shows the glyph.
 */
@Composable
fun ContactPhoto(contactId: Long?, size: Dp, large: Boolean = false, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val photo by produceState<ImageBitmap?>(null, contactId, large) {
        value = contactId?.let { id -> withContext(Dispatchers.IO) { Contacts.loadPhoto(context, id, large) } }
    }
    val current = photo
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .background(TesseraTheme.colors.accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(TesseraIcons.People),
                contentDescription = null,
                tint = TesseraTheme.colors.textOnAccent,
                // Fluent glyphs fill their box; about half the square looks like Windows Phone.
                modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}
