package cuaderno.core

/**
 * How much of a page a picture for Claude needs (phase 6): from the top down to the last thing
 * written, so a half-empty page costs half. Each image Claude reads costs by its size, so blank
 * paper is paid for and tells nothing; the picture says the rest is blank, so a short picture is
 * never taken for one cut short.
 */
object Reading {
    /** Below the last ink or picture, in points: room for the descenders and a little paper. */
    const val MARGIN = 36f
    /** Never shorter than this, in points: a blank page is still a recognisable strip. */
    const val LEAST = 120f

    /** Where the picture of [page] can end, in points from its top; its height when nothing is left out. */
    fun bottom(page: Page): Float {
        // A PDF's page is printed all the way down: never cut it.
        if (page.pdf != null) return page.height
        var b = 0f
        for (s in page.strokes) b = maxOf(b, s.bounds[3] + s.width)
        for (p in page.pictures) b = maxOf(b, p.y + p.height)
        return (b + MARGIN).coerceIn(LEAST.coerceAtMost(page.height), page.height)
    }

    fun cut(page: Page) = bottom(page) < page.height

    /** How many of the last strokes make "what he wrote last". */
    const val RECENT = 12

    /**
     * Where "lo último" starts (the connector's `zona: ultimo`), in points from the top: a
     * band across the whole width from above the page's last [RECENT] strokes (in the order
     * they were written) down to [bottom], so "¿cómo hice este paso?" costs a strip, not a page.
     * 0 when there is nothing written, or when the band would be most of the page anyway.
     */
    fun recent(page: Page): Float {
        if (page.pdf != null || page.strokes.isEmpty()) return 0f
        val top = page.strokes.takeLast(RECENT).minOf { it.bounds[1] - it.width } - 2 * MARGIN
        return if (top < page.height * 0.25f) 0f else top
    }
}
