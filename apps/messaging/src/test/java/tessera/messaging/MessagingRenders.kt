package tessera.messaging

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tessera.testing.TesseraRender

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class MessagingRenders {
    @get:Rule val tessera = TesseraRender()

    private val sims = listOf(Sim(1, "SIM 1 · Turkcell"), Sim(2, "SIM 2 · Vodafone"))
    private val store get() = MessagingSettings(ApplicationProvider.getApplicationContext())

    @Test fun settings() {
        store.write(MessagingSettings.Values(simId = 2, enterSends = true))
        tessera.render("messaging-settings") { MessagingSettingsPage(store, onClose = {}, sims = { sims }) }
    }

    @Test fun lightSettings() {
        tessera.render("light-messaging-settings", darkTheme = false) { MessagingSettingsPage(store, onClose = {}, sims = { emptyList() }) }
    }

    @Test
    @Config(qualifiers = "w320dp-h570dp-xhdpi")
    fun narrowSettings() {
        tessera.render("messaging-narrow-settings") { MessagingSettingsPage(store, onClose = {}, sims = { sims }) }
    }

    @Test fun counter() {
        assertEquals("5/160", smsLength("hello"))
        assertEquals("161/306 · 2 messages", smsLength("a".repeat(161)))
    }

    @Test
    @Config(qualifiers = "tr-w360dp-h800dp-xxhdpi")
    fun turkish() {
        store.write(MessagingSettings.Values(simId = 2, enterSends = true))
        tessera.render("tr-messaging-settings") { MessagingSettingsPage(store, onClose = {}, sims = { sims }) }
    }
}
