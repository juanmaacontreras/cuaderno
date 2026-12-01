package cuaderno.core

/**
 * What a loop drawn with the lasso takes (phase 3, approved 2026-11-19). A stroke is taken
 * when most of its samples are inside the loop, so a loop that grazes a word neither takes
 * it nor leaves it half taken. The loop closes by itself from its last point to its first.
 */
/** What the lasso took on a page: strokes and pictures, by their indices there. */
data class Selection(val strokes: List<Int>, val pictures: List<Int> = emptyList()) {
    val isEmpty: Boolean get() = strokes.isEmpty() && pictures.isEmpty()
}

object Lasso {
    /** Of the samples, the share that must be inside. */
    const val MOST = 0.5f

    /**
     * The indices of [strokes] the loop takes, in their order. [loop] is x, y pairs in the
     * same points as the strokes; fewer than three points take nothing.
     */
    fun select(strokes: List<Stroke>, loop: FloatArray): List<Int> {
        if (loop.size < 6) return emptyList()
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (k in loop.indices step 2) {
            l = minOf(l, loop[k]); r = maxOf(r, loop[k]); t = minOf(t, loop[k + 1]); b = maxOf(b, loop[k + 1])
        }
        return strokes.indices.filter { n ->
            val s = strokes[n]
            val box = s.bounds
            // Wholly outside the loop's box: no sample can be in.
            if (box[2] < l || box[0] > r || box[3] < t || box[1] > b) return@filter false
            var inside = 0
            for (i in 0 until s.size) if (contains(loop, s.x(i), s.y(i))) inside++
            inside > s.size * MOST
        }
    }

    /** The indices of [pictures] whose middle is inside the loop. */
    fun selectPictures(pictures: List<Picture>, loop: FloatArray): List<Int> {
        if (loop.size < 6) return emptyList()
        return pictures.indices.filter { contains(loop, pictures[it].x + pictures[it].width / 2, pictures[it].y + pictures[it].height / 2) }
    }

    /** The loop of the rectangle from [x0], [y0] to [x1], [y1], for [select] and [selectPictures]. */
    fun rectangle(x0: Float, y0: Float, x1: Float, y1: Float): FloatArray =
        floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1)

    /**
     * The indices of [strokes] that touch the rectangle [l], [t], [r], [b] at all, counting
     * their width: one sample or one piece of line crossing it is enough (2026-12-01).
     */
    fun touching(strokes: List<Stroke>, l: Float, t: Float, r: Float, b: Float): List<Int> =
        strokes.indices.filter { n ->
            val s = strokes[n]
            val h = s.width / 2
            val box = s.bounds
            val left = l - h; val top = t - h; val right = r + h; val bottom = b + h
            if (box[2] < left || box[0] > right || box[3] < top || box[1] > bottom) return@filter false
            if (s.size == 1) return@filter true
            (1 until s.size).any { i -> crosses(s.x(i - 1), s.y(i - 1), s.x(i), s.y(i), left, top, right, bottom) }
        }

    /** The indices of [pictures] that overlap the rectangle at all. */
    fun touchingPictures(pictures: List<Picture>, l: Float, t: Float, r: Float, b: Float): List<Int> =
        pictures.indices.filter { val p = pictures[it]; p.x <= r && p.x + p.width >= l && p.y <= b && p.y + p.height >= t }

    /** Whether the segment from [ax], [ay] to [bx], [by] has any point in the rectangle (Liang–Barsky clipping). */
    private fun crosses(ax: Float, ay: Float, bx: Float, by: Float, l: Float, t: Float, r: Float, b: Float): Boolean {
        var lo = 0f; var hi = 1f
        val dx = bx - ax; val dy = by - ay
        for ((p, q) in listOf(-dx to ax - l, dx to r - ax, -dy to ay - t, dy to b - ay)) {
            if (p == 0f) { if (q < 0f) return false; continue }
            val k = q / p
            if (p < 0f) { if (k > hi) return false; if (k > lo) lo = k } else { if (k < lo) return false; if (k < hi) hi = k }
        }
        return lo <= hi
    }

    /** Whether a point is inside the closed loop (even-odd rule, so a loop drawn twice round still works). */
    fun contains(loop: FloatArray, x: Float, y: Float): Boolean {
        var inside = false
        val n = loop.size / 2
        var j = n - 1
        for (i in 0 until n) {
            val xi = loop[2 * i]; val yi = loop[2 * i + 1]
            val xj = loop[2 * j]; val yj = loop[2 * j + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** left, top, right, bottom around [strokes] (counting their width) and [pictures], in their points. */
    fun bounds(strokes: List<Stroke>, pictures: List<Picture> = emptyList()): FloatArray {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (s in strokes) {
            val box = s.bounds
            val half = s.width / 2
            l = minOf(l, box[0] - half); t = minOf(t, box[1] - half)
            r = maxOf(r, box[2] + half); b = maxOf(b, box[3] + half)
        }
        for (p in pictures) {
            l = minOf(l, p.x); t = minOf(t, p.y); r = maxOf(r, p.x + p.width); b = maxOf(b, p.y + p.height)
        }
        return floatArrayOf(l, t, r, b)
    }
}
