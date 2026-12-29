package io.github.jn0v.traceglass.core.cv

/**
 * One frame's markers.
 *
 * [squareMarkers]: each marker's four corners are a square of one printed size
 * with its sides along the sheet's edges (the printed ArUco markers), so their
 * sides tell how the sheet leans. False for marks of any shape (hand-drawn), whose
 * corners are only their extreme points: then only the markers' places do.
 *
 * [JvmOverloads]: the native detector (marker_detector_jni.cpp) builds its results
 * through the constructor `(List, long, int, int)`; a Kotlin default alone gives
 * the JVM no such constructor, and the native library would fail to load.
 */
data class MarkerResult @JvmOverloads constructor(
    val markers: List<DetectedMarker>,
    val detectionTimeMs: Long,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val squareMarkers: Boolean = true
) {
    val isTracking: Boolean get() = markers.isNotEmpty()
    val markerCount: Int get() = markers.size
}
