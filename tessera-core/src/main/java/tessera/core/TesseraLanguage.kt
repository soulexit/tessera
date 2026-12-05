package tessera.core

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** The language Tessera's apps use; [FollowPhone] uses the phone's. */
enum class Language(val tag: String?) {
    FollowPhone(null),
    English("en"),
    Turkish("tr"),
}

/**
 * Applies Tessera's language and region (Tessera Settings > language+region) to every Tessera
 * app, also on Android 10, which has no per-app languages.
 */
object TesseraLanguage {
    /** Regions offered for formats (dates, first day of the week), as country codes. */
    val regions = listOf("TR", "US", "GB", "DE", "FR", "NL", "IT", "ES", "AZ", "CY", "IE", "AU", "CA")

    /** The phone's own locale, whatever Tessera has set as the app's default. */
    fun phoneLocale(): Locale = Resources.getSystem().configuration.locales[0]

    /** The locale [language] and [region] make, or null when both follow the phone. */
    fun locale(language: Language, region: String?): Locale? {
        if (language.tag == null && region == null) return null
        val phone = phoneLocale()
        return Locale.Builder()
            .setLanguage(language.tag ?: phone.language)
            .setRegion(region ?: phone.country)
            .build()
    }

    /**
     * [context] with Tessera's language, for text made outside Compose (notifications, toasts
     * from services). Compose screens get it from [TesseraTheme].
     */
    fun wrap(context: Context): Context {
        val settings = TesseraSettings.lastKnown(context)
        val locale = locale(settings.language, settings.region) ?: return context
        return LocalizedContext(context, resources(context, locale))
    }

    /** [id] in Tessera's language, outside Compose (tiles, notifications, services' toasts). */
    fun string(context: Context, @StringRes id: Int, vararg args: Any): String =
        wrap(context).getString(id, *args)

    // Tiles ask often; the translated resources are kept until the language changes.
    private var cached: Pair<Locale, Resources>? = null

    @Synchronized
    private fun resources(context: Context, locale: Locale): Resources {
        cached?.let { (l, r) -> if (l == locale) return r }
        val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.applicationContext.createConfigurationContext(config).resources.also { cached = locale to it }
    }
}

/** Keeps the activity (for starting activities, permissions) but answers with other resources. */
private class LocalizedContext(base: Context, private val localized: Resources) : ContextWrapper(base) {
    override fun getResources(): Resources = localized
}

/** Gives [content] the chosen language's resources and makes dates follow it too. */
@Composable
internal fun Localized(language: Language, region: String?, content: @Composable () -> Unit) {
    val locale = remember(language, region) {
        val chosen = TesseraLanguage.locale(language, region)
        // Dates and numbers formatted with Locale.getDefault() follow too.
        Locale.setDefault(chosen ?: TesseraLanguage.phoneLocale())
        chosen
    }
    if (locale == null) {
        content()
        return
    }
    val context = LocalContext.current
    val base = LocalConfiguration.current
    val config = remember(base, locale) {
        Configuration(base).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
    }
    val localized = remember(context, config) {
        LocalizedContext(context, context.createConfigurationContext(config).resources)
    }
    CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides config, content = content)
}
