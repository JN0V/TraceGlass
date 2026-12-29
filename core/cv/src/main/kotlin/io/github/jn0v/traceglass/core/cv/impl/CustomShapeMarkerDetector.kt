package io.github.jn0v.traceglass.core.cv.impl

import io.github.jn0v.traceglass.core.cv.DetectedMarker
import io.github.jn0v.traceglass.core.cv.MarkerDetector
import io.github.jn0v.traceglass.core.cv.MarkerResult
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Experimental detector for four hand-drawn corner shapes: solid dark marks on
 * white paper, one per corner.
 *
 * The luma plane is reduced to at most [WORKING_SIZE] pixels on its long side.
 * A pixel is ink when it is much darker than the brightest pixel around it (the
 * paper next to it), so a desk paler or darker than the sheet is never taken for
 * ink. The ink is cut into connected blobs; blobs that look like a solid mark
 * (size, fill, not touching the frame edge) are candidates.
 *
 * The marks frame the traced area, so they are the outermost candidates: the
 * corners of the candidates' convex hull. Anything inside them (a drawing, a dark
 * object on the sheet) is ignored. Markers are reported only when the hull has
 * four corners, one in each corner of the frame's quadrilateral: ids 0..3 =
 * top-left, top-right, bottom-right, bottom-left, the convention of the ArUco
 * markers. `corners` of each marker are the blob's outermost points towards
 * top-left, top-right, bottom-right, bottom-left; they are no square's sides, so
 * results say [MarkerResult.squareMarkers] false and the overlay uses each mark's
 * centre as its place.
 *
 * Once four marks are locked, a frame where a single mark jumps away while the
 * other three stay (a hand over a mark, a drawn dot taking its place in the hull)
 * reports only the three that stayed; the overlay keeps the fourth where it was
 * until the mark is seen again. A blob already seen inside the four (the drawn
 * dot) is refused for as long as it stands in; any other new place is taken once
 * the four marks have stayed still for [STILL_FRAMES] frames (the phone put back
 * at another lean, a mark drawn again elsewhere). The detector is therefore
 * stateful: one instance follows one camera stream.
 */
class CustomShapeMarkerDetector : MarkerDetector {

    /** The last four marks taken as the corners, in output frame coordinates. */
    private class Lock(
        val frameWidth: Int,
        val frameHeight: Int,
        val xs: FloatArray,
        val ys: FloatArray,
        /** The candidates seen inside the four, moved with them while one is held. */
        val inner: List<Spot>
    )

    /** A blob's centre in output frame coordinates. */
    private class Spot(val x: Float, val y: Float)

    private var lock: Lock? = null

    /**
     * The held mark's id, the last four seen, how many frames they stayed still,
     * and whether the stand-in is a blob seen inside the four before.
     */
    private class Pending(
        val hidden: Int,
        val xs: FloatArray,
        val ys: FloatArray,
        val stillFrames: Int,
        val standIn: Boolean
    )

    private var pending: Pending? = null

    /** Frames since the last one with four marks. */
    private var framesSinceTrack = 0

    @Synchronized
    override fun detect(
        frameBuffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        rotation: Int
    ): MarkerResult {
        val start = System.nanoTime()
        val quarterTurn = rotation == 90 || rotation == 270
        val frameW = if (quarterTurn) height else width
        val frameH = if (quarterTurn) width else height
        val markers = try {
            val four = findMarkers(frameBuffer, width, height, rowStride, rotation)
            if (four == null) {
                framesSinceTrack++
                emptyList()
            } else {
                track(four, frameW, frameH).also { framesSinceTrack = 0 }
            }
        } catch (_: IndexOutOfBoundsException) {
            emptyList()
        }
        return MarkerResult(
            markers = markers,
            detectionTimeMs = (System.nanoTime() - start) / 1_000_000L,
            frameWidth = frameW,
            frameHeight = frameH,
            squareMarkers = false
        )
    }

    /** The four marks of this frame, ids 0..3, and the other candidates. */
    private class Found(val markers: List<DetectedMarker>, val others: List<Spot>)

