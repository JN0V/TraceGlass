package io.github.jn0v.traceglass.core.cv

import io.github.jn0v.traceglass.core.cv.impl.CustomShapeMarkerDetector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import kotlin.math.hypot

/**
 * Camera-sized scenes (1280 x 720) of an A4 sheet in landscape on a desk, with
 * four 15 mm hand-drawn marks 5 mm in from the paper corners: about 3 px a mm.
 */
class CustomShapeSceneTest {

    private val detector = CustomShapeMarkerDetector()

    private class Scene(
        val desk: Int = 0x50,
        val paper: Int = 0xF0,
        val ox: Int = 0,
        val oy: Int = 0
    ) {
        val width = 1280
        val height = 720
        val pixels = ByteArray(width * height) { desk.toByte() }

        init {
            fill(200, 60, 1080, 682, paper)
        }

        fun fill(x0: Int, y0: Int, x1: Int, y1: Int, value: Int) {
            for (y in maxOf(0, y0 + oy) until minOf(height, y1 + oy)) {
                for (x in maxOf(0, x0 + ox) until minOf(width, x1 + ox)) pixels[y * width + x] = value.toByte()
            }
        }

        fun disc(cx: Int, cy: Int, diameter: Int, value: Int = INK) {
            val r = diameter / 2f
            for (y in cy - diameter until cy + diameter) for (x in cx - diameter until cx + diameter) {
                if (hypot(x + 0.5f - cx, y + 0.5f - cy) <= r) {
                    pixels[(y + oy) * width + x + ox] = value.toByte()
                }
            }
        }

        /** Four distinct shapes: square, disc, triangle, diamond, 15 mm each. */
        fun marks() {
            fill(215, 75, 259, 119, INK)
            disc(1043, 97, 44)
            // Right triangle with its right angle at the paper's bottom-right corner.
            for (i in 0 until 44) fill(1065 - i - 1, 623 + i, 1065, 623 + i + 1, INK)
            // Diamond centred on (237, 645).
            for (i in 0 until 22) {
                fill(237 - i, 645 - 22 + i, 237 + i + 1, 645 - 22 + i + 1, INK)
                fill(237 - i, 645 + 22 - i, 237 + i + 1, 645 + 22 - i + 1, INK)
            }
        }

        /** A filled 10 mm dot drawn on the sheet about 65 mm in from the bottom-right mark. */
        fun dot() = disc(893, 525, 30)

        /** A hand over the bottom-right mark, coming in from the frame's edge. */
        fun hand() {
            for (y in 560 until height) for (x in 950 until width) pixels[y * width + x] = 0xB4.toByte()
        }

        fun detect(d: CustomShapeMarkerDetector) =
            d.detect(ByteBuffer.wrap(pixels), width, height, width, 0)

        companion object {
            const val INK = 0x28
        }
    }

    /** Centres of the four marks, TL TR BR BL, as drawn by [Scene.marks]. */
    private val tl = 237f to 97f
    private val tr = 1043f to 97f
    private val br = 1050f to 652f
    private val bl = 237f to 645f

    private fun assertAt(result: MarkerResult, ids: List<Int>, ox: Int = 0, oy: Int = 0) {
        val expected = listOf(tl, tr, br, bl)
        assertEquals(ids, result.markers.map { it.id })
        for (marker in result.markers) {
            val (x, y) = expected[marker.id]
            assertEquals(x + ox, marker.centerX, 8f, "centerX of id ${marker.id}")
            assertEquals(y + oy, marker.centerY, 8f, "centerY of id ${marker.id}")
        }
    }

    @Test
    fun `four distinct drawn shapes lock`() {
        val scene = Scene().also { it.marks() }

        assertAt(scene.detect(detector), listOf(0, 1, 2, 3))
    }

    @Test
    fun `a drawn dot never takes the place of a mark under a hand`() {
        val clear = Scene().also { it.marks(); it.dot() }
        val covered = Scene().also { it.marks(); it.dot(); it.hand() }

        assertAt(clear.detect(detector), listOf(0, 1, 2, 3))
        repeat(30) {
            // The three marks still seen are reported; the hidden one is not
            // replaced by the dot, so the overlay keeps its corner.
            assertAt(covered.detect(detector), listOf(0, 1, 3))
        }
        assertAt(clear.detect(detector), listOf(0, 1, 2, 3))
    }

