package io.github.jn0v.traceglass.core.overlay

import io.github.jn0v.traceglass.core.cv.DetectedMarker
import io.github.jn0v.traceglass.core.cv.MarkerResult
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

/** Pinhole camera looking at an A4 sheet with the project's four markers (docs/generate-markers.py defaults). */
class ProbeSim(
    val f: Double = 1000.0,          // focal length, px
    val frameW: Double = 720.0,
    val frameH: Double = 1280.0,
    var distMm: Double = 350.0,      // camera to sheet centre
    var tiltDeg: Double = 0.0,       // about the sheet's horizontal axis
    var yawDeg: Double = 0.0,        // about the sheet's vertical axis
    var rollDeg: Double = 0.0,       // about the optical axis
    val paperW: Double = 210.0,
    val paperH: Double = 297.0,
    val marginMm: Double = 5.0,
    val markerMm: Double = 15.0,
    seed: Long = 42
) {
    private val rnd = Random(seed)

    fun project(xMm: Double, yMm: Double): Pair<Double, Double> {
        val x0 = xMm - paperW / 2
        val y0 = yMm - paperH / 2
        val r = Math.toRadians(rollDeg)
        val x = x0 * cos(r) - y0 * sin(r)
        val y = x0 * sin(r) + y0 * cos(r)
        val t = Math.toRadians(tiltDeg)
        val w = Math.toRadians(yawDeg)
        val y1 = y * cos(t)
        val z1 = y * sin(t)
        val x2 = x * cos(w) + z1 * sin(w)
        val z2 = -x * sin(w) + z1 * cos(w) + distMm
        return Pair(f * x2 / z2 + frameW / 2, f * y1 / z2 + frameH / 2)
    }

    /** Top-left corner (mm) of marker id: 0 top-left, 1 top-right, 2 bottom-right, 3 bottom-left. */
    private fun origin(id: Int): Pair<Double, Double> = when (id) {
        0 -> Pair(marginMm, marginMm)
        1 -> Pair(paperW - marginMm - markerMm, marginMm)
        2 -> Pair(paperW - marginMm - markerMm, paperH - marginMm - markerMm)
        else -> Pair(marginMm, paperH - marginMm - markerMm)
    }

    /** The marker as the detector reports it: corners top-left, top-right, bottom-right, bottom-left. */
    fun marker(id: Int, noisePx: Double = 0.0): DetectedMarker {
        val (ox, oy) = origin(id)
        val mm = listOf(Pair(ox, oy), Pair(ox + markerMm, oy), Pair(ox + markerMm, oy + markerMm), Pair(ox, oy + markerMm))
        val px = mm.map { (x, y) ->
            val (u, v) = project(x, y)
            Pair((u + rnd.nextGaussian() * noisePx).toFloat(), (v + rnd.nextGaussian() * noisePx).toFloat())
        }
        return DetectedMarker(id, px.map { it.first }.average().toFloat(), px.map { it.second }.average().toFloat(), px, 1f)
    }

    fun frame(ids: Collection<Int> = listOf(0, 1, 2, 3), noisePx: Double = 0.0): MarkerResult =
        MarkerResult(ids.map { marker(it, noisePx) }, 5L, frameW.toInt(), frameH.toInt())
}
