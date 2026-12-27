package io.github.jn0v.traceglass.feature.onboarding

import androidx.camera.core.ImageProxy
import io.github.jn0v.traceglass.core.cv.DetectedMarker
import io.github.jn0v.traceglass.core.cv.MarkerDetector
import io.github.jn0v.traceglass.core.cv.MarkerResult
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

/** The count of the sheet's markers: a failed picture and duplicate ids. */
class WalkthroughAnalyzerCountTest {

    private var seen: List<Int>? = emptyList()
    private val detector = object : MarkerDetector {
        override fun detect(frameBuffer: ByteBuffer, width: Int, height: Int, rowStride: Int, rotation: Int): MarkerResult {
            val ids = seen ?: throw RuntimeException("Detection failed")
            return MarkerResult(
                ids.map { DetectedMarker(it, 100f, 100f, listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f), 1f) },
                5L, 640, 480
            )
        }
    }
    private val analyzer = WalkthroughAnalyzer(detector)

    private fun frame(): ImageProxy {
        val buffer = ByteBuffer.allocateDirect(640 * 480)
        val plane = mockk<ImageProxy.PlaneProxy> {
            every { this@mockk.buffer } returns buffer
            every { this@mockk.rowStride } returns 640
        }
        return mockk {
            every { width } returns 640
            every { height } returns 480
            every { planes } returns arrayOf(plane)
            every { imageInfo } returns mockk { every { rotationDegrees } returns 0 }
            every { close() } returns Unit
        }
    }

    @Test
    fun `a picture whose analysis throws leaves the count unchanged`() {
        seen = listOf(0, 3)
        analyzer.analyze(frame())

        seen = null
        analyzer.analyze(frame())

        assertEquals(2, analyzer.markersInView.value)
        assertFalse(analyzer.markersFound.value)
    }

    @Test
    fun `the same id twice counts once and does not confirm`() {
        seen = listOf(0, 0, 1, 2, 2, 17)
        analyzer.analyze(frame())

        assertEquals(3, analyzer.markersInView.value)
        assertFalse(analyzer.markersFound.value)
    }
}