    private fun findMarkers(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        rotation: Int
    ): Found? {
        if (width <= 0 || height <= 0 || rowStride < width) return null
        if (buffer.capacity().toLong() < (height - 1).toLong() * rowStride + width) return null

        val quarterTurn = rotation == 90 || rotation == 270
        val frameW = if (quarterTurn) height else width
        val frameH = if (quarterTurn) width else height
        val scale = maxOf(1, (maxOf(frameW, frameH) + WORKING_SIZE - 1) / WORKING_SIZE)
        val w = frameW / scale
        val h = frameH / scale
        if (w < MIN_WORKING_SIDE || h < MIN_WORKING_SIDE) return null

        val gray = sample(buffer, width, height, rowStride, rotation, scale, w, h)
        val ink = inkMask(gray, w, h)
        val candidates = findBlobs(ink, w, h)
        val corners = assignCorners(candidates) ?: return null

        fun toFrame(x: Float, y: Float) = (x + 0.5f) * scale to (y + 0.5f) * scale
        val markers = corners.mapIndexed { id, blob ->
            val (cx, cy) = toFrame(blob.cx, blob.cy)
            DetectedMarker(
                id = id,
                centerX = cx,
                centerY = cy,
                corners = blob.outline.map { (x, y) -> toFrame(x.toFloat(), y.toFloat()) },
                confidence = 1f
            )
        }
        val others = (candidates - corners.toSet()).map { blob ->
            val (x, y) = toFrame(blob.cx, blob.cy)
            Spot(x, y)
        }
        return Found(markers, others)
    }

    /**
     * Holds the four corners against a mark that jumps alone between frames.
     *
     * Each mark's move since the lock is compared with the median move of the
     * four (the camera's or the sheet's own move). When exactly one of them is
     * off by more than [TRACK_TOLERANCE] of the quadrilateral's mean side, that
     * mark may be another blob standing in for a hidden one: the three others are
     * reported and the hidden one's locked place follows them.
     *
     * The hold ends, and the frame's four are taken, when:
     * - the locked place is itself still seen as an inner blob: the lock was the
     *   inner blob and the new outer one is the true mark;
     * - the stand-in is not a blob seen inside the four before, and the four
     *   have stayed still for [STILL_FRAMES] frames: four still marks with
     *   nothing hidden (the phone put back at another lean and turn, which no
     *   move of the sheet explains, or a mark drawn again elsewhere).
     * A stand-in that was seen inside the four (a drawn dot under a hand's
     * mark: when the hold starts, the four were seen a moment ago, the three
     * others have not moved, one fewer blob is seen inside and the stand-in sits
     * where one of them was) is held for as long as it stands in.
     *
     * When two or more are off, the sheet or camera moved too much to compare:
     * the frame's four are taken as they are.
     */
    private fun track(found: Found, frameW: Int, frameH: Int): List<DetectedMarker> {
        val markers = found.markers
        val xs = FloatArray(4) { markers[it].centerX }
        val ys = FloatArray(4) { markers[it].centerY }
        val prev = lock?.takeIf { it.frameWidth == frameW && it.frameHeight == frameH }
        fun takeAll(): List<DetectedMarker> {
            lock = Lock(frameW, frameH, xs, ys, found.others)
            pending = null
            return markers
        }
        if (prev == null) return takeAll()

        val dx = FloatArray(4) { xs[it] - prev.xs[it] }
        val dy = FloatArray(4) { ys[it] - prev.ys[it] }
        val mx = median(dx)
        val my = median(dy)
        val side = meanSide(prev.xs, prev.ys)
        val tolerance = TRACK_TOLERANCE * side
        val off = (0 until 4).filter { id ->
            val ex = dx[id] - mx
            val ey = dy[id] - my
            ex * ex + ey * ey > tolerance * tolerance
        }
        if (off.size != 1) return takeAll()

        val hidden = off.single()
        val lockedStillSeenInside = found.others.any { near(it.x, it.y, prev.xs[hidden], prev.ys[hidden], tolerance) }
        if (lockedStillSeenInside) return takeAll()

        // Move the hidden mark's locked place, and the inner blobs, with the three that stayed.
        val kept = (0 until 4).filter { it != hidden }
        val nextXs = xs.copyOf()
        val nextYs = ys.copyOf()
        val moved = moveWith(prev, kept, xs, ys, prev.xs[hidden], prev.ys[hidden])
        nextXs[hidden] = moved?.first ?: (prev.xs[hidden] + mx)
        nextYs[hidden] = moved?.second ?: (prev.ys[hidden] + my)
        val inner = prev.inner.map { spot ->
            val (ix, iy) = moveWith(prev, kept, xs, ys, spot.x, spot.y) ?: Pair(spot.x + mx, spot.y + my)
            Spot(ix, iy)
        }

        // Whether the stand-in is an inner blob gone to the hull is decided when the
        // hold starts, and kept: a hand comes over a sheet seen a moment ago, the
        // three others in place within [HAND_STILL] of the mean side; one fewer blob
        // is seen inside, and the stand-in sits where one of them was. A put-back
        // moves the three, or comes after frames with no four marks.
        val last = pending?.takeIf { it.hidden == hidden }
        val standIn = last?.standIn ?: run {
            val innerMatch = INNER_MATCH * side
            val stillHand = HAND_STILL * side
            framesSinceTrack <= MAX_GAP_FRAMES &&
                found.others.size < prev.inner.size &&
                kept.all { near(xs[it], ys[it], prev.xs[it], prev.ys[it], stillHand) } &&
                inner.any { near(it.x, it.y, xs[hidden], ys[hidden], innerMatch) }
        }
        val still = last != null && (0 until 4).all { id ->
            near(xs[id], ys[id], last.xs[id], last.ys[id], STILL_TOLERANCE * side)
        }
        val stillFrames = if (still) last!!.stillFrames + 1 else 0
        if (!standIn && stillFrames >= STILL_FRAMES) return takeAll()
        pending = Pending(hidden, xs, ys, stillFrames, standIn)

        lock = Lock(frameW, frameH, nextXs, nextYs, inner)
        return markers.filter { it.id != hidden }
    }

