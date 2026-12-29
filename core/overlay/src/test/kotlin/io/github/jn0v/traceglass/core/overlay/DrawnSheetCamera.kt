package io.github.jn0v.traceglass.core.overlay

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * (A copy of core/cv's test camera: test sources are not shared between modules.)
 *
 * A pinhole camera (1280 x 720, focal length 1000 px) looking at an A4 sheet in
 * landscape (297 x 210 mm) on a desk, with hand-drawn marks 5 mm in from its
 * corners (about 2.2 px a mm at the default distance). The camera looks at the sheet's centre from [distMm], leaning by
 * [tiltDeg] about the sheet's horizontal edge and [yawDeg] about its vertical
 * edge, turned by [rollDeg] about its own axis; [shiftXMm], [shiftYMm] slide the
 * sheet on the desk.
 */
class DrawnSheetCamera(
    val distMm: Double = 450.0,
    val tiltDeg: Double = 0.0,
    val yawDeg: Double = 0.0,
    val rollDeg: Double = 0.0,
    val shiftXMm: Double = 0.0,
    val shiftYMm: Double = 0.0,
    val f: Double = 1000.0
) {
    val width = 1280
    val height = 720

    /** A shape in sheet millimetres. */
    fun interface Shape {
        fun contains(x: Double, y: Double): Boolean
    }

    class Mark(val shape: Shape, val centreX: Double, val centreY: Double)

    /** Sheet millimetres to frame pixels. */
    fun project(xMm: Double, yMm: Double): Pair<Double, Double> {
        val x0 = xMm + shiftXMm - SHEET_W / 2
        val y0 = yMm + shiftYMm - SHEET_H / 2
        val r = Math.toRadians(rollDeg)
        val x = x0 * cos(r) - y0 * sin(r)
        val y = x0 * sin(r) + y0 * cos(r)
        val t = Math.toRadians(tiltDeg)
        val w = Math.toRadians(yawDeg)
        val y1 = y * cos(t)
        val z1 = y * sin(t)
        val x2 = x * cos(w) + z1 * sin(w)
        val z2 = -x * sin(w) + z1 * cos(w) + distMm
        return Pair(f * x2 / z2 + width / 2, f * y1 / z2 + height / 2)
    }

    /** True when the whole sheet, and some desk around it, is in the frame: the four marks in view. */
    fun sheetInView(marginPx: Double = 20.0): Boolean =
        listOf(0.0 to 0.0, SHEET_W to 0.0, SHEET_W to SHEET_H, 0.0 to SHEET_H).all { (x, y) ->
            val (u, v) = project(x, y)
            u >= marginPx && v >= marginPx && u <= width - marginPx && v <= height - marginPx
        }

    /** The luma plane: desk, sheet, the [marks] in ink, and [covered] (a hand) in pale skin. */
    fun render(
        marks: List<Mark>,
        desk: Int = 0x50,
        covered: Shape? = null
    ): ByteArray {
        // Frame pixel -> sheet mm: the inverse of the plane's homography.
        val src = listOf(0.0 to 0.0, SHEET_W to 0.0, SHEET_W to SHEET_H, 0.0 to SHEET_H)
        val h = homography(src, src.map { (x, y) -> project(x, y) })
        val inv = invert(h)
        val px = ByteArray(width * height)
        for (v in 0 until height) for (u in 0 until width) {
            val uc = u + 0.5
            val vc = v + 0.5
            val wq = inv[6] * uc + inv[7] * vc + inv[8]
            val x = (inv[0] * uc + inv[1] * vc + inv[2]) / wq
            val y = (inv[3] * uc + inv[4] * vc + inv[5]) / wq
            val value = when {
                covered != null && covered.contains(x, y) -> 0xB4
                x < 0 || y < 0 || x > SHEET_W || y > SHEET_H -> desk
                marks.any { it.shape.contains(x, y) } -> INK
                else -> PAPER
            }
            px[v * width + u] = value.toByte()
        }
        return px
    }

    companion object {
        const val SHEET_W = 297.0
        const val SHEET_H = 210.0
        const val INK = 0x28
        const val PAPER = 0xF0

        /**
         * Four distinct shapes [size] mm across (square, disc, triangle, diamond),
         * 5 mm in from the corners: 20 mm keeps them above the detector's smallest
         * blob with the camera far enough to see the leaning sheet whole.
         */
        fun marks(size: Double = 20.0): List<Mark> {
            val r = size / 2
            val right = SHEET_W - 5
            val bottom = SHEET_H - 5
            return listOf(
                Mark({ x, y -> x in 5.0..5 + size && y in 5.0..5 + size }, 5 + r, 5 + r),
                Mark({ x, y -> hypot(x - (right - r), y - (5 + r)) <= r }, right - r, 5 + r),
                // Right triangle, its right angle at the paper's bottom-right corner.
                Mark(
                    { x, y -> x <= right && y <= bottom && (right - x) + (bottom - y) <= size },
                    right - size / 3, bottom - size / 3
                ),
                Mark({ x, y -> abs(x - (5 + r)) + abs(y - (bottom - r)) <= r }, 5 + r, bottom - r)
            )
        }

        /** Four marks longer than tall: 30 x 10 mm bars and ellipses, 5 mm in from the corners. */
        fun longMarks(): List<Mark> {
            fun bar(x0: Double, y0: Double) = Mark({ x, y -> x in x0..x0 + 30 && y in y0..y0 + 10 }, x0 + 15, y0 + 5)
            fun ellipse(cx: Double, cy: Double) = Mark({ x, y ->
                val ex = (x - cx) / 15
                val ey = (y - cy) / 5
                ex * ex + ey * ey <= 1
            }, cx, cy)
            return listOf(bar(5.0, 5.0), ellipse(SHEET_W - 20, 10.0), bar(SHEET_W - 35, SHEET_H - 15), ellipse(20.0, SHEET_H - 10))
        }

        /** A 12 mm dot drawn on the sheet about 30 mm in from the bottom-right mark. */
        fun dot(): Mark = Mark({ x, y -> hypot(x - 260.0, y - 175.0) <= 6.0 }, 260.0, 175.0)

        /** A hand over the bottom-right mark, reaching past the sheet's edge. */
        val hand = Shape { x, y -> x > 270.0 && y > 184.0 }

        private fun homography(src: List<Pair<Double, Double>>, dst: List<Pair<Double, Double>>): DoubleArray {
            // 8 x 8 linear system, h[8] = 1.
            val a = Array(8) { DoubleArray(9) }
            for (i in 0 until 4) {
                val (x, y) = src[i]
                val (u, v) = dst[i]
                a[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
                a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
            }
            for (c in 0 until 8) {
                val p = (c until 8).maxBy { abs(a[it][c]) }
                val t = a[c]; a[c] = a[p]; a[p] = t
                for (r in 0 until 8) if (r != c) {
                    val k = a[r][c] / a[c][c]
                    for (j in c..8) a[r][j] -= k * a[c][j]
                }
            }
            return DoubleArray(9) { if (it == 8) 1.0 else a[it][8] / a[it][it] }
        }

        private fun invert(m: DoubleArray): DoubleArray {
            val (a, b, c) = Triple(m[0], m[1], m[2])
            val (d, e, f) = Triple(m[3], m[4], m[5])
            val (g, h, i) = Triple(m[6], m[7], m[8])
            return doubleArrayOf(
                e * i - f * h, c * h - b * i, b * f - c * e,
                f * g - d * i, a * i - c * g, c * d - a * f,
                d * h - e * g, b * g - a * h, a * e - b * d
            )
        }
    }
}