    @Test
    fun `a hidden mark follows the camera's small moves and comes back where it is`() {
        assertAt(Scene().also { it.marks(); it.dot() }.detect(detector), listOf(0, 1, 2, 3))
        for (step in 1..10) {
            val covered = Scene(ox = -4 * step, oy = -2 * step).also { it.marks(); it.dot(); it.hand() }
            assertAt(covered.detect(detector), listOf(0, 1, 3), -4 * step, -2 * step)
        }
        val back = Scene(ox = -40, oy = -20).also { it.marks(); it.dot() }
        assertAt(back.detect(detector), listOf(0, 1, 2, 3), -40, -20)
    }

    @Test
    fun `a dot locked first for a hidden mark gives way to the mark once seen`() {
        val covered = Scene().also { it.marks(); it.dot(); it.hand() }
        val clear = Scene().also { it.marks(); it.dot() }

        // Nothing tells the dot from a mark on a first frame with the mark hidden.
        assertEquals(listOf(0, 1, 2, 3), covered.detect(detector).markers.map { it.id })
        // Once the mark shows, the dot is inside the four again.
        assertAt(clear.detect(detector), listOf(0, 1, 2, 3))
    }

    @Test
    fun `a sheet moved far while unseen locks again at its new place`() {
        assertAt(Scene().also { it.marks() }.detect(detector), listOf(0, 1, 2, 3))

        val moved = Scene(ox = 90, oy = 25).also { it.marks() }

        assertAt(moved.detect(detector), listOf(0, 1, 2, 3), 90, 25)
    }

    @Test
    fun `marks on a pale desk lock`() {
        for (percent in listOf(77, 80, 85)) {
            val scene = Scene(desk = 0xF0 * percent / 100).also { it.marks() }

            assertAt(CustomShapeMarkerDetector().let(scene::detect), listOf(0, 1, 2, 3))
        }
    }

    @Test
    fun `marks touching the paper edge on a pale desk lock`() {
        for (percent in listOf(77, 85)) assertCornerMarksLockOnDesk(percent)
    }

    private fun assertCornerMarksLockOnDesk(percent: Int) {
        val detector = CustomShapeMarkerDetector()
        val scene = Scene(desk = 0xF0 * percent / 100)
        // 15 mm squares right in the paper's corners.
        scene.fill(200, 60, 244, 104, Scene.INK)
        scene.fill(1036, 60, 1080, 104, Scene.INK)
        scene.fill(1036, 638, 1080, 682, Scene.INK)
        scene.fill(200, 638, 244, 682, Scene.INK)

        val result = scene.detect(detector)

        assertEquals(listOf(0, 1, 2, 3), result.markers.map { it.id })
        assertEquals(200f, result.markers[0].corners[0].first, 6f)
        assertEquals(682f, result.markers[3].corners[3].second, 6f)
    }

    @Test
    fun `a filled area drawn inside the marks is ignored`() {
        for (mm in listOf(8, 15, 30, 60)) {
            val scene = Scene().also { it.marks() }
            val side = mm * 3
            scene.fill(640 - side / 2, 371 - side / 2, 640 + side / 2, 371 + side / 2, Scene.INK)

            assertAt(CustomShapeMarkerDetector().let(scene::detect), listOf(0, 1, 2, 3))
        }
    }

    @Test
    fun `a drawing and a dark object on the sheet are ignored`() {
        val scene = Scene().also { it.marks() }
        // A shaded drawing: several filled patches and strokes.
        scene.disc(420, 300, 60)
        scene.fill(500, 420, 620, 450, Scene.INK)
        scene.disc(800, 250, 24)
        // A dark phone-sized object lying on the sheet near a corner mark.
        scene.fill(820, 480, 980, 600, 0x18)

        assertAt(scene.detect(detector), listOf(0, 1, 2, 3))
    }

    @Test
    fun `a dark mark beside the sheet as large as the marks is ambiguous`() {
        val scene = Scene(desk = 0xC0).also { it.marks() }
        // A dark spot on the pale desk, outside the four.
        scene.disc(640, 30, 44)

        assertFalse(scene.detect(detector).isTracking)
    }

    @Test
    fun `a dark desk still locks`() {
        val scene = Scene(desk = 0x30).also { it.marks() }

        assertTrue(scene.detect(detector).isTracking)
        assertAt(scene.detect(detector), listOf(0, 1, 2, 3))
    }
}
