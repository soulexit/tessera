package tessera.settings

import androidx.compose.runtime.CompositionLocalProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tessera.core.LocalTesseraSettings
import tessera.core.TesseraSettings
import tessera.core.ViewSize
import tessera.testing.TesseraRender

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class SettingsRenders {
    @get:Rule val tessera = TesseraRender()

    private fun display(size: ViewSize, dark: Boolean = true, name: String) {
        tessera.render(name, darkTheme = dark) {
            CompositionLocalProvider(LocalTesseraSettings provides TesseraSettings.Defaults.copy(viewSize = size)) { DisplayPage() }
        }
    }

    @Test fun displayMedium() { display(ViewSize.Medium, name = "settings-display") }

    @Test fun displayLarge() { display(ViewSize.Large, name = "settings-display-large") }

    @Test fun lightDisplaySmall() { display(ViewSize.Small, dark = false, name = "light-settings-display-small") }

    @Test
    @Config(qualifiers = "tr-w360dp-h800dp-xxhdpi")
    fun turkish() {
        tessera.render("tr-settings-categories") { CategoryList(onOpen = {}) }
        tessera.render("tr-settings-start-theme") { StartThemePage() }
        tessera.render("tr-settings-system-bars") { SystemBarsPage() }
        tessera.render("tr-settings-language") { LanguageRegionPage() }
    }

    @Test
    @Config(qualifiers = "tr-w320dp-h570dp-xhdpi")
    fun turkishNarrow() {
        tessera.render("tr-narrow-settings-lock") { LockScreenPage() }
        tessera.render("tr-narrow-settings-actions") { NotificationsActionsPage() }
    }
}
