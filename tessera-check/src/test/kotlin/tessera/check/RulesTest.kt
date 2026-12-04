package tessera.check

import org.junit.Assert.assertEquals
import org.junit.Test

class RulesTest {
    private fun rules(source: String) = Rules.check("Test.kt", source.trimIndent()).map { it.rule }

    @Test fun hardCodedColours() {
        assertEquals(listOf(Rules.HARD_CODED_COLOR, Rules.HARD_CODED_COLOR), rules("""
            val a = Color.White.copy(alpha = 0.6f)
            val b = Color(0xFF333333)
            val c = TesseraTheme.colors.textPrimary
        """))
    }

    @Test fun commentsAndStringsAreIgnored() {
        assertEquals(emptyList<String>(), rules("""
            // Color.White here is only a comment
            /* CircleShape */
            val s = "Color.Black and RoundedCornerShape(4.dp)"
        """))
    }

    @Test fun allowComments() {
        assertEquals(emptyList<String>(), rules("""
            // tessera-check: allow rounded-corners
            val shape = CircleShape
            val dim = Color.Black.copy(alpha = 0.6f) // tessera-check: allow hard-coded-color
        """))
        assertEquals(emptyList<String>(), rules("""
            // tessera-check: allow-file hard-coded-color
            val a = Color.White
            val b = Color.Black
        """))
    }

    @Test fun roundedCornersButNotImports() {
        assertEquals(listOf(Rules.ROUNDED_CORNERS), rules("""
            import androidx.compose.foundation.shape.RoundedCornerShape
            val shape = RoundedCornerShape(8.dp)
        """))
    }

    @Test fun materialComponents() {
        val findings = Rules.check("Test.kt", """
            import androidx.compose.material3.Switch
            import androidx.compose.material3.Text
            import androidx.compose.material3.Icon
        """.trimIndent())
        assertEquals(1, findings.size)
        assertEquals(Rules.MATERIAL_COMPONENT, findings[0].rule)
        assertEquals("use TesseraToggleSwitch.", findings[0].fix)
    }

    @Test fun textNeedsTheFont() {
        assertEquals(listOf(Rules.TEXT_FONT), rules("""
            Text("hello", color = TesseraTheme.colors.textPrimary)
            Text(
                text = "hello (with a paren)",
                fontFamily = TesseraFontFamily,
            )
            Text("hi", style = TesseraTheme.typography.body)
            TesseraTextField("", {})
        """))
    }

    @Test fun titleCase() {
        val findings = Rules.check("Test.kt", """
            TesseraPage(appTitle = "Mail", title = "Inbox") {}
            TesseraPage(appTitle = "MAIL", title = "inbox") {}
            TesseraPivot(appTitle = "CALENDAR", titles = listOf("today", "Calendar"))
            TesseraPage(appTitle = name.uppercase(), title = "${'$'}name") {}
            NotificationItem(title = "Mom", body = "Call me")
            TesseraMessageBox(title = "Delete?", message = "Gone.")
        """.trimIndent())
        assertEquals(listOf(1, 1, 3, 6), findings.map { it.line })
        assertEquals(setOf(Rules.TITLE_CASE), findings.map { it.rule }.toSet())
    }

    @Test fun acronymsStayInCapitals() {
        assertEquals(emptyList<String>(), rules("""
            TesseraPage(appTitle = "SETTINGS", title = "change PIN") {}
            TesseraPivot(appTitle = "SETTINGS", titles = listOf("NFC", "VPN"))
        """))
        assertEquals(listOf(Rules.TITLE_CASE), rules("""
            TesseraPage(appTitle = "SETTINGS", title = "Change PIN") {}
        """))
    }

    @Test fun positions() {
        val finding = Rules.check("Test.kt", "val x = 1\n    val c = Color.White\n").single()
        assertEquals(2, finding.line)
        assertEquals(13, finding.column)
    }
}
