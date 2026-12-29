package io.github.jn0v.traceglass.core.cv

import io.github.jn0v.traceglass.core.cv.impl.CustomShapeMarkerDetector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.util.Random
import kotlin.math.hypot

/**
 * The phone lifted and put back at another lean and turn, or a mark drawn again
 * elsewhere: once the four marks are in view and still, all four are reported
 * at their new places within a second or two. A drawn dot under a hand's mark
 * stays refused.
 */
class CustomShapePutBackTest {

    private fun detect(detector: CustomShapeMarkerDetector, camera: DrawnSheetCamera, pixels: ByteArray) =
        detector.detect(ByteBuffer.wrap(pixels), camera.width, camera.height, camera.width, 0)

    /** Px between each reported mark and where [marks] project, or null unless all four are reported. */
    private fun worstError(result: MarkerResult, camera: DrawnSheetCamera, marks: List<DrawnSheetCamera.Mark>): Double? {
        if (result.markers.map { it.id } != listOf(0, 1, 2, 3)) return null
        return result.markers.maxOf { m ->
            val (x, y) = camera.project(marks[m.id].centreX, marks[m.id].centreY)
            hypot(m.centerX - x, m.centerY - y)
        }
    }

    /**
     * Locks from straight above, then shows [after] for [frames] frames; returns
     * the first frame index where all four are reported within 3 mm (10 px), or -1.
     */
    private fun framesToRelock(
        after: DrawnSheetCamera,
        marks: List<DrawnSheetCamera.Mark> = DrawnSheetCamera.marks(),
        afterMarks: List<DrawnSheetCamera.Mark> = marks,
        frames: Int = 60
    ): Int {
        val detector = CustomShapeMarkerDetector()
        val above = DrawnSheetCamera()
        val first = detect(detector, above, above.render(marks))
        assertTrue((worstError(first, above, marks) ?: Double.MAX_VALUE) < 10.0, "locks from above")
        val pixels = after.render(afterMarks)
        var relocked = -1
        for (i in 0 until frames) {
            val error = worstError(detect(detector, after, pixels), after, afterMarks)
            if (error != null && error < 10.0) {
                if (relocked < 0) relocked = i
            } else {
                relocked = -1
            }
        }
        return relocked
    }

    @Test
    fun `the phone put back leaning 20 degrees and turned 15 locks on the marks again`() {
        for ((tilt, yaw, roll) in listOf(
            Triple(20.0, 15.0, 0.0), Triple(20.0, 0.0, 15.0), Triple(-20.0, -15.0, 0.0), Triple(0.0, 20.0, -10.0)
        )) {
            val camera = DrawnSheetCamera(tiltDeg = tilt, yawDeg = yaw, rollDeg = roll)
            assertTrue(camera.sheetInView())
            val at = framesToRelock(camera)
            assertTrue(at in 0..45, "tilt $tilt, yaw $yaw, roll $roll: relocked at frame $at")
        }
    }

    @Test
    fun `random put-backs all lock on the marks again within a second or two`() {
        val random = Random(7)
        repeat(100) { n ->
            var camera: DrawnSheetCamera
            do {
                camera = DrawnSheetCamera(
                    distMm = 430.0 + random.nextDouble() * 80,
                    tiltDeg = (random.nextDouble() * 2 - 1) * 25,
                    yawDeg = (random.nextDouble() * 2 - 1) * 20,
                    rollDeg = (random.nextDouble() * 2 - 1) * 15,
                    shiftXMm = (random.nextDouble() * 2 - 1) * 10,
                    shiftYMm = (random.nextDouble() * 2 - 1) * 10
                )
            } while (!camera.sheetInView())
            val withDot = n % 2 == 1
            val marks = DrawnSheetCamera.marks() + if (withDot) listOf(DrawnSheetCamera.dot()) else emptyList()
            val at = framesToRelock(camera, marks)
            assertTrue(
                at in 0..45,
                "put-back $n (dist ${camera.distMm}, tilt ${camera.tiltDeg}, yaw ${camera.yawDeg}, roll ${camera.rollDeg}, " +
                    "shift ${camera.shiftXMm} ${camera.shiftYMm}, dot $withDot): relocked at frame $at"
            )
        }
    }

    @Test
    fun `a mark rubbed out and drawn again elsewhere is taken at its new place`() {
        val marks = DrawnSheetCamera.marks()
        // The bottom-right triangle redrawn 25 mm left and 20 mm up (32 mm): more
        // than a tenth of the sheet's side in the picture, so it jumps alone.
        val redrawn = marks.toMutableList().also {
            it[2] = DrawnSheetCamera.Mark(
                { x, y -> x <= 267.0 && y <= 185.0 && (267.0 - x) + (185.0 - y) <= 20.0 },
                267.0 - 20.0 / 3, 185.0 - 20.0 / 3
            )
        }

        val at = framesToRelock(DrawnSheetCamera(), marks, redrawn)

        assertTrue(at in 0..45, "relocked at frame $at")
    }

    @Test
    fun `a drawn dot under a hand stays refused for as long as the hand stays`() {
        val detector = CustomShapeMarkerDetector()
        val camera = DrawnSheetCamera(tiltDeg = 15.0, yawDeg = 10.0)
        val marks = DrawnSheetCamera.marks() + DrawnSheetCamera.dot()
        val clear = camera.render(marks)
        val covered = camera.render(marks, covered = DrawnSheetCamera.hand)

        assertEquals(listOf(0, 1, 2, 3), detect(detector, camera, clear).markers.map { it.id })
        repeat(300) {
            assertEquals(listOf(0, 1, 3), detect(detector, camera, covered).markers.map { it.id }, "frame $it")
        }
        assertTrue((worstError(detect(detector, camera, clear), camera, marks) ?: Double.MAX_VALUE) < 10.0)
    }

    @Test
    fun `covering the lens then putting the phone back elsewhere still locks again`() {
        val detector = CustomShapeMarkerDetector()
        val above = DrawnSheetCamera()
        val marks = DrawnSheetCamera.marks()
        detect(detector, above, above.render(marks))
        val dark = ByteArray(above.width * above.height) { 0x08 }
        repeat(10) { assertTrue(detect(detector, above, dark).markers.isEmpty()) }

        val after = DrawnSheetCamera(tiltDeg = 20.0, yawDeg = 15.0)
        assertTrue(after.sheetInView())
        val pixels = after.render(marks)
        var last: MarkerResult? = null
        repeat(45) { last = detect(detector, after, pixels) }

        assertTrue((worstError(last!!, after, marks) ?: Double.MAX_VALUE) < 10.0)
    }
}