    private fun near(ax: Float, ay: Float, bx: Float, by: Float, distance: Float): Boolean {
        val ex = ax - bx
        val ey = ay - by
        return ex * ex + ey * ey <= distance * distance
    }

    /** Where the locked point (x, y) goes under the affine map taking the three [kept] marks from [prev] to now. */
    private fun moveWith(
        prev: Lock,
        kept: List<Int>,
        xs: FloatArray,
        ys: FloatArray,
        x: Float,
        y: Float
    ): Pair<Float, Float>? {
        val (a, b, c) = kept
        // Express (x, y) in the frame of prev[a], prev[b], prev[c], then rebuild it now.
        val ux = prev.xs[b] - prev.xs[a]; val uy = prev.ys[b] - prev.ys[a]
        val vx = prev.xs[c] - prev.xs[a]; val vy = prev.ys[c] - prev.ys[a]
        val det = ux * vy - uy * vx
        if (abs(det) < 1e-3f) return null
        val px = x - prev.xs[a]; val py = y - prev.ys[a]
        val s = (px * vy - py * vx) / det
        val t = (ux * py - uy * px) / det
        return Pair(
            xs[a] + s * (xs[b] - xs[a]) + t * (xs[c] - xs[a]),
            ys[a] + s * (ys[b] - ys[a]) + t * (ys[c] - ys[a])
        )
    }

    private fun median(values: FloatArray): Float {
        val sorted = values.sorted()
        return (sorted[1] + sorted[2]) / 2f
    }

