package io.github.jn0v.traceglass.core.overlay

import io.github.jn0v.traceglass.core.cv.MarkerResult
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.Executable
import kotlin.math.roundToInt

/**
 * The paper's proportions (OverlayTransform.paperAspectRatio) when the detector
 * gives marker corners in whole pixels, as a real detector does with small markers.
 * The outer marker corners of the shipped A4 sheet span 200 mm by 287 mm.
 */
class PaperAspectRatioRoundedCornersTest {
    private val truth = 200f / 287f

    /** The frame as a detector giving whole-pixel corners reports it. */
    private fun rounded(r: MarkerResult): MarkerResult =
        r.copy(markers = r.markers.map { m ->
            m.copy(corners = m.corners.map { (x, y) ->
                Pair(x.roundToInt().toFloat(), y.roundToInt().toFloat())
            })
        })

    private fun feed(calc: OverlayTransformCalculator, sim: ProbeSim, frames: Int): OverlayTransform {
        val frame = rounded(sim.frame())
        var t = OverlayTransform.IDENTITY
        repeat(frames) { t = calc.computeSmoothed(frame, 720f, 1280f, t) }
        return t
    }

    /**
     * A flat phone where whole-pixel rounding shortens the markers' sides along the
     * width and lengthens those along the height: focal 500 px, 485.4 mm above,
     * a scale of 1.03 px per mm, markers 15.45 px wide. With the marker-side measure
     * of the base code its ratio comes out about 6.5 % too wide.
     */
    private fun flatBiasedPlace() = ProbeSim(f = 500.0, distMm = 500.0 / 1.03, tiltDeg = 0.0)

    /**
     * Flat and far.
     * Given a flat phone (tilt 0), markers about 15 px wide (focal 500 px, 470 to 508 mm
     * above), corners rounded to whole pixels,
     * When the proportions are measured from 20 places (distance and roll varied, each
     * on a fresh calculator, 60 frames),
     * Then a circle is within 3 % in each: paperAspectRatio within 3 % of 200/287.
     * Clauses: flat -> tiltDeg 0; 15 px markers -> f 500 at about 500 mm;
     * whole pixels -> rounded(); 20 places -> 20 ProbeSim, one being the biased place
     * above; within 3 % in each -> one assertEquals a place, all run by assertAll.
     * Cheapest wrong change: averaging more frames of the same place -> the rounding
     * bias is the same on each frame, still 6.5 % off at the biased place, fails.
     */
    @Test
    fun `flat and far - a circle is within 3 percent at 20 places`() {
        val places = listOf(flatBiasedPlace()) + (1..19).map { i ->
            ProbeSim(f = 500.0, distMm = 470.0 + i * 2.0, tiltDeg = 0.0, rollDeg = i * 1.9)
        }
        assertAll(places.mapIndexed { i, sim ->
            Executable {
                val t = feed(OverlayTransformCalculator(), sim, 60)
                assertEquals(truth, t.paperAspectRatio, truth * 0.03f, "place $i (dist ${sim.distMm} mm, roll ${sim.rollDeg} deg)")
            }
        })
    }

    /**
     * Leaning, as #65 asks.
     * Given a phone leaning 30 degrees, markers about 25 px wide (focal 750 px, 441.5 to
     * 468.5 mm away), corners rounded to whole pixels,
     * When the proportions are measured from 20 places (distance and roll varied, each
     * on a fresh calculator, 60 frames),
     * Then a circle is within 3 % in each: paperAspectRatio within 3 % of 200/287.
     * Clauses: leaning 30 -> tiltDeg 30; 25 px markers -> f 750 at about 450 mm;
     * whole pixels -> rounded(); 20 places -> 20 ProbeSim; within 3 % in each ->
     * one assertEquals a place, all run by assertAll.
     * Cheapest wrong change: a fix for the flat phone that reads the ratio from the
     * picture's outer edges -> about 14 % off when leaning, fails.
     */
    @Test
    fun `leaning 30 degrees - a circle is within 3 percent at 20 places`() {
        val places = (0..19).map { i ->
            ProbeSim(f = 750.0, distMm = 440.0 + (i + 1) * 1.5, tiltDeg = 30.0, rollDeg = i * 1.9)
        }
        assertAll(places.mapIndexed { i, sim ->
            Executable {
                val t = feed(OverlayTransformCalculator(), sim, 60)
                assertEquals(truth, t.paperAspectRatio, truth * 0.03f, "place $i (dist ${sim.distMm} mm, roll ${sim.rollDeg} deg)")
            }
        })
    }

    /**
     * Nudged phone.
     * Given a drawing begun: 60 frames, flat phone, 15 px markers, whole-pixel corners,
     * at the biased place above, its ratio noted,
     * When the phone is nudged (30 frames 1.5 cm higher, at 500 mm) and set back
     * (30 frames at the first place),
     * Then the proportions stay within 1 % of what they were (the noted ratio).
     * Clauses: drawing begun -> the same calculator fed 60 frames first;
     * nudged -> 30 frames at another place; set back -> 30 frames at the first place;
     * within 1 % of what they were -> assertEquals against the noted ratio, 1 %.
     * Cheapest wrong change: keep the running mean over every place -> the nudge
     * moves it by about 1.5 % here, fails.
     */
    @Test
    fun `nudged and set back - the proportions stay within 1 percent`() {
        val calc = OverlayTransformCalculator()
        val place = flatBiasedPlace()
        val before = feed(calc, place, 60).paperAspectRatio
        feed(calc, ProbeSim(f = 500.0, distMm = 500.0, tiltDeg = 0.0), 30)
        val after = feed(calc, place, 30).paperAspectRatio
        assertEquals(before, after, before * 0.01f)
    }
}
