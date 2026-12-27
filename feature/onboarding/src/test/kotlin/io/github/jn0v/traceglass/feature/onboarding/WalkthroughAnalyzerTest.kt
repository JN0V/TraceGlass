package io.github.jn0v.traceglass.feature.onboarding

import androidx.camera.core.ImageProxy
import io.github.jn0v.traceglass.core.cv.DetectedMarker
import io.github.jn0v.traceglass.core.cv.MarkerDetector
import io.github.jn0v.traceglass.core.cv.MarkerResult
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

class WalkthroughAnalyzerTest {

    private lateinit var markerDetector: MarkerDetector
    private lateinit var analyzer: WalkthroughAnalyzer

    @BeforeEach
    fun setUp() {
        markerDetector = mockk()
        analyzer = WalkthroughAnalyzer(markerDetector)
    }

    private fun mockImageProxy(
        width: Int = 640,
        height: Int = 480,
        rowStride: Int = 640,
        rotation: Int = 0
    ): ImageProxy {
        val buffer = ByteBuffer.allocateDirect(rowStride * height)
        val plane = mockk<ImageProxy.PlaneProxy> {
            every { this@mockk.buffer } returns buffer
            every { this@mockk.rowStride } returns rowStride
        }
        val imageInfo = mockk<android.media.ImageReader>()
        return mockk<ImageProxy> {
            every { this@mockk.width } returns width
            every { this@mockk.height } returns height
            every { planes } returns arrayOf(plane)
            every { this@mockk.imageInfo } returns mockk {
                every { rotationDegrees } returns rotation
            }
            every { close() } returns Unit
        }
    }

    @Nested
    inner class InitialState {
        @Test
        fun `markersFound is initially false`() {
            assertFalse(analyzer.markersFound.value)
        }
    }

    @Nested
    inner class Analyze {
        @Test
        fun `sets markersFound to true when markers detected`() {
            val marker = DetectedMarker(
                id = 0,
                centerX = 100f,
                centerY = 100f,
                corners = listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f),
                confidence = 0.9f
            )
            every { markerDetector.detect(any(), any(), any(), any(), any()) } returns
                MarkerResult(markers = listOf(marker), detectionTimeMs = 5L)

            val image = mockImageProxy()
            analyzer.analyze(image)

            assertTrue(analyzer.markersFound.value)
            verify { image.close() }
        }

        @Test
        fun `markersFound stays false when no markers detected`() {
            every { markerDetector.detect(any(), any(), any(), any(), any()) } returns
                MarkerResult(markers = emptyList(), detectionTimeMs = 5L)

            val image = mockImageProxy()
            analyzer.analyze(image)

            assertFalse(analyzer.markersFound.value)
            verify { image.close() }
        }

        @Test
        fun `always closes image even on detection failure`() {
            every { markerDetector.detect(any(), any(), any(), any(), any()) } throws
                RuntimeException("Detection failed")

            val image = mockImageProxy()
            analyzer.analyze(image)

            assertFalse(analyzer.markersFound.value)
            verify { image.close() }
        }

        @Test
        fun `passes correct parameters to marker detector`() {
            every { markerDetector.detect(any(), any(), any(), any(), any()) } returns
                MarkerResult(markers = emptyList(), detectionTimeMs = 5L)

            val image = mockImageProxy(width = 800, height = 600, rowStride = 832, rotation = 90)
            analyzer.analyze(image)

            verify {
                markerDetector.detect(
                    frameBuffer = any(),
                    width = 800,
                    height = 600,
                    rowStride = 832,
                    rotation = 90
                )
            }
        }

        @Test
        fun `markersFound stays true after subsequent empty detections`() {
            val marker = DetectedMarker(
                id = 0,
                centerX = 100f,
                centerY = 100f,
                corners = listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f),
                confidence = 0.9f
            )
            every { markerDetector.detect(any(), any(), any(), any(), any()) } returns
                MarkerResult(markers = listOf(marker), detectionTimeMs = 5L)

            analyzer.analyze(mockImageProxy())
            assertTrue(analyzer.markersFound.value)

            // Second analysis with no markers
            every { markerDetector.detect(any(), any(), any(), any(), any()) } returns
                MarkerResult(markers = emptyList(), detectionTimeMs = 5L)

