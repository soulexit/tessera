package tessera.calculator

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
class CalculatorRenders {
    @get:Rule val tessera = TesseraRender()

    // 1234.5 × 7 + 89, partway through.
    private val sum = Calculator().digit('1').digit('2').digit('3').digit('4').point().digit('5')
        .op(Op.Multiply).digit('7').op(Op.Add).digit('8').digit('9')

    @Test
    fun calculator() {
        tessera.render("calculator") { CalculatorScreen(sum) }
    }

    @Test
    fun light() {
        tessera.render("light-calculator", darkTheme = false) { CalculatorScreen(sum) }
    }

    @Test
    @Config(qualifiers = "w320dp-h570dp-xhdpi")
    fun narrow() {
        // Sixteen digits still fit, smaller.
        val long = "9876543210987654".fold(Calculator()) { c, d -> c.digit(d) }
        tessera.render("calculator-narrow") { CalculatorScreen(long) }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xxhdpi")
    fun landscape() {
        tessera.render("calculator-landscape") { CalculatorScreen(sum) }
    }

    @Test
    fun divideByZero() {
        tessera.render("calculator-error") { CalculatorScreen(Calculator().digit('5').op(Op.Divide).digit('0').equals()) }
    }

    @Test
    @Config(qualifiers = "tr-w360dp-h800dp-xxhdpi")
    fun turkish() {
        tessera.render("tr-calculator") { CalculatorScreen(Calculator().digit('1').op(Op.Divide).digit('0').equals()) }
    }
}
