package io.github.jn0v.traceglass.core.cv

import io.github.jn0v.traceglass.core.cv.impl.CustomShapeMarkerDetector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

class CustomShapeMarkerDetectorTest {

    private val detector = CustomShapeMarkerDetector()

    /** White sheet with solid dark squares of side [size] centred at the given points. */
    private class Sheet(val width: Int, val height: Int, val stride: Int = width) {
        val pixels = ByteArray(stride * height) { 0xF0.toByte() }

        fun square(cx: Int, cy: Int, size: Int, value: Int = 0x20) {
            for (y in cy - size / 2 until cy + size / 2) {
                for (x in cx - size / 2 until cx + size / 2) {
                    pixels[y * stride + x] = value.toByte()
                }
            }
        }

        /** Solid dark rectangle covering [x0, x1) x [y0, y1). */
        fun rect(x0: Int, y0: Int, x1: Int, y1: Int, value: Int = 0x20) {
            for (y in y0 until y1) for (x in x0 until x1) pixels[y * stride + x] = value.toByte()
        }

        /** Hollow square outline of side [size] and stroke [stroke] centred at the point. */
        fun outline(cx: Int, cy: Int, size: Int, stroke: Int) {
            val x0 = cx - size / 2; val y0 = cy - size / 2
            val x1 = x0 + size; val y1 = y0 + size
            rect(x0, y0, x1, y0 + stroke)
            rect(x0, y1 - stroke, x1, y1)
            rect(x0, y0, x0 + stroke, y1)
            rect(x1 - stroke, y0, x1, y1)
        }

        /**
         * Four marks of different sizes, each off a different distance from its
         * corner, so that every rotation sends each one to a distinct place.
         */
        fun unevenCorners() {
            square(80, 60, 30)
            square(540, 70, 36)
            square(570, 400, 24)
            square(100, 430, 40)
        }

        fun fourCorners(size: Int = 30) {
            square(80, 60, size)
            square(width - 80, 60, size)
            square(width - 80, height - 60, size)
            square(80, height - 60, size)
        }

        fun detect(d: CustomShapeMarkerDetector, rotation: Int = 0) =
            d.detect(ByteBuffer.wrap(pixels), width, height, stride, rotation)
    }

    @Test
    fun `four drawn shapes are reported as ids 0 to 3 in TL TR BR BL order`() {
        val sheet = Sheet(640, 480).also { it.fourCorners() }

        val result = sheet.detect(detector)

        assertEquals(4, result.markerCount)
        assertEquals(listOf(0, 1, 2, 3), result.markers.map { it.id })
        val (tl, tr, br, bl) = result.markers
        assertEquals(80f, tl.centerX, 4f); assertEquals(60f, tl.centerY, 4f)
        assertEquals(560f, tr.centerX, 4f); assertEquals(60f, tr.centerY, 4f)
        assertEquals(560f, br.centerX, 4f); assertEquals(420f, br.centerY, 4f)
        assertEquals(80f, bl.centerX, 4f); assertEquals(420f, bl.centerY, 4f)
        assertEquals(640, result.frameWidth)
        assertEquals(480, result.frameHeight)
    }

    @Test
    fun `each marker carries its outer paper corner at corners of its id`() {
        val sheet = Sheet(640, 480).also { it.fourCorners() }

        val result = sheet.detect(detector)

        result.markers.forEach { assertEquals(4, it.corners.size) }
        val (tl, tr, br, bl) = result.markers
        // The outer corner of a 30 px square centred on (80, 60) is (65, 45).
        assertEquals(65f, tl.corners[0].first, 6f); assertEquals(45f, tl.corners[0].second, 6f)
        assertEquals(575f, tr.corners[1].first, 6f); assertEquals(45f, tr.corners[1].second, 6f)
        assertEquals(575f, br.corners[2].first, 6f); assertEquals(435f, br.corners[2].second, 6f)
        assertEquals(65f, bl.corners[3].first, 6f); assertEquals(435f, bl.corners[3].second, 6f)
    }

    @Test
    fun `row stride padding is respected`() {
        val sheet = Sheet(640, 480, stride = 704).also { it.fourCorners() }

        assertEquals(4, sheet.detect(detector).markerCount)
    }

    private fun assertMarkers(result: MarkerResult, vararg expected: Pair<Float, Float>) {
        assertEquals(4, result.markerCount)
        assertEquals(listOf(0, 1, 2, 3), result.markers.map { it.id })
        result.markers.forEachIndexed { id, marker ->
            assertEquals(expected[id].first, marker.centerX, 4f, "centerX of id $id")
            assertEquals(expected[id].second, marker.centerY, 4f, "centerY of id $id")
        }
    }

