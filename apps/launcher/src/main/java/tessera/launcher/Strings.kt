package tessera.launcher

import android.content.Context
import androidx.annotation.StringRes
import tessera.core.TesseraLanguage

/** [id] in Tessera's language (Tessera Settings > language+region), for text made outside Compose. */
internal fun Context.tr(@StringRes id: Int, vararg args: Any): String = TesseraLanguage.string(this, id, *args)
