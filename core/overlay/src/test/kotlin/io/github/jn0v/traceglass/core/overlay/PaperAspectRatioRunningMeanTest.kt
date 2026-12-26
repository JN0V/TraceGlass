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

    /**
     * The four markers first seen flat, then leaning: the ratio is the sheet's.
     * The focal-length rebuild of the paper coords runs here too, but its ratio,
     * taken from a flat first view, is the sheet's as well: this does not tell
     * whether the rebuild overrides the reported ratio, only that the ratio holds.
     */
    @Test
    fun `first seen flat then leaning - ratio is the sheet's`() {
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
        val (ox, oy) = m0.corners[0]
        val k = 0.5f / side(m0.corners)
        // Marker 0 shrunk about its outer corner to sides of 0.5 px: finite, so only
        // the 1 px rule keeps this frame out of the mean (a 0 px side is not finite).
        val shrunk = m0.copy(corners = m0.corners.map { (x, y) ->
            Pair(ox + (x - ox) * k, oy + (y - oy) * k)
        })
        val bad = MarkerResult(listOf(shrunk) + good.markers.drop(1), 5L, 720, 1280)
        var t = OverlayTransform.IDENTITY
        repeat(30) { t = calc.computeSmoothed(bad, 720f, 1280f, t) }
        assertEquals(settled, t.paperAspectRatio, 1e-6f)
    }

    /** The longest side of a marker, px. */
    private fun side(c: List<Pair<Float, Float>>): Float =
        (0..3).maxOf { i ->
            val (x0, y0) = c[i]; val (x1, y1) = c[(i + 1) % 4]
            kotlin.math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
        }
}