    @Test
    fun `rotation 0 keeps the uneven sheet as it is`() {
        val sheet = Sheet(640, 480).also { it.unevenCorners() }

        val result = sheet.detect(detector, rotation = 0)

        assertEquals(640, result.frameWidth)
        assertEquals(480, result.frameHeight)
        assertMarkers(result, 80f to 60f, 540f to 70f, 570f to 400f, 100f to 430f)
    }

    @Test
    fun `rotation 90 maps every shape into the rotated frame`() {
        val sheet = Sheet(640, 480).also { it.unevenCorners() }

        val result = sheet.detect(detector, rotation = 90)

        assertEquals(480, result.frameWidth)
        assertEquals(640, result.frameHeight)
        // 90 degrees clockwise: source (x, y) lands at (480 - y, x).
        assertMarkers(result, 50f to 100f, 420f to 80f, 410f to 540f, 80f to 570f)
    }

    @Test
    fun `rotation 180 maps every shape into the rotated frame`() {
        val sheet = Sheet(640, 480).also { it.unevenCorners() }

        val result = sheet.detect(detector, rotation = 180)

        assertEquals(640, result.frameWidth)
        assertEquals(480, result.frameHeight)
        // 180 degrees: source (x, y) lands at (640 - x, 480 - y).
        assertMarkers(result, 70f to 80f, 540f to 50f, 560f to 420f, 100f to 410f)
    }

    @Test
    fun `rotation 270 maps every shape into the rotated frame`() {
        val sheet = Sheet(640, 480).also { it.unevenCorners() }

        val result = sheet.detect(detector, rotation = 270)

        assertEquals(480, result.frameWidth)
        assertEquals(640, result.frameHeight)
        // 270 degrees clockwise: source (x, y) lands at (y, 640 - x).
        assertMarkers(result, 70f to 100f, 400f to 70f, 430f to 540f, 60f to 560f)
    }

    @Test
    fun `rotation 270 reports each outer paper corner`() {
        val sheet = Sheet(640, 480).also { it.unevenCorners() }

        val (tl, tr, br, bl) = sheet.detect(detector, rotation = 270).markers

        // Source mark (540, 70) size 36 becomes TL, box x 52..88, y 82..118.
        assertEquals(52f, tl.corners[0].first, 6f); assertEquals(82f, tl.corners[0].second, 6f)
        // Source mark (570, 400) size 24 becomes TR, box x 388..412, y 58..82.
        assertEquals(412f, tr.corners[1].first, 6f); assertEquals(58f, tr.corners[1].second, 6f)
        // Source mark (100, 430) size 40 becomes BR, box x 410..450, y 520..560.
        assertEquals(450f, br.corners[2].first, 6f); assertEquals(560f, br.corners[2].second, 6f)
        // Source mark (80, 60) size 30 becomes BL, box x 45..75, y 545..575.
        assertEquals(45f, bl.corners[3].first, 6f); assertEquals(575f, bl.corners[3].second, 6f)
    }

    @Test
    fun `one mark far larger than the others does not lock`() {
        val sheet = Sheet(640, 480)
        sheet.square(80, 60, 30); sheet.square(560, 60, 30); sheet.square(80, 420, 30)
        // 110 px square: over 12 times the area of the 30 px ones, under the size limit.
        sheet.square(540, 400, 110)

        assertFalse(sheet.detect(detector).isTracking)
    }

    @Test
    fun `marks each covering too much of the frame do not lock`() {
        val sheet = Sheet(640, 480)
        // Four even 140 px squares: each over 5 % of the frame.
        listOf(100 to 100, 540 to 100, 540 to 380, 100 to 380).forEach { (x, y) ->
            sheet.square(x, y, 140)
        }

        assertFalse(sheet.detect(detector).isTracking)
    }

    @Test
    fun `a thin elongated mark does not lock`() {
        val sheet = Sheet(640, 480)
        sheet.square(80, 60, 30); sheet.square(560, 60, 30); sheet.square(80, 420, 30)
        // A 120 x 8 stroke: aspect 15, area close to the squares'.
        sheet.rect(500, 416, 620, 424)

        assertFalse(sheet.detect(detector).isTracking)
    }