    private fun meanSide(xs: FloatArray, ys: FloatArray): Float {
        var sum = 0f
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val ex = xs[j] - xs[i]
            val ey = ys[j] - ys[i]
            sum += sqrt(ex * ex + ey * ey)
        }
        return sum / 4f
    }

    /** Box-samples the rotated frame down to w x h luma values. */
    private fun sample(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        rotation: Int,
        scale: Int,
        w: Int,
        h: Int
    ): IntArray {
        val out = IntArray(w * h)
        val frameW = if (rotation == 90 || rotation == 270) height else width
        val frameH = if (rotation == 90 || rotation == 270) width else height
        val step = maxOf(1, scale / 2)
        for (oy in 0 until h) {
            for (ox in 0 until w) {
                var sum = 0
                var n = 0
                var dy = 0
                while (dy < scale) {
                    var dx = 0
                    while (dx < scale) {
                        val fx = ox * scale + dx
                        val fy = oy * scale + dy
                        // Frame (rotated) coordinates back to source pixels.
                        val sx: Int
                        val sy: Int
                        when (rotation) {
                            90 -> { sx = fy; sy = frameW - 1 - fx }
                            180 -> { sx = frameW - 1 - fx; sy = frameH - 1 - fy }
                            270 -> { sx = frameH - 1 - fy; sy = fx }
                            else -> { sx = fx; sy = fy }
                        }
                        sum += buffer.get(sy * rowStride + sx).toInt() and 0xFF
                        n++
                        dx += step
                    }
                    dy += step
                }
                out[oy * w + ox] = sum / n
            }
        }
        return out
    }

    /**
     * Ink pixels: at most [INK_RATIO] of the brightest pixel within about
     * [PAPER_REACH] working pixels, and at least [MIN_CONTRAST] below it. The
     * reach is wider than half the largest accepted mark, so the paper around a
     * mark is always within it; a desk a little darker than the paper is not ink.
     */
    private fun inkMask(gray: IntArray, w: Int, h: Int): BooleanArray {
        val bw = (w + BLOCK - 1) / BLOCK
        val bh = (h + BLOCK - 1) / BLOCK
        val blockMax = IntArray(bw * bh)
        for (y in 0 until h) {
            val row = (y / BLOCK) * bw
            for (x in 0 until w) {
                val v = gray[y * w + x]
                val b = row + x / BLOCK
                if (v > blockMax[b]) blockMax[b] = v
            }
        }
        val reach = (PAPER_REACH + BLOCK - 1) / BLOCK
        val across = IntArray(bw * bh)
        for (by in 0 until bh) for (bx in 0 until bw) {
            var m = 0
            for (k in maxOf(0, bx - reach)..minOf(bw - 1, bx + reach)) m = maxOf(m, blockMax[by * bw + k])
            across[by * bw + bx] = m
        }
        val paper = IntArray(bw * bh)
        for (by in 0 until bh) for (bx in 0 until bw) {
            var m = 0
            for (k in maxOf(0, by - reach)..minOf(bh - 1, by + reach)) m = maxOf(m, across[k * bw + bx])
            paper[by * bw + bx] = m
        }

        val ink = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = (y / BLOCK) * bw
            for (x in 0 until w) {
                val v = gray[y * w + x]
                val p = paper[row + x / BLOCK]
                ink[y * w + x] = p - v >= MIN_CONTRAST && v <= p * INK_RATIO
            }
        }
        return ink
    }

    private class Blob(
        val area: Int,
        val sumX: Float,
        val sumY: Float,
        /** Outermost pixel towards top-left, top-right, bottom-right, bottom-left. */
        val outline: List<Pair<Int, Int>>
    ) {
        val cx: Float get() = sumX / area
        val cy: Float get() = sumY / area
    }

    /** 4-connected blobs of ink that look like a solid hand-drawn mark. */
    private fun findBlobs(ink: BooleanArray, w: Int, h: Int): List<Blob> {
        val visited = BooleanArray(w * h)
        val stack = IntArray(w * h)
        val frameArea = w * h
        val blobs = ArrayList<Blob>()

        for (seed in 0 until w * h) {
            if (visited[seed] || !ink[seed]) continue

            var sp = 0
            stack[sp++] = seed
            visited[seed] = true
            var area = 0
            var sumX = 0f
            var sumY = 0f
            var minX = w; var maxX = -1; var minY = h; var maxY = -1
            // Extremes along x+y (min = TL, max = BR) and x-y (max = TR, min = BL).
            var tl = seed; var br = seed; var tr = seed; var bl = seed
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w
                val y = p / w
                area++
                sumX += x
                sumY += y
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                if (x + y < tl % w + tl / w) tl = p
                if (x + y > br % w + br / w) br = p
                if (x - y > tr % w - tr / w) tr = p
                if (x - y < bl % w - bl / w) bl = p
                if (x > 0 && !visited[p - 1] && ink[p - 1]) { visited[p - 1] = true; stack[sp++] = p - 1 }
                if (x < w - 1 && !visited[p + 1] && ink[p + 1]) { visited[p + 1] = true; stack[sp++] = p + 1 }
                if (y > 0 && !visited[p - w] && ink[p - w]) { visited[p - w] = true; stack[sp++] = p - w }
                if (y < h - 1 && !visited[p + w] && ink[p + w]) { visited[p + w] = true; stack[sp++] = p + w }
            }

            val boxW = maxX - minX + 1
            val boxH = maxY - minY + 1
            val touchesEdge = minX == 0 || minY == 0 || maxX == w - 1 || maxY == h - 1
            val solid = area.toFloat() / (boxW * boxH) >= MIN_FILL
            val ratio = boxW.toFloat() / boxH
            if (touchesEdge || !solid) continue
            if (area < frameArea * MIN_AREA_FRACTION || area > frameArea * MAX_AREA_FRACTION) continue
            if (ratio < 1f / MAX_ASPECT || ratio > MAX_ASPECT) continue

            blobs += Blob(
                area, sumX, sumY,
                listOf(tl, tr, br, bl).map { it % w to it / w }
            )
        }
        return blobs
    }

    /**
     * Picks the four marks and orders them TL, TR, BR, BL: the corners of the
     * candidates' convex hull, so that anything drawn or lying inside the four is
     * ignored. A hull corner well under half the size of the fourth largest one
     * (a small speck beside the sheet) is dropped; a larger fifth corner makes the
     * choice ambiguous. Null unless the four differ in size by less than
     * [MAX_AREA_SPREAD] times and sit in four different corners of their
     * quadrilateral.
     */
    private fun assignCorners(candidates: List<Blob>): List<Blob>? {
        var pool = candidates
        var hull: List<Blob>
        while (true) {
            if (pool.size < 4) return null
            hull = convexHull(pool)
            if (hull.size <= 4) break
            val bySize = hull.sortedByDescending { it.area }
            val smallest = bySize.last()
            if (smallest.area * 2 > bySize[3].area) return null
            pool = pool - smallest
        }
        if (hull.size != 4) return null

        val four = hull.sortedByDescending { it.area }
        // Marks drawn by hand differ in size, but not by an order of magnitude.
        if (four.last().area * MAX_AREA_SPREAD < four.first().area) return null

        val tl = four.minBy { it.cx + it.cy }
        val br = four.maxBy { it.cx + it.cy }
        val tr = four.maxBy { it.cx - it.cy }
        val bl = four.minBy { it.cx - it.cy }
        val ordered = listOf(tl, tr, br, bl)
        if (ordered.toSet().size != 4) return null
        return ordered
    }

    /** Corners of the convex hull of the blobs' centres (monotone chain, collinear points left out). */
    private fun convexHull(blobs: List<Blob>): List<Blob> {
        val pts = blobs.sortedWith(compareBy<Blob>({ it.cx }, { it.cy }))
        fun cross(o: Blob, a: Blob, b: Blob) =
            (a.cx - o.cx) * (b.cy - o.cy) - (a.cy - o.cy) * (b.cx - o.cx)
        val lower = ArrayList<Blob>()
        for (p in pts) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), p) <= 0f) lower.removeAt(lower.size - 1)
            lower += p
        }
        val upper = ArrayList<Blob>()
        for (p in pts.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), p) <= 0f) upper.removeAt(upper.size - 1)
            upper += p
        }
        return lower.dropLast(1) + upper.dropLast(1)
    }

    companion object {
        private const val WORKING_SIZE = 320
        private const val MIN_WORKING_SIDE = 16
        private const val MIN_CONTRAST = 60
        private const val INK_RATIO = 0.6f
        private const val BLOCK = 8
        private const val PAPER_REACH = 40
        private const val MIN_AREA_FRACTION = 0.0004f
        private const val MAX_AREA_FRACTION = 0.05f
        private const val MIN_FILL = 0.3f
        private const val MAX_ASPECT = 4f
        private const val MAX_AREA_SPREAD = 12
        private const val TRACK_TOLERANCE = 0.1f
        /** A stand-in this close to a blob seen inside the four, times the mean side, is that blob. */
        private const val INNER_MATCH = 0.04f
        /** The most a still mark moves between two frames, times the mean side. */
        private const val STILL_TOLERANCE = 0.015f
        /** The most the three others move when a hand comes over a mark, times the mean side. */
        private const val HAND_STILL = 0.02f
        /** Frames with no four marks after which a stand-in is no longer taken for an inner blob. */
        private const val MAX_GAP_FRAMES = 5
        /** Frames the four stay still before a lone jumped mark is taken: about a second. */
        private const val STILL_FRAMES = 20
    }
}
