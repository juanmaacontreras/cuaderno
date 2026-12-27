package com.cuaderno.app.page

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.juanma.kit.Ui
import cuaderno.core.Mark
import cuaderno.core.Page
import cuaderno.core.Paper
import cuaderno.core.Picture
import cuaderno.core.Stroke
import cuaderno.core.Tool

/**
 * Draws pages and strokes, in page points: the caller sets the canvas up so
 * that one unit is one point. The screen, the PDF export and the tests all
 * draw through here, so what is exported is what was seen.
 *
 * Not thread-safe: each thread that draws has its own Render.
 */
class Render {
    /** Dark sheet with light ink, or a light sheet like paper. Set before drawing. */
    var dark = false

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val rule = Paint(Paint.ANTI_ALIAS_FLAG)
    /** The paper's lines, in points. Small pictures of a page thicken them, or they vanish under a pixel. */
    var ruleWidth = 0.5f
    private val fill = Paint()
    // A stroke never changes, so its path is built once and kept while the stroke is
    // around: moving the page redraws every visible stroke on every frame. By identity,
    // not content: comparing strokes sample by sample would cost more than it saves.
    private val paths = java.util.IdentityHashMap<Stroke, Path>()
    // Decoded once per image file and kept, like the paths: by the bytes' identity.
    private val images = java.util.IdentityHashMap<ByteArray, android.graphics.Bitmap?>()
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    /** Imported PDFs under the ink. Its [PdfPainter.minScale] is for a canvas that does not show its scale. */
    val pdfs = PdfPainter()
    private val place = android.graphics.RectF()

    /**
     * The whole notebook, pages one under the other, as far as [top]..[bottom] and
     * [left]..[right] (points) is visible.
     */
    fun pages(canvas: Canvas, pages: List<Page>, top: Float, bottom: Float,
              left: Float = -Float.MAX_VALUE, right: Float = Float.MAX_VALUE) {
        var y = 0f
        for (page in pages) {
            if (y + page.height >= top && y <= bottom) {
                canvas.save()
                canvas.translate(0f, y)
                page(canvas, page, top - y, bottom - y, left, right)
                canvas.restore()
            }
            y += page.height + GAP
        }
    }

