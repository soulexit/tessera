package tessera.calculator

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorTest {
    private fun keys(text: String): Calculator = text.fold(Calculator()) { c, k ->
        when (k) {
            in '0'..'9' -> c.digit(k)
            '.' -> c.point()
            '+' -> c.op(Op.Add)
            '-' -> c.op(Op.Subtract)
            '*' -> c.op(Op.Multiply)
            '/' -> c.op(Op.Divide)
            '=' -> c.equals()
            '%' -> c.percent()
            'n' -> c.negate()
            '<' -> c.backspace()
            else -> error("unknown key $k")
        }
    }

    @Test fun adds() = assertEquals("5", keys("2+3=").entry)
    @Test fun worksLeftToRight() = assertEquals("20", keys("2+3*4=").entry)
    @Test fun showsRunningTotal() = assertEquals("5", keys("2+3*").entry)
    @Test fun historyLine() = assertEquals("2 + 3 ×", keys("2+3*").history)
    @Test fun replacesOperator() = assertEquals("2 ×", keys("2+*").history)
    @Test fun repeatsEquals() = assertEquals("8", keys("2+3==").entry)
    @Test fun repeatsOnNewNumber() = assertEquals("10", keys("2+3=7=").entry)
    @Test fun noFloatingPointError() = assertEquals("0.3", keys("0.1+0.2=").entry)
    @Test fun divides() = assertEquals("0.3333333333333333", keys("1/3=").entry)
    @Test fun thirdTimesThree() = assertEquals("1", keys("1/3=*3=").entry)
    @Test fun percentOfTotal() = assertEquals("55", keys("50+10%=").entry)
    @Test fun percentAlone() = assertEquals("0.1", keys("10%").entry)
    @Test fun negates() = assertEquals("-7", keys("7n").entry)
    @Test fun backspace() = assertEquals("12", keys("123<").entry)
    @Test fun backspaceKeepsResult() = assertEquals("5", keys("2+3=<").entry)
    @Test fun onePoint() = assertEquals("1.5", keys("1..5").entry)
    @Test fun digitLimit() = assertEquals(Calculator.MAX_DIGITS, keys("12345678901234567890").entry.length)
    @Test fun bigNumbersGoScientific() = assertEquals("1e+20", keys("10000000000*10000000000=").entry)

    @Test fun divideByZero() {
        val c = keys("5/0=")
        assertTrue(c.error)
        assertEquals("7", c.digit('7').entry)
    }

    @Test fun turkishMarks() {
        val tr = Locale.forLanguageTag("tr-TR")
        assertEquals("1.234.567,25", keys("1234567.25").display(tr))
        assertEquals("1,234,567.25", keys("1234567.25").display(Locale.US))
        assertEquals("1.234,5 + 7 ×", Calculator.localizeSum(keys("1234.5+7*").history, tr))
    }
}
