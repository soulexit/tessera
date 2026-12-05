package tessera.calculator

import androidx.annotation.StringRes
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.util.Locale

/** The four operations, worked out as each one is pressed (no precedence), like a pocket calculator. */
enum class Op(val symbol: String, @StringRes val spoken: Int) {
    Add("+", R.string.plus),
    Subtract("−", R.string.minus),
    Multiply("×", R.string.times),
    Divide("÷", R.string.divided_by);

    /** Null when the answer doesn't exist (division by zero). */
    fun apply(a: BigDecimal, b: BigDecimal): BigDecimal? = when (this) {
        Add -> a.add(b, MATH)
        Subtract -> a.subtract(b, MATH)
        Multiply -> a.multiply(b, MATH)
        Divide -> if (b.signum() == 0) null else a.divide(b, MATH)
    }
}

/**
 * The calculator's state. Each key returns the next state; nothing changes in place.
 *
 * [entry] is the big number, written plainly ("-12.5", "1.5e+20"); [display] puts it in the
 * user's locale. [history] is the small line above it ("12 + 7 ×").
 */
data class Calculator(
    val entry: String = "0",
    val history: String = "",
    private val total: BigDecimal? = null,
    private val pending: Op? = null,
    /** The next digit starts a new number instead of adding to [entry]. */
    private val startNew: Boolean = true,
    /** What = repeats when pressed again: 2 + 3 = = gives 5, then 8. */
    private val repeat: Pair<Op, BigDecimal>? = null,
    /** The last sum couldn't be worked out; [entry] is the message. */
    val error: Boolean = false,
    /** An answer's full value, beyond the digits shown, so 1 ÷ 3 × 3 comes back to 1. */
    private val exact: BigDecimal? = null,
) {
    fun digit(d: Char): Calculator {
        require(d in '0'..'9')
        if (error) return Calculator().digit(d)
        if (startNew) return copy(entry = d.toString(), startNew = false, exact = null)
        if (entry.count { it.isDigit() } >= MAX_DIGITS) return this
        return copy(
            entry = when (entry) {
                "0" -> d.toString()
                "-0" -> "-$d"
                else -> entry + d
            },
        )
    }

    fun point(): Calculator {
        if (error) return Calculator().point()
        if (startNew) return copy(entry = "0.", startNew = false, exact = null)
        return if ('.' in entry) this else copy(entry = "$entry.")
    }

    fun backspace(): Calculator {
        // A result isn't typed, so there's nothing to take back.
        if (error || startNew) return this
        val shorter = entry.dropLast(1)
        return copy(entry = if (shorter.isEmpty() || shorter == "-") "0" else shorter)
    }

    fun negate(): Calculator {
        if (error || value().signum() == 0) return this
        return copy(entry = if (entry.startsWith("-")) entry.drop(1) else "-$entry", exact = exact?.negate())
    }

    fun clear(): Calculator = Calculator()

    fun op(op: Op): Calculator {
        if (error) return this
        // Pressed straight after another operation: the new one replaces it.
        if (pending != null && startNew) {
            return copy(pending = op, history = history.dropLast(pending.symbol.length) + op.symbol)
        }
        val x = value()
        val running = if (pending != null && total != null) pending.apply(total, x) ?: return failed() else x
        return copy(
            entry = format(running),
            history = listOf(history, format(x), op.symbol).filter { it.isNotEmpty() }.joinToString(" "),
            total = running,
            exact = running,
            pending = op,
            startNew = true,
            repeat = null,
        )
    }

    fun equals(): Calculator {
        if (error) return this
        val (op, b, a) = when {
            pending != null && total != null -> Triple(pending, value(), total)
            repeat != null -> Triple(repeat.first, repeat.second, value())
            else -> return copy(startNew = true)
        }
        val result = op.apply(a, b) ?: return failed()
        return Calculator(entry = format(result), repeat = op to b, exact = result)
    }

    /** 50 + 10 % is 50 + 5; on its own, 10 % is 0.1. */
    fun percent(): Calculator {
        if (error) return this
        val x = value()
        val result = if (total != null && (pending == Op.Add || pending == Op.Subtract)) {
            total.multiply(x, MATH).divide(HUNDRED, MATH)
        } else {
            x.divide(HUNDRED, MATH)
        }
        return copy(entry = format(result), startNew = true, exact = result)
    }

    /** The big number in [locale]: its own decimal mark and digit groups ("1.234,5" in Turkish). */
    fun display(locale: Locale): String = if (error) entry else localize(entry, locale)

    private fun value(): BigDecimal = exact ?: BigDecimal(entry.removeSuffix("."))

    private fun failed() = Calculator(entry = "can't divide by zero", error = true)

    companion object {
        /** As many digits as can be typed, and kept in an answer. */
        const val MAX_DIGITS = 16

        /** Writes [v] plainly, or as 1.5e+20 when it's too long to show. */
        fun format(v: BigDecimal): String {
            val r = v.round(MathContext(MAX_DIGITS, RoundingMode.HALF_EVEN)).stripTrailingZeros()
            if (r.signum() == 0) return "0"
            val exponent = r.precision() - r.scale() - 1
            if (exponent in -8 until MAX_DIGITS) return r.toPlainString()
            val mantissa = r.movePointLeft(exponent).round(MathContext(10)).stripTrailingZeros().toPlainString()
            return mantissa + "e" + (if (exponent > 0) "+" else "") + exponent
        }

        /** The numbers in a sum like "1234.5 + 7 ×", each in [locale]. */
        fun localizeSum(sum: String, locale: Locale): String = sum.split(" ").joinToString(" ") { part ->
            if (part.isNotEmpty() && part.trimStart('-').firstOrNull()?.isDigit() == true) localize(part, locale) else part
        }

        fun localize(plain: String, locale: Locale): String {
            val symbols = DecimalFormatSymbols.getInstance(locale)
            val sign = if (plain.startsWith("-")) "-" else ""
            val unsigned = plain.removePrefix("-")
            val exponent = unsigned.substringAfter('e', "").let { if (it.isEmpty()) "" else "e$it" }
            val number = unsigned.substringBefore('e')
            val whole = number.substringBefore('.')
            val fraction = if ('.' in number) symbols.decimalSeparator + number.substringAfter('.') else ""
            val grouped = whole.reversed().chunked(3).joinToString(symbols.groupingSeparator.toString()).reversed()
            return sign + grouped + fraction + exponent
        }
    }
}

private val MATH = MathContext(34, RoundingMode.HALF_EVEN)
private val HUNDRED = BigDecimal(100)
