package io.github.jn0v.traceglass.core.cv

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The constructor the native detector looks up in JNI_OnLoad
 * (marker_detector_jni.cpp: "(Ljava/util/List;JII)V") exists: without it the
 * library fails to load and no detector, ArUco or custom shapes, can be built.
 */
class MarkerResultJniTest {

    @Test
    fun `the four-argument constructor the native code calls exists`() {
        val ctor = MarkerResult::class.java.getConstructor(
            java.util.List::class.java,
            java.lang.Long.TYPE,
            Integer.TYPE,
            Integer.TYPE
        )
        val result = ctor.newInstance(emptyList<DetectedMarker>(), 3L, 640, 480)
        assertEquals(MarkerResult(emptyList(), 3L, 640, 480), result)
        assertTrue(result.squareMarkers, "the printed markers' results stay square markers")
    }
}
