package tessera.camera

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ProTest {
    private val full = CameraCaps(
        manualSensor = true,
        iso = 100..3200,
        exposureNs = 100_000L..1_000_000_000L,
        minFocusDiopters = 10f,
        ev = -12..12,
        evStep = 1.0 / 6,
        awbModes = setOf(1, 2, 3, 5, 6),
    )

    private fun labels(pro: Pro, caps: CameraCaps) = ProDials.steps(pro, caps, Locale.ROOT).map { it.label }

    @Test fun basicCameraOnlyHasExposureAndWhiteBalance() {
        val basic = CameraCaps(ev = -6..6, evStep = 1.0 / 3, awbModes = setOf(1, 5))
        assertEquals(listOf(Pro.WhiteBalance, Pro.Exposure), ProDials.available(basic))
        assertEquals(listOf("auto", "daylight"), labels(Pro.WhiteBalance, basic))
    }

    @Test fun isoStaysInRange() {
        assertEquals(listOf("auto", "100", "200", "400", "800", "1600", "3200"), labels(Pro.Iso, full))
    }

    @Test fun shutterSpeeds() {
        val speeds = labels(Pro.Shutter, full)
        assertEquals(listOf("auto", "1/8000", "1/4000"), speeds.take(3))
        assertEquals("1 s", speeds.last())
    }

    @Test fun exposureInThirds() {
        val ev = labels(Pro.Exposure, full)
        assertEquals(13, ev.size)
        assertEquals("-2.0", ev.first())
        assertEquals("+2.0", ev.last())
        assertEquals("0", ev[ProDials.autoIndex(Pro.Exposure, full)])
    }

    @Test fun focusFromNearToInfinity() {
        val focus = labels(Pro.Focus, full)
        assertEquals("auto", focus.first())
        assertEquals("10 cm", focus[1])
        assertEquals("∞", focus.last())
        val farFocus = labels(Pro.Focus, full.copy(minFocusDiopters = 4f))
        assertEquals("30 cm", farFocus[1])
    }

    @Test fun settingsRememberAndClamp() {
        val pro = ProSettings().with(Pro.Iso, 3)
        assertEquals("400", pro.step(Pro.Iso, full).label)
        assertEquals("auto", pro.step(Pro.Iso, CameraCaps()).label)
        assertEquals("0", pro.step(Pro.Exposure, full).label)
    }
}
