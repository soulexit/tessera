package tessera.launcher

import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tessera.core.TesseraIcons
import tessera.testing.TesseraRender

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class LauncherRenders {
    @get:Rule val tessera = TesseraRender()

    // An app with no glyph keeps its own icon (a plain square stands in for it here).
    private val apps = listOf(
        "Calculator" to "com.android.calculator2",
        "Camera" to "com.android.camera2",
        "Chrome" to "com.android.chrome",
        "Discord" to "com.discord",
        "Instagram" to "com.instagram.android",
        "Some Game" to "com.example.game",
        "Spotify" to "com.spotify.music",
        "Telegram" to "org.telegram.messenger",
        "WhatsApp" to "com.whatsapp",
        "YouTube" to "com.google.android.youtube",
    ).map { (label, pkg) -> AppInfo(label, pkg, ColorDrawable(0xFF8A8A8A.toInt())) }

    // Roles come from Android on a phone; the test names them.
    private val glyphs = AppGlyphs.load(androidx.test.core.app.ApplicationProvider.getApplicationContext(), apps.map { it.packageName }) +
        mapOf("com.android.camera2" to TesseraIcons.Camera)

    @Test fun appList() { tessera.render("app-list-glyphs") {
        Box(Modifier.fillMaxSize()) { AppListScreen(apps = apps, glyphs = glyphs, onAppClick = {}, onPinApp = {}) }
    } }

    @Test fun lightAppList() { tessera.render("light-app-list-glyphs", darkTheme = false) {
        Box(Modifier.fillMaxSize()) { AppListScreen(apps = apps, glyphs = glyphs, onAppClick = {}, onPinApp = {}) }
    } }
}
