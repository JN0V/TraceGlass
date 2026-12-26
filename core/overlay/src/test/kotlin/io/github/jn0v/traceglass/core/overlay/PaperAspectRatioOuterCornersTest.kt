package io.github.jn0v.traceglass.core.overlay

import io.github.jn0v.traceglass.core.cv.MarkerResult
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.Executable
import kotlin.math.roundToInt

/**
 * The paper's proportions with marker corners in whole pixels (issue #73), on a
 * Letter sheet: its outer marker corners span 205.9 by 269.4 mm. A ratio fixed at
 * the A4 value (200 / 287) is 9 % off here.
 */
class PaperAspectRatioOuterCornersTest {
    private val letterW = 215.9
    private val letterH = 279.4
    private val truth = ((letterW - 10.0) / (letterH - 10.0)).toFloat()

    private fun rounded(r: MarkerResult): MarkerResult =
        r.copy(markers = r.markers.map { m ->
            m.copy(corners = m.corners.map { (x, y) ->
                Pair(x.roundToInt().toFloat(), y.roundToInt().toFloat())
            })
        })

    private fun ratio(sim: ProbeSim): Float {
        val calc = OverlayTransformCalculator()
        val frame = rounded(sim.frame())
        var t = OverlayTransform.IDENTITY
        repeat(60) { t = calc.computeSmoothed(frame, 720f, 1280f, t) }
        return t.paperAspectRatio
    }

    private fun assertAllWithin3Percent(places: List<ProbeSim>) {
        assertAll(places.mapIndexed { i, sim ->
            Executable {
                assertEquals(
                    truth, ratio(sim), truth * 0.03f,
                    "place $i (dist ${sim.distMm} mm, roll ${sim.rollDeg} deg)"
                )
            }
        })
    }

    @Test
    fun `flat and far on a letter sheet - within 3 percent at 20 places`() {
        assertAllWithin3Percent((0..19).map { i ->
            ProbeSim(
                f = 500.0, distMm = 470.0 + i * 2.0, tiltDeg = 0.0, rollDeg = i * 1.9,
                paperW = letterW, paperH = letterH
            )
        })
    }

    @Test
    fun `leaning 30 degrees and turned on a letter sheet - within 3 percent at 20 places`() {
        assertAllWithin3Percent((0..19).map { i ->
            ProbeSim(
                f = 750.0, distMm = 440.0 + (i + 1) * 1.5, tiltDeg = 30.0, yawDeg = 10.0,
                rollDeg = i * 1.9, paperW = letterW, paperH = letterH
            )
        })
    }
}