    /** One page with its origin at the canvas origin. Ink is clipped to the sheet. */
    fun page(canvas: Canvas, page: Page, top: Float = 0f, bottom: Float = page.height,
             left: Float = -Float.MAX_VALUE, right: Float = Float.MAX_VALUE) {
        canvas.save()
        canvas.clipRect(0f, 0f, page.width, page.height)
        fill.color = if (dark) PAPER_DARK else PAPER_LIGHT
        rule.color = if (dark) RULE_DARK else RULE_LIGHT
        rule.strokeWidth = ruleWidth
        canvas.drawRect(0f, 0f, page.width, page.height, fill)
        // A PDF page is the paper itself; if it cannot be read, plain paper shows and the ink is still there.
        val pdf = page.pdf
        if (pdf == null || !pdfs.draw(canvas, pdf, page.width, page.height, top, bottom, left, right, dark)) paper(canvas, page)
        // Pictures on the paper, under everything written.
        for (picture in page.pictures) {
            if (picture.y + picture.height < top || picture.y > bottom) continue
            if (picture.x + picture.width < left || picture.x > right) continue
            picture(canvas, picture)
        }
        // Highlighter first, so it sits under the ink like on paper and the letters stay sharp.
        for (pass in Tool.entries.sortedBy { if (it == Tool.HIGHLIGHTER) 0 else 1 }) {
            for (stroke in page.strokes) {
                if (stroke.tool != pass) continue
                // Zoomed in, or drawing one tile, most of a page's strokes are outside: skip them.
                val b = stroke.bounds
                if (b[3] + stroke.width < top || b[1] - stroke.width > bottom) continue
                if (b[2] + stroke.width < left || b[0] - stroke.width > right) continue
                stroke(canvas, stroke)
            }
        }
        // What Claude wrote, over everything of his, in its own colour (phase 7).
        if (!page.claudeHidden && page.claude.isNotEmpty()) claude(canvas, page)
        canvas.restore()
    }

    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = CLAUDE_WIDTH
    }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = Mark.TEXT
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val oval = android.graphics.RectF()

    /** Claude's layer of [page]: checks, crosses, rings, boxes and short notes, in [CLAUDE]. */
    fun claude(canvas: Canvas, page: Page) {
        mark.color = CLAUDE; words.color = CLAUDE
        for (m in page.claude) when (m.kind) {
            Mark.Kind.CHECK -> {
                val h = m.size / 2
                val path = Path()
                path.moveTo(m.x - h, m.y)
                path.lineTo(m.x - h * 0.3f, m.y + h * 0.7f)
                path.lineTo(m.x + h, m.y - h * 0.9f)
                canvas.drawPath(path, mark)
            }
            Mark.Kind.CROSS -> {
                val h = m.size * 0.4f
                canvas.drawLine(m.x - h, m.y - h, m.x + h, m.y + h, mark)
                canvas.drawLine(m.x + h, m.y - h, m.x - h, m.y + h, mark)
            }
            Mark.Kind.RING -> { oval.set(m.x, m.y, m.x + m.width, m.y + m.height); canvas.drawOval(oval, mark) }
            Mark.Kind.BOX -> canvas.drawRoundRect(m.x, m.y, m.x + m.width, m.y + m.height, 3f, 3f, mark)
            Mark.Kind.NOTE -> {
                val lines = wrap(m.text, (page.width - m.x - 8f).coerceAtLeast(80f))
                lines.forEachIndexed { i, line -> canvas.drawText(line, m.x, m.y + i * Mark.TEXT * 1.25f, words) }
                if (m.toX != null && m.toY != null) arrow(canvas, m.x - 3f, m.y - Mark.TEXT * 0.35f, m.toX!!, m.toY!!)
            }
        }
    }

    /** A line from the note to what it is about, with a small head at that end. */
    private fun arrow(canvas: Canvas, fromX: Float, fromY: Float, toX: Float, toY: Float) {
        canvas.drawLine(fromX, fromY, toX, toY, mark)
        val a = Math.atan2((toY - fromY).toDouble(), (toX - fromX).toDouble())
        for (side in listOf(-0.5, 0.5)) {
            canvas.drawLine(toX, toY, toX - 5f * Math.cos(a + side).toFloat(), toY - 5f * Math.sin(a + side).toFloat(), mark)
        }
    }

    /** [text] broken at spaces into lines no wider than [width] points. */
    private fun wrap(text: String, width: Float): List<String> {
        val lines = ArrayList<String>()
        var line = ""
        for (word in text.split(' ')) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (line.isNotEmpty() && words.measureText(next) > width) { lines.add(line); line = word } else line = next
        }
        if (line.isNotEmpty()) lines.add(line)
        return lines
    }

    private fun paper(canvas: Canvas, page: Page) {
        when (page.paper) {
            Paper.BLANK -> {}
            Paper.GRID -> {
                var x = GRID
                while (x < page.width) { canvas.drawLine(x, 0f, x, page.height, rule); x += GRID }
                var y = GRID
                while (y < page.height) { canvas.drawLine(0f, y, page.width, y, rule); y += GRID }
            }
            Paper.RULED -> {
                var y = 3 * LINE
                while (y < page.height) { canvas.drawLine(0f, y, page.width, y, rule); y += LINE }
            }
            Paper.DOTTED -> {
                var y = GRID
                while (y < page.height) {
                    var x = GRID
                    while (x < page.width) { canvas.drawCircle(x, y, 1.2f * ruleWidth, rule); x += GRID }
                    y += GRID
                }
            }
        }
    }

    /**
     * A stroke as one path of constant width: curves between the midpoints
     * of consecutive samples, so corners come out round. Pressure is stored
     * in the stroke but not drawn: Juanma writes with a fixed-width line.
     */
    fun stroke(canvas: Canvas, stroke: Stroke) {
        // The highlighter is see-through as a whole stroke: one path, so where it crosses itself it does not darken.
        val paint = if (stroke.tool == Tool.HIGHLIGHTER) highlight else ink
        paint.color = if (stroke.tool == Tool.HIGHLIGHTER) faded(stroke.color, dark) else shown(stroke.color, dark)
        paint.strokeWidth = stroke.width
        if (stroke.size == 1) {
            canvas.drawPoint(stroke.x(0), stroke.y(0), paint)
            return
        }
        canvas.drawPath(paths[stroke] ?: build(stroke), paint)
    }

    /**
     * A taken stroke's halo: its own line, [extra] points wider on each side, in [color] half
     * see-through, to be drawn under it. Shows which strokes a selection holds.
     */
    fun halo(canvas: Canvas, stroke: Stroke, color: Int, extra: Float) {
        haloPaint.color = color
        haloPaint.alpha = 140
        haloPaint.strokeWidth = stroke.width + 2 * extra
        if (stroke.size == 1) {
            canvas.drawPoint(stroke.x(0), stroke.y(0), haloPaint)
            return
        }
        canvas.drawPath(paths[stroke] ?: build(stroke), haloPaint)
    }

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** A picture where it sits. One whose file cannot be read shows as a framed blank, never a crash. */
    fun picture(canvas: Canvas, picture: Picture) {
        val image = if (images.containsKey(picture.bytes)) images[picture.bytes] else decode(picture.bytes).also {
            // Few pictures are kept: they are big (a photo is a few megabytes drawn).
            if (images.size >= MAX_IMAGES) images.clear()
            images[picture.bytes] = it
        }
        place.set(picture.x, picture.y, picture.x + picture.width, picture.y + picture.height)
        if (image != null) {
            canvas.drawBitmap(image, null, place, smooth)
            return
        }
        rule.style = Paint.Style.STROKE
        canvas.drawRect(place, rule)
        rule.style = Paint.Style.FILL
    }

    /** Lets go of the PDFs it opened; it can still draw afterwards. */
    fun close() = pdfs.close()

    private fun decode(bytes: ByteArray): android.graphics.Bitmap? = try {
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            android.graphics.BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 })
    } catch (e: Exception) {
        null
    }

    private fun build(stroke: Stroke): Path {
        // Erased and undone strokes pile up here; start again now and then rather than track them.
        if (paths.size > MAX_PATHS) paths.clear()
        val path = Path()
        path.moveTo(stroke.x(0), stroke.y(0))
        for (i in 1 until stroke.size) {
            val ax = stroke.x(i - 1)
            val ay = stroke.y(i - 1)
            path.quadTo(ax, ay, (ax + stroke.x(i)) / 2, (ay + stroke.y(i)) / 2)
        }
        path.lineTo(stroke.x(stroke.size - 1), stroke.y(stroke.size - 1))
        paths[stroke] = path
        return path
    }

    companion object {
        /** Points between one page and the next on screen. */
        const val GAP = 14f
        private const val MAX_PATHS = 20000
        private const val MAX_IMAGES = 12
        /** 5 mm squares; 8 mm lines. */
        const val GRID = 14.17f
        /** Claude's colour: purple, apart from the pen's colours (phase 7). */
        const val CLAUDE = 0xFFB48EAD.toInt()
        /** Claude's line, in points: a little over his pen's, so a mark reads as a correction. */
        const val CLAUDE_WIDTH = 1.6f
        const val LINE = 22.68f
        const val PAPER_DARK = Ui.BG
        const val RULE_DARK = Ui.SURFACE
        const val PAPER_LIGHT = Ui.BRIGHT
        const val RULE_LIGHT = 0xFFD5D6D8.toInt()
        /** The plain ink of each paper: near-black on light, near-white on dark. Strokes have it saved: it never moves. */
        const val INK_ON_LIGHT = 0xFF2E3440.toInt()  // estilo:keep
        const val INK_ON_DARK = 0xFFECEFF4.toInt()  // estilo:keep

        fun ink(dark: Boolean) = if (dark) INK_ON_DARK else INK_ON_LIGHT

        /**
         * The colour a stroke is drawn in. Plain ink written on one paper
         * would vanish on the other, so it is shown as the other's plain
         * ink; the file keeps what was written. Other colours stay.
         */
        fun shown(color: Int, dark: Boolean): Int = when {
            dark && color == INK_ON_LIGHT -> INK_ON_DARK
            !dark && color == INK_ON_DARK -> INK_ON_LIGHT
            else -> color
        }
        /**
         * Highlighter colours, written opaque in the file and shown see-through:
         * yellow, green, light blue, purple and orange.
         */
        val HIGHLIGHTS = listOf(Ui.YELLOW, Ui.GREEN, Ui.ACCENT, 0xFFB48EAD.toInt(), Ui.ORANGE)

        /** How much of the highlighter shows: on dark paper less, or it washes the ink out. */
        fun highlightAlpha(dark: Boolean) = if (dark) 0.4f else 0.65f

        fun faded(color: Int, dark: Boolean): Int =
            (color and 0xFFFFFF) or ((highlightAlpha(dark) * 255).toInt() shl 24)

        /** What shows around and between the sheets. */
        const val DESK = Ui.DESK

        fun height(pages: List<Page>): Float = pages.sumOf { (it.height + GAP).toDouble() }.toFloat() - GAP

        /** Index of the page at document height [y], or the nearest one. */
        fun pageAt(pages: List<Page>, y: Float): Int {
            var top = 0f
            for ((i, page) in pages.withIndex()) {
                if (y < top + page.height + GAP / 2) return i
                top += page.height + GAP
            }
            return pages.size - 1
        }

        fun top(pages: List<Page>, index: Int): Float {
            var top = 0f
            for (i in 0 until index) top += pages[i].height + GAP
            return top
        }
    }
}
