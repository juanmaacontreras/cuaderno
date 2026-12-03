package cuaderno.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Phase 7: what Claude sends comes in where Claude saw it, once, on a layer of its own, and is saved. */
class ClaudeTest {
    @get:Rule val folder = TemporaryFolder()

    private fun ink() = StrokeBuilder(Tool.PEN, 0xFF2E3440.toInt(), 1.2f).apply {
        for (i in 0..10) add(100f + i * 5, 200f, 0f, i * 8f, 0f, 0f)
    }.build()

    private fun notebook() = Notebook("nb-1", "Fase 2", "2026-12-02T20:00:00-03:00", "2026-12-02T20:00:00-03:00",
        (1..3).map { Page("p$it", Page.A4_WIDTH, Page.A4_HEIGHT, Paper.GRID, listOf(ink())) })

    /** A PNG header of [w] x [h] pixels: all the app reads of the statement's picture before drawing it. */
    private fun png(w: Int, h: Int): ByteArray {
        val b = ByteArray(64)
        byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10).copyInto(b)
        fun put(at: Int, v: Int) { b[at] = (v shr 24).toByte(); b[at + 1] = (v shr 16).toByte(); b[at + 2] = (v shr 8).toByte(); b[at + 3] = v.toByte() }
        put(16, w); put(20, h)
        return b
    }

    private val correction = """
        {"cuaderno": 1, "page": 2, "marks": [
          {"kind": "check", "x": 420, "y": 355},
          {"kind": "ring", "x": 380, "y": 480, "width": 110, "height": 40},
          {"kind": "note", "x": 650, "y": 470, "text": "revisá este término", "toX": 490, "toY": 500}
        ]}"""

    @Test fun marksLandWhereClaudeSawThemOnThePicture() {
        val d = Delivery.parse("2026-12-02T21-30-00.json", correction)
        assertEquals("the id is the file's name", "2026-12-02T21-30-00", d.id)
        val doc = Document(notebook())
        val got = doc.receive(d, null)!!
        assertEquals(1, got.marked); assertEquals(3, got.marks); assertNull(got.added)
        val marks = doc.pages[1].claude
        val k = Page.A4_WIDTH / 1000f
        // The picture is 1000 px across the page's width, the page starting 56 px down.
        assertEquals(420 * k, marks[0].x, 0.01f); assertEquals((355 - 56) * k, marks[0].y, 0.01f)
        assertEquals(110 * k, marks[1].width, 0.01f); assertEquals(40 * k, marks[1].height, 0.01f)
        assertEquals("revisá este término", marks[2].text)
        assertEquals(490 * k, marks[2].toX!!, 0.01f); assertEquals((500 - 56) * k, marks[2].toY!!, 0.01f)
        assertTrue("only that page", doc.pages[0].claude.isEmpty() && doc.pages[2].claude.isEmpty())
    }

    @Test fun hisInkIsNeverTouched() {
        val doc = Document(notebook())
        val before = doc.pages.map { it.strokes }
        doc.receive(Delivery.parse("a.json", correction), null)
        assertEquals(before, doc.pages.map { it.strokes })
        // The eraser rubs his ink only; Claude's layer stays.
        doc.erase(1, 400f * Page.A4_WIDTH / 1000f, 175f, 400f, merge = false)
        assertEquals(3, doc.pages[1].claude.size)
        doc.clearClaude(1)
        assertTrue(doc.pages[1].claude.isEmpty())
        assertEquals("deleting Claude's leaves his ink as it was", before[0], doc.pages[0].strokes)
    }

    @Test fun aDeliveryComesInOnceEvenAfterUndoAndASave() {
        val doc = Document(notebook())
        val d = Delivery.parse("a.json", correction)
        assertNotNull(doc.receive(d, null))
        assertNull("twice: nothing", doc.receive(d, null))
        doc.undo()
        assertTrue("undo takes the marks off", doc.pages[1].claude.isEmpty())
        assertNull("and it does not come back", doc.receive(d, null))
        val file = folder.newFile("a.cuaderno")
        NotebookFile.write(file, doc.notebook("now"))
        assertNull("nor after the notebook is saved and opened again", Document(NotebookFile.read(file)).receive(d, null))
    }

    @Test fun theStatementIsANewPageWithOneSquareOfMargin() {
        val doc = Document(notebook())
        val picture = png(1726, 1106)
        val d = Delivery.parse("e.json", """{"statement": {"image": "enunciado.png", "after": 1, "title": "Problema 2"}}""")
        val got = doc.receive(d, picture)!!
        assertEquals(1, got.added)
        assertEquals(4, doc.pages.size)
        val page = doc.pages[1]
        assertTrue("a page of its own, nothing written", page.strokes.isEmpty())
        assertEquals(Paper.GRID, page.paper)
        val p = page.pictures.single()
        assertEquals(Document.MARGIN, p.x, 0f); assertEquals(Document.MARGIN, p.y, 0f)
        assertEquals(Page.A4_WIDTH - 2 * Document.MARGIN, p.width, 0.01f)
        assertEquals("its proportions kept", p.width * 1106 / 1726, p.height, 0.01f)
        assertArrayEquals(picture, p.bytes)
        assertEquals("ids stay unique", 4, doc.pages.map { it.id }.toSet().size)
        doc.undo()
        assertEquals("Deshacer takes the page out", 3, doc.pages.size)
    }

    @Test fun aStatementWithoutItsPictureOrForAMissingPageAddsNothingButCounts() {
        val doc = Document(notebook())
        val d = Delivery.parse("e.json", """{"statement": {"image": "enunciado.png"}}""")
        assertEquals(null, doc.receive(d, "not a png".toByteArray())!!.added)
        assertEquals(3, doc.pages.size)
        val far = Delivery.parse("f.json", """{"page": 9, "marks": [{"kind": "cross", "x": 1, "y": 100}]}""")
        assertNull(doc.receive(far, null)!!.marked)
        assertEquals("both counted as taken in", listOf("e", "f"), doc.delivered)
    }

    @Test fun theLayerAndWhatCameInAreSavedAsFormat5() {
        val doc = Document(notebook())
        doc.receive(Delivery.parse("a.json", correction), null)
        doc.hideClaude(1, true)
        val file = folder.newFile("a.cuaderno")
        NotebookFile.write(file, doc.notebook("now"))
        val manifest = java.util.zip.ZipFile(file).use { String(it.getInputStream(it.getEntry("manifest.json")).readBytes()) }
        assertTrue(manifest.contains("\"format\":5"))
        val back = NotebookFile.read(file)
        assertEquals(doc.pages[1].claude, back.pages[1].claude)
        assertTrue(back.pages[1].claudeHidden)
        assertEquals(listOf("a"), back.delivered)
        // A copy of the page (duplicate, lasso, trash) takes Claude's layer with it.
        assertEquals(3, back.pages[1].withId("x").with(emptyList()).claude.size)
        // Deleted, what came in is still remembered, so it is still format 5: an older app would
        // drop the list on its next save and the delivery would come in again.
        doc.clearClaude(1)
        NotebookFile.write(file, doc.notebook("now"))
        assertTrue(java.util.zip.ZipFile(file).use { String(it.getInputStream(it.getEntry("manifest.json")).readBytes()) }.contains("\"format\":5"))
        NotebookFile.write(file, notebook())
        assertTrue("without anything of Claude's it is format 1 again",
            java.util.zip.ZipFile(file).use { String(it.getInputStream(it.getEntry("manifest.json")).readBytes()) }.contains("\"format\":1"))
    }

    @Test fun hidingIsOneStepToUndo() {
        val doc = Document(notebook())
        doc.receive(Delivery.parse("a.json", correction), null)
        doc.hideClaude(1, true)
        assertTrue(doc.pages[1].claudeHidden)
        doc.undo()
        assertFalse(doc.pages[1].claudeHidden)
    }

    @Test fun badDeliveriesAreRefusedNotHalfRead() {
        fun bad(text: String) = assertThrows(FormatException::class.java) { Delivery.parse("x.json", text) }
        bad("not json")
        bad("""{"cuaderno": 2}""")
        bad("""{"marks": [{"kind": "check", "x": 1, "y": 1}]}""")
        bad("""{"page": 1, "marks": [{"kind": "smiley", "x": 1, "y": 1}]}""")
        bad("""{"page": 1, "marks": [{"kind": "note", "x": 1, "y": 1}]}""")
        bad("""{"statement": {"image": "../../secret.png"}}""")
        bad("""{"id": "a/b"}""")
        val long = Delivery.parse("x.json", """{"page": 1, "marks": [{"kind": "note", "x": 1, "y": 1, "text": "${"a".repeat(400)}"}]}""")
        assertEquals("a note is short", Mark.LONGEST, long.marks[0].text.length)
    }

    @Test fun aPngSizeIsReadFromItsHeader() {
        assertEquals(1726 to 1106, Delivery.pngSize(png(1726, 1106)))
        assertNull(Delivery.pngSize("GIF89a".toByteArray()))
    }
}