            analyzer.analyze(mockImageProxy())
            assertTrue(analyzer.markersFound.value) // stays true
        }
    }

    /** Makes the detector return one marker for each of [ids], in the next pictures. */
    private fun detectorSees(vararg ids: Int) {
        every { markerDetector.detect(any(), any(), any(), any(), any()) } returns
            MarkerResult(
                markers = ids.map { id ->
                    DetectedMarker(
                        id = id,
                        centerX = 100f + id,
                        centerY = 100f,
                        corners = listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f),
                        confidence = 0.9f
                    )
                },
                detectionTimeMs = 5L,
                frameWidth = 640,
                frameHeight = 480
            )
    }

    /*
     * One marker.
     * Given only marker #0 in view, When the camera pictures are analysed,
     * Then the walkthrough keeps searching and shows "1 of 4 markers in view".
     * Clauses:
     * - only #0 in view, over several pictures: detectorSees(0), two pictures analysed.
     * - keeps searching: markersFound stays false (fails on today's "any marker confirms").
     * - shows 1 of 4: markersInView is 1 (fails if the count is missing or wrong).
     * Cheapest cheat: none, markersFound false and the count 1 must both hold.
     */
    @Test
    fun `one marker of the sheet in view keeps searching and counts 1 of 4`() {
        detectorSees(0)

        analyzer.analyze(mockImageProxy())
        analyzer.analyze(mockImageProxy())

        assertFalse(analyzer.markersFound.value, "setup confirmed with only marker #0 in view")
        assertEquals(1, analyzer.markersInView.value)
    }

    /*
     * Two markers.
     * Given only markers #0 and #3 in view, When the camera pictures are analysed,
     * Then the walkthrough keeps searching and shows "2 of 4 markers in view".
     * Clauses:
     * - #0 and #3 in one picture, several pictures: detectorSees(0, 3), two pictures.
     * - keeps searching: markersFound false.
     * - 2 of 4: markersInView is 2 (a count stuck at 1, "some marker", fails).
     */
    @Test
    fun `two markers of the sheet in view keep searching and count 2 of 4`() {
        detectorSees(0, 3)

        analyzer.analyze(mockImageProxy())
        analyzer.analyze(mockImageProxy())

        assertFalse(analyzer.markersFound.value, "setup confirmed with only markers #0 and #3 in view")
        assertEquals(2, analyzer.markersInView.value)
    }

    /*
     * Four markers.
     * Given markers #0, #1, #2 and #3 in one picture, When it is analysed,
     * Then the walkthrough shows "Markers detected!".
     * Clauses:
     * - the four ids in one picture: detectorSees(0, 1, 2, 3), one picture.
     * - confirmed: markersFound true (a rule that never confirms fails).
     * - the count of that picture: markersInView 4.
     */
    @Test
    fun `the four markers of the sheet in one picture confirm the setup`() {
        detectorSees(0, 1, 2, 3)

        analyzer.analyze(mockImageProxy())

        assertTrue(analyzer.markersFound.value, "setup not confirmed with markers #0 to #3 in one picture")
        assertEquals(4, analyzer.markersInView.value)
    }

    /*
     * Not of the sheet.
     * Given only a marker #17 in view, When the camera pictures are analysed,
     * Then the walkthrough keeps searching and shows "0 of 4 markers in view".
     * Clauses:
     * - only #17, an id the sheet does not carry: detectorSees(17), two pictures.
     * - keeps searching: markersFound false.
     * - 0 of 4: markersInView 0 (a count of all markers detected, 1, fails).
     */
    @Test
    fun `a marker not of the sheet keeps searching and counts 0 of 4`() {
        detectorSees(17)

        analyzer.analyze(mockImageProxy())
        analyzer.analyze(mockImageProxy())

        assertFalse(analyzer.markersFound.value, "setup confirmed with only marker #17 in view")
        assertEquals(0, analyzer.markersInView.value)
    }

    /*
     * Never four together.
     * Given #0 and #1 in one picture, then #2 and #3 in the next, When both are analysed,
     * Then the walkthrough keeps searching: the tracking needs the four in one picture.
     * Clauses:
     * - two pictures, two ids each, the four ids over both: detectorSees(0, 1) then detectorSees(2, 3).
     * - keeps searching: markersFound false (a union of ids over pictures reaches 4 and fails).
     * - the count is the last picture's: markersInView 2, not 4.
     */
    @Test
    fun `the four markers spread over two pictures keep searching`() {
        detectorSees(0, 1)
        analyzer.analyze(mockImageProxy())

        detectorSees(2, 3)
        analyzer.analyze(mockImageProxy())

        assertFalse(analyzer.markersFound.value, "setup confirmed though no picture held the four markers")
        assertEquals(2, analyzer.markersInView.value)
    }

    /*
     * Count follows the camera.
     * Given three markers in view, then none, When the pictures are analysed,
     * Then the line goes from "3 of 4" to "0 of 4".
     * Clauses:
     * - three in view: detectorSees(0, 1, 2), one picture; count 3 read after it.
     * - then none: detectorSees() then one picture; count 0 (a count that keeps its
     *   highest value, or ignores empty pictures, fails).
     * - still searching meanwhile: markersFound false.
     */
    @Test
    fun `the count follows the last picture from 3 of 4 to 0 of 4`() {
        detectorSees(0, 1, 2)
        analyzer.analyze(mockImageProxy())
        assertEquals(3, analyzer.markersInView.value)

        detectorSees()
        analyzer.analyze(mockImageProxy())
        assertEquals(0, analyzer.markersInView.value)
        assertFalse(analyzer.markersFound.value)
    }

    /*
     * Confirmed stays confirmed (kept).
     * Given the four markers seen once, When later pictures hold none,
     * Then "Markers detected!" stays, as today.
     * Clauses:
     * - the four seen once: detectorSees(0, 1, 2, 3), one picture, confirmed.
     * - later pictures hold none: detectorSees(), two pictures.
     * - stays: markersFound still true (a flag that follows the last picture fails).
     */
    @Test
    fun `the setup confirmed by the four markers stays confirmed when they leave the view`() {
        detectorSees(0, 1, 2, 3)
        analyzer.analyze(mockImageProxy())
        assertTrue(analyzer.markersFound.value)

        detectorSees()
        analyzer.analyze(mockImageProxy())
        analyzer.analyze(mockImageProxy())

        assertTrue(analyzer.markersFound.value, "confirmation lost once the markers left the view")
    }
}
