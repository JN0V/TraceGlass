package io.github.jn0v.traceglass.core.overlay

import io.github.jn0v.traceglass.core.cv.impl.CustomShapeMarkerDetector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import kotlin.math.hypot

/**
 * The hand-drawn marks' detector feeding the overlay, on 1280 x 720 frames of
 * an A4 sheet (about 3 px a mm) with four 15 mm marks and a 10 mm dot drawn
 * about 65 mm in from the bottom-right mark.
 */
class CustomShapeOverlayTest {

    private val width = 1280
    private val height = 720

    private fun frame(hand: Boolean): ByteArray {
        val px = ByteArray(width * height) { 0x50.toByte() }
        fun fill(x0: Int, y0: Int, x1: Int, y1: Int, v: Int) {
            for (y in y0 until y1) for (x in x0 until x1) px[y * width + x] = v.toByte()
        }
        fill(200, 60, 1080, 682, 0xF0)
        fill(215, 75, 259, 119, 0x28)
        fill(1021, 75, 1065, 119, 0x28)
        fill(1021, 623, 1065, 667, 0x28)
        fill(215, 623, 259, 667, 0x28)
        for (y in 510 until 540) for (x in 878 until 908) {
            if (hypot(x + 0.5f - 893, y + 0.5f - 525) <= 15f) px[y * width + x] = 0x28
        }
        if (hand) fill(950, 560, width, height, 0xB4)
        return px
    }

    @Test
    fun `the overlay corner stays put while a hand hides a mark beside a drawn dot`() {
        val detector = CustomShapeMarkerDetector()
        val calculator = OverlayTransformCalculator()
        fun step(pixels: ByteArray): OverlayTransform {
            val result = detector.detect(ByteBuffer.wrap(pixels), width, height, width, 0)
            assertTrue(result.isTracking)
            return calculator.compute(result, width.toFloat(), height.toFloat())
        }
        // The bottom-right mark's centre: the place the overlay uses for a drawn mark.
        val corner = 1043f to 645f

        repeat(30) { step(frame(hand = false)) }
        val before = step(frame(hand = false)).paperCornersFrame!![2]
        assertEquals(corner.first, before.first, 6f)
        assertEquals(corner.second, before.second, 6f)

        // About two seconds of a hand over the mark: the corner must not drift
        // towards the dot (3 px = 1 mm).
        repeat(60) {
            val c = step(frame(hand = true)).paperCornersFrame!![2]
            assertEquals(corner.first, c.first, 6f)
            assertEquals(corner.second, c.second, 6f)
        }

        repeat(30) {
            val c = step(frame(hand = false)).paperCornersFrame!![2]
            assertEquals(corner.first, c.first, 6f)
            assertEquals(corner.second, c.second, 6f)
        }
    }
}
