package tessera.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri

/** The start screen's background, as Windows Phone offered it. */
enum class StartBackground {
    /** The theme colour: black or white, tiles in the accent. */
    Theme,

    /** Windows Phone 8.1: the photo shows through the accent tiles; the rest stays the theme colour. */
    PhotoThroughTiles,

    /** Windows 10 Mobile: the photo fills the screen behind slightly see-through tiles. */
    FullPhoto,
}

/** The lock screen's background. */
enum class LockBackground {
    None,
    Photo,

    /** Bing's image of the day, fetched once a day. */
    Bing,

    /** Tessera Weather's moving picture of the weather now, with the temperature (needs the Weather app). */
    Weather,
}

/**
 * The photos chosen in Tessera Settings for the start and lock screens. Only Tessera's own apps
 * (signed with the same key) may read them; see the provider in Tessera Settings.
 */
object TesseraBackgrounds {
    const val START = "start"
    const val LOCK = "lock"

    /** Lets Tessera's own apps read the photos. Declared by the Tessera Settings app. */
    const val READ_PERMISSION = "tessera.permission.READ_BACKGROUNDS"

    /** How dark a photo's shade is: light by default (keeps white text readable), darker when asked. */
    const val LIGHT_SHADE = 0.2f
    const val DARK_SHADE = 0.55f

    fun shade(darken: Boolean): Float = if (darken) DARK_SHADE else LIGHT_SHADE

    fun uri(which: String): Uri = Uri.parse("content://${TesseraSettings.AUTHORITY}/background/$which")

    /** Decodes the photo no larger than needed for [maxWidth] x [maxHeight]; null if there's none. */
    fun load(context: Context, which: String, maxWidth: Int, maxHeight: Int): Bitmap? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri(which))?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxWidth && bounds.outHeight / (sample * 2) >= maxHeight) sample *= 2
        resolver.openInputStream(uri(which))?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }.getOrNull()
}
