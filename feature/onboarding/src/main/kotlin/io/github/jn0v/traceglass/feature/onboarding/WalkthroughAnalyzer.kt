package io.github.jn0v.traceglass.feature.onboarding

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import io.github.jn0v.traceglass.core.cv.MarkerDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class WalkthroughAnalyzer(
    private val markerDetector: MarkerDetector
) : ImageAnalysis.Analyzer {

    private val _markersFound = MutableStateFlow(false)
    val markersFound: StateFlow<Boolean> = _markersFound.asStateFlow()

    private val _markersInView = MutableStateFlow(0)

    /** How many of the sheet's markers (ids 0 to 3) the last analysed picture holds. */
    val markersInView: StateFlow<Int> = _markersInView.asStateFlow()

    override fun analyze(image: ImageProxy) {
        try {
            val buffer = image.planes[0].buffer
            val result = markerDetector.detect(
                frameBuffer = buffer,
                width = image.width,
                height = image.height,
                rowStride = image.planes[0].rowStride,
                rotation = image.imageInfo.rotationDegrees
            )
            val count = result.markers.map { it.id }.filter { it in SHEET_MARKER_IDS }.toSet().size
            _markersInView.value = count
            // The tracking locks onto the sheet only with its four markers in one picture.
            if (count == SHEET_MARKER_IDS.size) {
                _markersFound.value = true
            }
        } catch (_: Exception) {
            // Ignore detection failures during walkthrough
        } finally {
            image.close()
        }
    }

    private companion object {
        /** The ids printed on the sheet, docs/aruco-markers-a4.pdf. */
        val SHEET_MARKER_IDS = setOf(0, 1, 2, 3)
    }
}
