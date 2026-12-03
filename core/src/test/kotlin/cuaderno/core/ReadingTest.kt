package cuaderno.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A picture for Claude ends below the last thing written, never above it. */
class ReadingTest {
    private fun stroke(y0: Float, y1: Float) = StrokeBuilder(Tool.PEN, 0, 2f).apply { add(100f, y0, 0.5f, 0f); add(200f, y1, 0.5f, 10f) }.build()
    private fun page(vararg strokes: Stroke, pictures: List<Picture> = emptyList(), pdf: PdfPage? = null) =
        Page("p", 595f, 842f, Paper.GRID, strokes.toList(), pictures, pdf)

    @Test fun halfWrittenTheRestIsLeftOut() {
        val p = page(stroke(100f, 400f))
        assertEquals(400f + 2f + Reading.MARGIN, Reading.bottom(p), 0.01f)
        assertTrue(Reading.cut(p))
    }

    @Test fun theLowestThingCountsWhereverItIs() {
        val p = page(stroke(700f, 710f), stroke(100f, 120f))
        assertTrue(Reading.bottom(p) >= 712f)
        val withPicture = page(stroke(100f, 120f), pictures = listOf(Picture("pic-a.jpg", ByteArray(1), 10f, 500f, 50f, 250f)))
        assertTrue("a picture down to 750", Reading.bottom(withPicture) >= 750f)
    }

    @Test fun writtenToTheEndNothingIsCut() {
        val p = page(stroke(100f, 830f))
        assertEquals(842f, Reading.bottom(p), 0.01f)
        assertFalse(Reading.cut(p))
    }

    @Test fun aBlankPageIsAStripNotNothing() {
        assertEquals(Reading.LEAST, Reading.bottom(page()), 0.01f)
    }

    @Test fun aPdfPageIsNeverCut() {
        val pdf = PdfPage("pdf-a.pdf", ByteArray(1), 0)
        assertFalse(Reading.cut(page(stroke(100f, 110f), pdf = pdf)))
    }
}
