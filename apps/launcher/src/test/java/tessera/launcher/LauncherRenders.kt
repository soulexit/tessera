package tessera.launcher

import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import tessera.core.TesseraTheme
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
    private val glyphs = AppGlyphs.load(androidx.test.core.app.ApplicationProvider.getApplicationContext(), apps) +
        mapOf("com.android.camera2" to AppGlyph.Res(TesseraIcons.Camera))

    @Test fun appList() { tessera.render("app-list-glyphs") {
        Box(Modifier.fillMaxSize()) { AppListScreen(apps = apps, glyphs = glyphs, onAppClick = {}, onPinApp = {}) }
    } }

    @Test fun lightAppList() { tessera.render("light-app-list-glyphs", darkTheme = false) {
        Box(Modifier.fillMaxSize()) { AppListScreen(apps = apps, glyphs = glyphs, onAppClick = {}, onPinApp = {}) }
    } }

    // Every logo, to check their shapes (Android's path parser is pickier than browsers).
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Test fun brandGlyphs() { tessera.render("brand-glyphs") {
        val context = androidx.compose.ui.platform.LocalContext.current
        val ids = remember {
            R.drawable::class.java.fields.filter { it.name.startsWith("ic_brand_") }.sortedBy { it.name }.map { it.getInt(null) }
        }
        // A white logo over a coloured layer, as most apps' adaptive icons are: the mask keeps the logo.
        val mask = remember {
            val foreground = android.graphics.drawable.InsetDrawable(context.getDrawable(TesseraIcons.Chat), 0.3f)
            IconMask.of(android.graphics.drawable.AdaptiveIconDrawable(ColorDrawable(0xFF25D366.toInt()), foreground))
        }
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxSize().background(TesseraTheme.colors.background).padding(8.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        ) {
            (ids.map { AppGlyph.Res(it) } + listOfNotNull(mask?.let { AppGlyph.Mask(it) })).forEach { glyph ->
                Box(Modifier.size(52.dp).background(TesseraTheme.colors.accent), contentAlignment = Alignment.Center) {
                    when (glyph) {
                        is AppGlyph.Res -> Icon(painterResource(glyph.id), null, tint = TesseraTheme.colors.textOnAccent, modifier = Modifier.size(28.dp))
                        is AppGlyph.Mask -> Icon(bitmap = glyph.image, contentDescription = null, tint = TesseraTheme.colors.textOnAccent, modifier = Modifier.size(30.dp))
                    }
                }
            }
        }
    } }
}
