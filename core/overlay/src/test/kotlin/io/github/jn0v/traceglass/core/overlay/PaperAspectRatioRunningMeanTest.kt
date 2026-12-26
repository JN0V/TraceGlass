package io.github.jn0v.traceglass.core.overlay

import io.github.jn0v.traceglass.core.cv.MarkerResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.math.exp

/** The running mean behind OverlayTransform.paperAspectRatio (issue #65). */
class PaperAspectRatioRunningMeanTest {
    private val a4 = 200f / 287f
    private val letter = ((215.9 - 10.0) / (279.4 - 10.0)).toFloat()

    private fun feed(calc: OverlayTransformCalculator, sim: ProbeSim, frames: Int): OverlayTransform {
        var t = OverlayTransform.IDENTITY
        repeat(frames) { t = calc.computeSmoothed(sim.frame(), 720f, 1280f, t) }
        return t
    }

    @Test
    fun `first seen flat then leaning - the focal-length rebuild does not override the ratio`() {
        val calc = OverlayTransformCalculator()
        feed(calc, ProbeSim(distMm = 450.0, tiltDeg = 0.0), 30)
        val t = feed(calc, ProbeSim(distMm = 450.0, tiltDeg = 30.0), 90)
        assertEquals(a4, t.paperAspectRatio, a4 * 0.03f)
    }

    @Test
    fun `resetReference clears the mean`() {
        val calc = OverlayTransformCalculator()
        feed(calc, ProbeSim(distMm = 450.0, tiltDeg = 30.0), 300)
        calc.resetReference()
        val t = feed(calc, ProbeSim(distMm = 450.0, tiltDeg = 30.0, paperW = 215.9, paperH = 279.4), 1)
        assertEquals(letter, t.paperAspectRatio, letter * 0.03f)
    }

    @Test
    fun `the mean weighs frame n by 1 over n, n capped at 300`() {
        val calc = OverlayTransformCalculator()
        val a4Sim = ProbeSim(distMm = 450.0, tiltDeg = 0.0)
        val letterSim = ProbeSim(distMm = 450.0, tiltDeg = 0.0, paperW = 215.9, paperH = 279.4)
        val first = feed(calc, a4Sim, 600).paperAspectRatio
        val second = feed(calc, letterSim, 300).paperAspectRatio
        val oneLetterFrame = OverlayTransformCalculator().let { feed(it, letterSim, 1).paperAspectRatio }
        // With the cap, the old mean keeps (1 - 1/300)^300 ~ e^-1 of its weight; uncapped it would keep 2/3.
        val keep = exp(-1.0).toFloat()
        val expected = first * keep + oneLetterFrame * (1 - keep)
        assertEquals(expected, second, 0.002f)
    }

    @Test
    fun `a frame with a marker side under 1 px is skipped`() {
        val calc = OverlayTransformCalculator()
        val sim = ProbeSim(distMm = 450.0, tiltDeg = 30.0)
        val settled = feed(calc, sim, 60).paperAspectRatio
        val good = sim.frame()
        val m0 = good.markers[0]
        val c = m0.corners[0]
        // Marker 0 collapsed to a point: its sides are 0 px.
        val collapsed = m0.copy(corners = List(4) { c })
        val bad = MarkerResult(listOf(collapsed) + good.markers.drop(1), 5L, 720, 1280)
        var t = OverlayTransform.IDENTITY
        repeat(30) { t = calc.computeSmoothed(bad, 720f, 1280f, t) }
        assertEquals(settled, t.paperAspectRatio, 1e-6f)
    }
}
