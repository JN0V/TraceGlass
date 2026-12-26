package io.github.jn0v.traceglass.core.overlay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The picture's proportions reported to the screen (OverlayTransform.paperAspectRatio)
 * must be the sheet's: the outer marker corners of the shipped A4 sheet span
 * 200 mm by 287 mm, whatever the phone's tilt or lens.
 */
class PaperAspectRatioTest {
    private val truth = 200f / 287f
    private val tolerance = truth * 0.03f

    // A Letter sheet (215.9 x 279.4 mm): its outer marker corners span 205.9 x 269.4 mm.
    // A ratio fixed at the A4 value is 9 % off on it.
    private val letterW = 215.9
    private val letterH = 279.4
    private val letterTruth = ((letterW - 2 * 5.0) / (letterH - 2 * 5.0)).toFloat()
    private val letterTolerance = letterTruth * 0.03f

    private fun feed(
        calc: OverlayTransformCalculator,
        sim: ProbeSim,
        frames: Int,
        noisePx: Double = 0.0,
        ids: List<Int> = listOf(0, 1, 2, 3)
    ): OverlayTransform {
        var t = OverlayTransform.IDENTITY
        repeat(frames) {
            t = calc.computeSmoothed(sim.frame(ids = ids, noisePx = noisePx), 720f, 1280f, t)
        }
        return t
    }

    /**
     * Flat phone.
     * Given the shipped marker sheet seen from straight above (tilt 0, 450 mm),
     * When the four markers are tracked for 60 frames,
     * Then a square of the picture is drawn square on the sheet, within 3 %.
     * Clauses: the sheet's ratio 200/287 -> assertEquals on paperAspectRatio, 3 %;
     * straight above -> tiltDeg 0; four markers, 60 frames -> feed.
     * Cheapest wrong change: a constant ratio of 1 or 0 -> fails the assertion.
     */
    @Test
    fun `flat phone - ratio is the sheet's`() {
        val t = feed(OverlayTransformCalculator(), ProbeSim(distMm = 450.0, tiltDeg = 0.0), 60)
        assertEquals(truth, t.paperAspectRatio, tolerance)
    }

    /**
     * Leaning phone.
     * Given the phone leaning 30 degrees over the sheet (450 mm),
     * When the four markers are tracked for 60 frames,
     * Then a square of the picture is drawn square on the sheet, within 3 % (today 14.5 % too tall).
     * Clauses: tilt 30 -> tiltDeg 30; ratio 200/287 within 3 % -> assertEquals.
     * Cheapest wrong change: keeping the picture's edge-length ratio -> 14.5 % off, fails.
     * A constant 200/287 is caught by the Letter sheet test below.
     */
    @Test
    fun `leaning phone 30 degrees - ratio is the sheet's`() {
        val t = feed(OverlayTransformCalculator(), ProbeSim(distMm = 450.0, tiltDeg = 30.0), 60)
        assertEquals(truth, t.paperAspectRatio, tolerance)
    }

    /**
     * Leaning phone, on a second sheet.
     * Given the phone leaning 30 degrees over a Letter sheet (215.9 x 279.4 mm, 450 mm),
     * When the four markers are tracked for 60 frames,
     * Then a square of the picture is drawn square on that sheet, within 3 %.
     * Clauses: tilt 30 -> tiltDeg 30; another sheet -> paperW/paperH of Letter;
     * ratio of its outer marker corners 205.9/269.4 within 3 % -> assertEquals.
     * Cheapest wrong change: a constant A4 ratio 200/287 -> 9 % off here, fails;
     * the edge-length ratio of the picture -> about 14 % off, fails.
     */
    @Test
    fun `leaning phone 30 degrees on a letter sheet - ratio is the sheet's`() {
        val sim = ProbeSim(distMm = 450.0, tiltDeg = 30.0, paperW = letterW, paperH = letterH)
        val t = feed(OverlayTransformCalculator(), sim, 60)
        assertEquals(letterTruth, t.paperAspectRatio, letterTolerance)
    }