    @Test
    fun `a hollow outline does not lock`() {
        val sheet = Sheet(640, 480)
        sheet.square(80, 60, 30); sheet.square(560, 60, 30); sheet.square(80, 420, 30)
        // 60 px outline with a 4 px stroke: a quarter of its box is ink.
        sheet.outline(560, 420, 60, 4)

        assertFalse(sheet.detect(detector).isTracking)
    }

    @Test
    fun `three shapes do not lock`() {
        val sheet = Sheet(640, 480)
        sheet.square(80, 60, 30); sheet.square(560, 60, 30); sheet.square(560, 420, 30)

        assertFalse(sheet.detect(detector).isTracking)
    }

    @Test
    fun `an extra mark of similar size inside the four is ignored`() {
        val sheet = Sheet(640, 480).also { it.fourCorners() }
        sheet.square(320, 240, 30)

        assertMarkers(sheet.detect(detector), 80f to 60f, 560f to 60f, 560f to 420f, 80f to 420f)
    }

    @Test
    fun `an extra mark of similar size outside the four is ambiguous`() {
        val sheet = Sheet(640, 480).also { it.fourCorners() }
        // Above the top edge of the four, between TL and TR: a fifth hull corner.
        sheet.square(320, 24, 30)

        assertFalse(sheet.detect(detector).isTracking)
    }

    // The 640 x 480 frame is worked on at half size. 32 px corner marks on even
    // coordinates become 16 x 16 = 256 working pixels, so half the smallest of
    // the four is 128; the extra marks below, outside the four, are sized
    // against that.

    @Test
    fun `an extra valid mark outside the four well under half their size is ignored`() {
        val sheet = Sheet(640, 480).also { it.fourCorners(size = 32) }
        // 16 x 16 source px: 8 x 8 = 64 working px, a quarter of a corner mark,
        // still above the minimum area, so it is a candidate.
        sheet.rect(312, 12, 328, 28)

        assertMarkers(sheet.detect(detector), 80f to 60f, 560f to 60f, 560f to 420f, 80f to 420f)
    }

    @Test
    fun `an extra valid mark outside the four just under half their size is ignored`() {
        val sheet = Sheet(640, 480).also { it.fourCorners(size = 32) }
        // 24 x 20 source px: 12 x 10 = 120 working px, under 128.
        sheet.rect(308, 10, 332, 30)

        assertMarkers(sheet.detect(detector), 80f to 60f, 560f to 60f, 560f to 420f, 80f to 420f)
    }

    @Test
    fun `an extra mark outside the four just over half their size is ambiguous`() {
        val sheet = Sheet(640, 480).also { it.fourCorners(size = 32) }
        // 24 x 22 source px: 12 x 11 = 132 working px, over 128.
        sheet.rect(308, 10, 332, 32)

        assertFalse(sheet.detect(detector).isTracking)
    }

    @Test
    fun `three marks with a fourth candidate inside them do not lock`() {
        val sheet = Sheet(640, 480)
        sheet.square(80, 60, 30); sheet.square(560, 60, 30); sheet.square(80, 420, 30)
        // Inside the triangle of the three: not a hull corner.
        sheet.square(200, 160, 30)

        assertFalse(sheet.detect(detector).isTracking)
    }

    @Test
    fun `small specks next to the shapes are ignored`() {
        val sheet = Sheet(640, 480).also { it.fourCorners() }
        sheet.square(320, 240, 4)

        assertEquals(4, sheet.detect(detector).markerCount)
    }

    @Test
    fun `a blank sheet does not lock`() {
        assertFalse(Sheet(640, 480).detect(detector).isTracking)
    }

    @Test
    fun `low contrast marks do not lock`() {
        val sheet = Sheet(640, 480)
        listOf(80 to 60, 560 to 60, 560 to 420, 80 to 420).forEach { (x, y) ->
            sheet.square(x, y, 30, value = 0xD0)
        }

        assertFalse(sheet.detect(detector).isTracking)
    }

    @Test
    fun `a dark band touching the frame edge is not a shape`() {
        val sheet = Sheet(640, 480).also { it.fourCorners() }
        for (y in 0 until 480) for (x in 0 until 10) sheet.pixels[y * 640 + x] = 0x10

        assertEquals(4, sheet.detect(detector).markerCount)
    }

    @Test
    fun `a buffer smaller than the frame yields no markers`() {
        val result = detector.detect(ByteBuffer.allocate(100), 640, 480, 640, 0)

        assertTrue(result.markers.isEmpty())
    }

    @Test
    fun `invalid dimensions yield no markers`() {
        val result = detector.detect(ByteBuffer.allocate(100), 0, 0, 0, 0)

        assertTrue(result.markers.isEmpty())
    }
}
