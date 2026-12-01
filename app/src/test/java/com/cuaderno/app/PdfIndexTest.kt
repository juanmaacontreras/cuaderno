package com.cuaderno.app

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.cuaderno.app.page.PdfPainter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import cuaderno.core.Document
import cuaderno.core.Notebook
import cuaderno.core.NotebookFile
import cuaderno.core.Page
import cuaderno.core.Paper
import cuaderno.core.PdfPage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/** The PDF's own index in the pages panel: its bookmarks, where they point, a tap goes there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-mdpi")
class PdfIndexTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun setUp() {
        WriteActivity.lowLatency = false
        // Robolectric has no PDF reader: one that reads nothing, so the pages show paper.
        PdfPainter.reader = PdfPainter.Reader { throw IllegalArgumentException("no reader in the tests") }
    }
    @After fun realReader() { PdfPainter.reader = PdfPainter.Android }

    /** Four pages; "Unidad 1" (page 1) holds "Ejercicio 1" (page 2), "Unidad 2" is page 4. */
    private fun pdf(outline: Boolean = true): ByteArray {
        PDFBoxResourceLoader.init(context)
        PDDocument().use { doc ->
            repeat(4) { doc.addPage(PDPage()) }
            if (outline) {
                fun item(title: String, page: Int) = PDOutlineItem().apply {
                    this.title = title
                    destination = PDPageFitDestination().apply { this.page = doc.getPage(page) }
                }
                val root = PDDocumentOutline()
                val unit1 = item("Unidad 1", 0)
                unit1.addLast(item("Ejercicio 1", 1))
                root.addLast(unit1)
                root.addLast(item("Unidad 2", 3))
                doc.documentCatalog.documentOutline = root
            }
            val out = ByteArrayOutputStream()
            doc.save(out)
            return out.toByteArray()
        }
    }

    private fun pages(bytes: ByteArray, which: List<Int>): List<Page> {
        val name = PdfPage.nameFor(bytes)
        return which.mapIndexed { n, i -> Page("p$n", 612f, 792f, Paper.BLANK, emptyList(), pdf = PdfPage(name, bytes, i)) }
    }

    @Test fun itReadsTheBookmarksWithTheirDepthAndPage() {
        val entries = PdfIndex.read(context, pages(pdf(), listOf(0, 1, 2, 3)))
        assertEquals(listOf(PdfIndex.Entry("Unidad 1", 0, 0), PdfIndex.Entry("Ejercicio 1", 1, 1), PdfIndex.Entry("Unidad 2", 0, 3)), entries)
    }

    @Test fun bookmarksFollowThePagesAndLeaveOutTheTrashedOnes() {
        // The PDF's second page went to the trash; a blank page was put first.
        val bytes = pdf()
        val blank = Page("b", 595f, 842f, Paper.GRID, emptyList())
        val entries = PdfIndex.read(context, listOf(blank) + pages(bytes, listOf(0, 2, 3)))
        assertEquals(listOf(PdfIndex.Entry("Unidad 1", 0, 1), PdfIndex.Entry("Unidad 2", 0, 3)), entries)
        assertTrue("no PDF, no index", PdfIndex.read(context, listOf(blank)).isEmpty())
        assertTrue("an unreadable PDF, no index", PdfIndex.read(context, pages(byteArrayOf(1, 2, 3), listOf(0))).isEmpty())
    }

    private fun open(bytes: ByteArray): WriteActivity {
        val file = File(context.filesDir, "notebooks/guia.cuaderno")
        file.parentFile!!.mkdirs()
        val doc = Document(Notebook("nb", "Guía 1", "2026-12-01T10:00:00-03:00", "2026-12-01T10:00:00-03:00", pages(bytes, listOf(0, 1, 2, 3))))
        NotebookFile.write(file, doc.notebook("2026-12-01T10:00:00-03:00"))
        val intent = Intent(context, WriteActivity::class.java).putExtra(WriteActivity.NOTEBOOK, file.path)
        return Robolectric.buildActivity(WriteActivity::class.java, intent).setup().get()
    }

    private fun tab(view: View): View? {
        if (view.contentDescription == Strings.INDEX) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) tab(view.getChildAt(i))?.let { return it }
        return null
    }

    private fun find(view: View, text: String): View? {
        if (view is TextView && view.text.toString() == text) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), text)?.let { return it }
        return null
    }

    private fun showIndex(screen: WriteActivity) {
        screen.bar.getChildAt(0).performClick()   // the pages
        tab(screen.pages.view)!!.performClick()
        screen.pages.awaitThumbnails()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test fun theIndexTabListsTheBookmarksAndATapGoesThere() {
        val screen = open(pdf())
        showIndex(screen)
        val line = find(screen.pages.view, "Unidad 2")!!
        assertTrue("its page number beside it", find(line.parent as View, "4") != null)
        (line.parent as View).performClick()
        assertEquals(3, screen.page.currentPage)
    }

    @Test fun theReaderIsInTheLastEntryOpeningAPageAtOrBeforeTheirs() {
        val e = listOf(PdfIndex.Entry("Unidad 1", 0, 0), PdfIndex.Entry("Ejercicio 1", 1, 0),
            PdfIndex.Entry("Ejercicio 2", 1, 2), PdfIndex.Entry("Unidad 2", 0, 5))
        assertEquals("both open page 1: the deeper, later one", 1, PdfIndex.currentEntry(e, 0))
        assertEquals("between two: the one before", 2, PdfIndex.currentEntry(e, 4))
        assertEquals(3, PdfIndex.currentEntry(e, 9))
        assertEquals("before the first", -1, PdfIndex.currentEntry(listOf(PdfIndex.Entry("x", 0, 2)), 1))
    }

    @Test fun theLineWhereTheReaderIsIsMarkedAndFollowsThePage() {
        val screen = open(pdf())
        showIndex(screen)
        fun marked(title: String) = (find(screen.pages.view, title)!!.parent as View).background != null
        assertTrue("on page 1: Unidad 1", marked("Unidad 1") && !marked("Ejercicio 1") && !marked("Unidad 2"))
        screen.page.showPage(2)   // page 3: inside Ejercicio 1, which opens page 2
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("on page 3: Ejercicio 1", marked("Ejercicio 1") && !marked("Unidad 1"))
        screen.page.showPage(3)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("on page 4: Unidad 2", marked("Unidad 2") && !marked("Ejercicio 1"))
    }

    @Test fun aPdfWithoutBookmarksSaysSo() {
        val screen = open(pdf(outline = false))
        showIndex(screen)
        assertTrue(find(screen.pages.view, Strings.NO_INDEX) != null)
    }

    @Test fun aNotebookWithoutAPdfHasNoIndexTab() {
        val file = File(context.filesDir, "notebooks/plain.cuaderno")
        file.parentFile!!.mkdirs()
        NotebookFile.write(file, Document(Notebook("nb", "Apuntes", "2026-12-01T10:00:00-03:00", "2026-12-01T10:00:00-03:00", emptyList())).notebook("2026-12-01T10:00:00-03:00"))
        val screen = Robolectric.buildActivity(WriteActivity::class.java, Intent(context, WriteActivity::class.java).putExtra(WriteActivity.NOTEBOOK, file.path)).setup().get()
        screen.bar.getChildAt(0).performClick()
        assertTrue(tab(screen.pages.view) == null)
    }
}
