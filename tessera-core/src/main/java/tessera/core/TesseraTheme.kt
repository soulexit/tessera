package tessera.core

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalTesseraSettings = staticCompositionLocalOf { TesseraSettings.Defaults }

object TesseraTheme {
    val colors: TesseraColorScheme
        @Composable get() = LocalTesseraColors.current

    val typography: TesseraTypography
        @Composable get() = LocalTesseraTypography.current

    /** Settings shared by all Tessera apps (accent, clock format, theme), live-updated. */
    val settings: TesseraSharedSettings
        @Composable get() = LocalTesseraSettings.current
}

/**
 * Applies the Tessera look. The accent and the dark/light background follow the user's choice
 * in Tessera Settings (and update live); pass [darkTheme] or [accent] only to override them.
 * Also colours the status and navigation bar icons to match the background.
 */
@Composable
fun TesseraTheme(
    darkTheme: Boolean? = null,
    accent: Color? = null,
    content: @Composable () -> Unit,
) {
    val shared = rememberTesseraSettings()
    val resolvedAccent = accent ?: shared.accent
    val systemDark = isSystemInDarkTheme()
    val dark = darkTheme ?: when (shared.themeMode) {
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
        ThemeMode.FollowPhone -> systemDark
    }
    TesseraSystemBars(dark = dark)
    val colorScheme = if (dark) {
        tesseraDarkColorScheme(resolvedAccent)
    } else {
        tesseraLightColorScheme(resolvedAccent)
    }

    CompositionLocalProvider(
        LocalTesseraColors provides colorScheme,
        LocalTesseraTypography provides DefaultTesseraTypography,
        LocalTesseraSettings provides shared,
    ) {
        Localized(shared.language, shared.region, content)
    }
}

/**
 * Colours the status and navigation bar icons for a [dark] (light icons) or light background.
 * [TesseraTheme] already does this; call it again for a screen that is always dark, such as a
 * lock screen over a light theme. The previous colours come back when it leaves the composition.
 */
@Composable
fun TesseraSystemBars(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view, dark) {
        val controller = view.context.findActivity()?.window?.let { WindowCompat.getInsetsController(it, view) }
        val previousStatus = controller?.isAppearanceLightStatusBars
        val previousNavigation = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = !dark
        controller?.isAppearanceLightNavigationBars = !dark
        onDispose {
            previousStatus?.let { controller.isAppearanceLightStatusBars = it }
            previousNavigation?.let { controller.isAppearanceLightNavigationBars = it }
        }
    }
}

/** The activity behind this context, through any wrappers (Tessera's language wraps it). */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