    /**
     * Wide lens.
     * Given a wide lens (focal 500 px) 30 cm above the sheet and leaning 35 degrees,
     * When the four markers are tracked for 60 frames,
     * Then a square of the picture is drawn square on the sheet, within 3 % (today 19 %).
     * Clauses: wide lens -> f 500; 30 cm -> distMm 300; 35 degrees -> tiltDeg 35;
     * ratio within 3 % -> assertEquals.
     * Cheapest wrong change: a correction tuned to focal 1000 px only -> fails here.
     * A constant 200/287 is caught by the Letter sheet test below.
     */
    @Test
    fun `wide lens leaning 35 degrees - ratio is the sheet's`() {
        val t = feed(OverlayTransformCalculator(), ProbeSim(f = 500.0, distMm = 300.0, tiltDeg = 35.0), 60)
        assertEquals(truth, t.paperAspectRatio, tolerance)
    }

    /**
     * Wide lens, on a second sheet.
     * Given a wide lens (focal 500 px) 30 cm above a Letter sheet and leaning 35 degrees,
     * When the four markers are tracked for 60 frames,
     * Then a square of the picture is drawn square on that sheet, within 3 %.
     * Clauses: f 500, distMm 300, tiltDeg 35; Letter sheet -> paperW/paperH;
     * ratio 205.9/269.4 within 3 % -> assertEquals.
     * Cheapest wrong change: a constant A4 ratio -> 9 % off here, fails.
     */
    @Test
    fun `wide lens leaning 35 degrees on a letter sheet - ratio is the sheet's`() {
        val sim = ProbeSim(f = 500.0, distMm = 300.0, tiltDeg = 35.0, paperW = letterW, paperH = letterH)
        val t = feed(OverlayTransformCalculator(), sim, 60)
        assertEquals(letterTruth, t.paperAspectRatio, letterTolerance)
    }

    /**
     * Laid flat afterwards.
     * Given the four markers first seen with the phone leaning 35 degrees (30 frames),
     * When the phone is then laid flat above the sheet for 90 frames,
     * Then a square of the picture is drawn square on the sheet, within 3 % (today 21 %).
     * Clauses: first seen leaning -> the same calculator fed 30 frames at 35 degrees first;
     * laid flat 90 frames -> then 90 frames at tilt 0; ratio within 3 % -> assertEquals.
     * Cheapest wrong change: the ratio frozen on the first frame -> 21 % off, fails.
     */
    @Test
    fun `first seen leaning 35 degrees then laid flat - ratio is the sheet's`() {
        val calc = OverlayTransformCalculator()
        feed(calc, ProbeSim(distMm = 450.0, tiltDeg = 35.0), 30)
        val t = feed(calc, ProbeSim(distMm = 450.0, tiltDeg = 0.0), 90)
        assertEquals(truth, t.paperAspectRatio, tolerance)
    }

    /**
     * Jittering corners.
     * Given marker corners that jitter by 0.3 px (seed fixed at 42),
     * When the four markers are tracked for 60 frames at 30 degrees,
     * Then a square of the picture is drawn square on the sheet, within 3 %.
     * Clauses: jitter 0.3 px -> sim.frame(noisePx = 0.3); 30 degrees -> tiltDeg 30;
     * ratio within 3 % -> assertEquals.
     * Cheapest wrong change: a ratio from the last frame alone, unaveraged -> may drift off.
     */
    @Test
    fun `jittering corners at 30 degrees - ratio is the sheet's`() {
        val t = feed(OverlayTransformCalculator(), ProbeSim(distMm = 450.0, tiltDeg = 30.0, seed = 42), 60, noisePx = 0.3)
        assertEquals(truth, t.paperAspectRatio, tolerance)
    }

    /**
     * Hidden marker.
     * Given proportions settled with four markers at 30 degrees (60 frames),
     * When a hand hides one marker (id 2) for 300 frames,
     * Then the proportions do not move by more than 0.5 %.
     * Clauses: settled -> 60 four-marker frames, ratio noted; hidden marker -> 300 frames
     * with ids 0, 1, 3; not moved over 0.5 % -> assertEquals against the noted ratio.
     * Cheapest wrong change: feeding the running mean from estimated corners of a
     * three-marker frame, or resetting it -> the ratio moves, fails.
     */
    @Test
    fun `hidden marker for 300 frames - ratio does not move`() {
        val calc = OverlayTransformCalculator()
        val sim = ProbeSim(distMm = 450.0, tiltDeg = 30.0)
        val settled = feed(calc, sim, 60).paperAspectRatio
        val t = feed(calc, sim, 300, ids = listOf(0, 1, 3))
        assertEquals(settled, t.paperAspectRatio, settled * 0.005f)
    }
}
