package tessera.camera

import android.content.Context
import androidx.annotation.StringRes
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Lumia Camera's pro controls, in the order its dials showed them. */
enum class Pro(@StringRes val label: Int) {
    WhiteBalance(R.string.pro_wb),
    Focus(R.string.pro_focus),
    Iso(R.string.pro_iso),
    Shutter(R.string.pro_shutter),
    Exposure(R.string.pro_ev),
}

/**
 * One stop on a pro dial: what it says, and what the camera gets ([value] null means automatic).
 * White balance: a Camera2 AWB mode. Focus: dioptres. ISO: sensitivity. Shutter: nanoseconds.
 * Exposure: the compensation index.
 */
data class Step(val label: String, val value: Double?, @StringRes val name: Int = 0) {
    /** What the dial shows: [name] in the app's language when it has one. */
    fun text(context: Context): String = if (name != 0) context.getString(name) else label
}

/** What the camera in use can do, read from its Camera2 characteristics. */
data class CameraCaps(
    /** Manual ISO, shutter and focus (Camera2's MANUAL_SENSOR). */
    val manualSensor: Boolean = false,
    val iso: IntRange? = null,
    val exposureNs: LongRange? = null,
    /** The closest it focuses, in dioptres; 0 for fixed focus. */
    val minFocusDiopters: Float = 0f,
    val ev: IntRange = 0..0,
    val evStep: Double = 1.0 / 3,
    val awbModes: Set<Int> = setOf(AWB_AUTO),
    val hasFlash: Boolean = false,
    val hasFront: Boolean = false,
    val maxZoom: Float = 1f,
) {
    companion object {
        // Camera2's CONTROL_AWB_MODE values (kept here so the dials need no Android classes).
        const val AWB_AUTO = 1
        const val AWB_INCANDESCENT = 2
        const val AWB_FLUORESCENT = 3
        const val AWB_DAYLIGHT = 5
        const val AWB_CLOUDY = 6
    }
}

/** The pro dials for one camera, and their auto stop. */
object ProDials {
    private val whiteBalances = listOf(
        CameraCaps.AWB_INCANDESCENT to Step("incandescent", 0.0, R.string.wb_incandescent),
        CameraCaps.AWB_FLUORESCENT to Step("fluorescent", 0.0, R.string.wb_fluorescent),
        CameraCaps.AWB_DAYLIGHT to Step("daylight", 0.0, R.string.wb_daylight),
        CameraCaps.AWB_CLOUDY to Step("cloudy", 0.0, R.string.wb_cloudy),
    )
    private val AUTO = Step("auto", null, R.string.auto)
    private val distances = listOf(0.1, 0.15, 0.2, 0.3, 0.5, 1.0, 2.0, 5.0)
    private val isos = listOf(50, 100, 200, 400, 800, 1600, 3200, 6400)
    private const val SECOND = 1_000_000_000L
    private val shutters = listOf(8000, 4000, 2000, 1000, 500, 250, 125, 60, 30, 15, 8, 4, 2).map { SECOND / it } +
        listOf(SECOND, 2 * SECOND, 4 * SECOND)

    /** The dials this camera can turn, in Lumia's order. */
    fun available(caps: CameraCaps): List<Pro> = Pro.entries.filter { steps(it, caps).size > 1 }

    fun steps(pro: Pro, caps: CameraCaps, locale: Locale = Locale.getDefault()): List<Step> = when (pro) {
        Pro.WhiteBalance -> listOf(AUTO) +
            whiteBalances.filter { it.first in caps.awbModes }.map { (mode, step) -> step.copy(value = mode.toDouble()) }
        Pro.Focus -> if (!caps.manualSensor || caps.minFocusDiopters <= 0f) listOf(AUTO) else {
            val near = distances.filter { 1 / it <= caps.minFocusDiopters + 1e-6 }
            listOf(AUTO) + near.map { Step(distanceLabel(it, locale), 1 / it) } + Step("∞", 0.0)
        }
        Pro.Iso -> listOf(AUTO) + if (!caps.manualSensor || caps.iso == null) emptyList() else
            isos.filter { it in caps.iso }.map { Step(it.toString(), it.toDouble()) }
        Pro.Shutter -> listOf(AUTO) + if (!caps.manualSensor || caps.exposureNs == null) emptyList() else
            shutters.filter { it in caps.exposureNs }.map { Step(shutterLabel(it), it.toDouble()) }
        Pro.Exposure -> caps.ev.filter { index ->
            // Thirds of a stop between -2 and +2, whatever step the camera uses.
            val ev = index * caps.evStep
            abs(ev) <= 2.0 + 1e-6 && abs(ev * 3 - (ev * 3).roundToInt()) < 0.05
        }.map { Step(evLabel(it * caps.evStep, locale), it.toDouble()) }.ifEmpty { listOf(Step("0", 0.0)) }
    }

    /** Where a dial rests when it's left to the camera. */
    fun autoIndex(pro: Pro, caps: CameraCaps): Int =
        if (pro == Pro.Exposure) steps(pro, caps).indexOfFirst { it.value == 0.0 }.coerceAtLeast(0) else 0

    fun shutterLabel(ns: Long): String =
        if (ns >= SECOND) "${ns / SECOND} s" else "1/${(SECOND.toDouble() / ns).roundToInt()}"

    private fun distanceLabel(metres: Double, locale: Locale): String =
        if (metres < 1) "${(metres * 100).roundToInt()} cm" else String.format(locale, "%.0f m", metres)

    private fun evLabel(ev: Double, locale: Locale): String =
        if (abs(ev) < 1e-6) "0" else String.format(locale, "%+.1f", ev)
}

/** Where each pro dial is set, by its index in [ProDials.steps]. Missing means auto. */
data class ProSettings(val index: Map<Pro, Int> = emptyMap()) {
    fun indexOf(pro: Pro, caps: CameraCaps): Int =
        (index[pro] ?: ProDials.autoIndex(pro, caps)).coerceIn(0, ProDials.steps(pro, caps).lastIndex)

    fun step(pro: Pro, caps: CameraCaps): Step = ProDials.steps(pro, caps)[indexOf(pro, caps)]

    fun with(pro: Pro, index: Int) = ProSettings(this.index + (pro to index))

    /** Everything back to auto (a new camera has different dials). */
    fun reset() = ProSettings()
}
