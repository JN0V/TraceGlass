package io.github.jn0v.traceglass.core.overlay

import io.github.jn0v.traceglass.core.cv.impl.CustomShapeMarkerDetector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * A leaning phone must not stretch the picture drawn on hand-drawn marks: the
 * sheet's width / height the overlay maps the picture to stays within 5 % of
 * the one seen from straight above, whatever the marks' shape. Rendered frames
 * through the real detector and calculator.
 */
class CustomShapeLeanTest {

    private fun aspectRatio(camera: DrawnSheetCamera, marks: List<DrawnSheetCamera.Mark>): Float {
        assertTrue(camera.sheetInView(), "sheet in view")
        val detector = CustomShapeMarkerDetector()
        val calculator = OverlayTransformCalculator()
        val pixels = camera.render(marks)
        var transform = OverlayTransform.IDENTITY
        repeat(5) {
            val result = detector.detect(ByteBuffer.wrap(pixels), camera.width, camera.height, camera.width, 0)
            assertEquals(listOf(0, 1, 2, 3), result.markers.map { it.id }, "four marks found")
            transform = calculator.compute(result, camera.width.toFloat(), camera.height.toFloat())
        }
        return transform.paperAspectRatio
    }

    private val leans = listOf(
        // tilt, yaw, roll: 30 degrees about each of the sheet's edges, then mixed.
        Triple(30.0, 0.0, 0.0),
        Triple(-30.0, 0.0, 0.0),
        Triple(0.0, 30.0, 0.0),
        Triple(0.0, -30.0, 0.0),
        Triple(30.0, 0.0, 10.0),
        Triple(20.0, 20.0, 0.0),
        Triple(25.0, -15.0, -10.0)
    )

    private fun assertNoStretch(marks: List<DrawnSheetCamera.Mark>, name: String) {
        val flat = aspectRatio(DrawnSheetCamera(distMm = 500.0), marks)
        for ((tilt, yaw, roll) in leans) {
            val ratio = aspectRatio(DrawnSheetCamera(distMm = 500.0, tiltDeg = tilt, yawDeg = yaw, rollDeg = roll), marks)
            val stretch = ratio / flat - 1f
            assertTrue(abs(stretch) < 0.05f, "$name, tilt $tilt yaw $yaw roll $roll: ${"%.1f".format(stretch * 100)} %")
        }
    }

    @Test
    fun `seen from above, the ratio is the marks' places'`() {
        // The 20 mm marks' centres, 15 mm in from the A4 sheet's corners: 267 x 180 mm.
        assertEquals(267f / 180f, aspectRatio(DrawnSheetCamera(distMm = 500.0), DrawnSheetCamera.marks()), 0.04f)
    }

    @Test
    fun `a phone leaning 30 degrees does not stretch the picture on distinct shapes`() {
        assertNoStretch(DrawnSheetCamera.marks(), "shapes")
    }

    @Test
    fun `a phone leaning 30 degrees does not stretch the picture on marks longer than tall`() {
        assertNoStretch(DrawnSheetCamera.longMarks(), "long marks")
    }
}
