package com.cuaderno.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.cuaderno.app.page.Render
import com.juanma.kit.Ui
import cuaderno.core.Delivery
import cuaderno.core.Document
import cuaderno.core.Notebook
import cuaderno.core.NotebookFile
import cuaderno.core.Page
import cuaderno.core.Paper
import cuaderno.core.StrokeBuilder
import cuaderno.core.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** Phase 7, part 2: Claude's layer drawn in its colour, the notice when it arrives, and the page menu to hide or delete it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-mdpi")
class ClaudeLayerTest {
    private val file: File get() = File(RuntimeEnvironment.getApplication().filesDir, "notebooks/cuaderno.cuaderno")

    @Before fun noFrontBuffer() { WriteActivity.lowLatency = false }

    private fun open(): WriteActivity {
        file.parentFile!!.mkdirs()
        val doc = Document(Notebook("nb", "Cuaderno", "2026-12-02T10:00:00-03:00", "2026-12-02T10:00:00-03:00", emptyList()))
        for (i in 0..2) {
            if (i > 0) doc.addPage()
            doc.add(i, StrokeBuilder(Tool.PEN, Render.INK_ON_LIGHT, 1.1f).apply { add(100f, 100f, 0.5f, 0f); add(300f, 100f, 0.5f, 10f) }.build())
        }
        NotebookFile.write(file, doc.notebook("2026-12-02T10:00:00-03:00"))
        val intent = Intent(RuntimeEnvironment.getApplication(), WriteActivity::class.java).putExtra(WriteActivity.NOTEBOOK, file.path)
        return Robolectric.buildActivity(WriteActivity::class.java, intent).setup().get()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun find(view: View, text: String): View? {
        if (view is TextView && view.text.toString() == text) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), text)?.let { return it }
        return null
    }

    // A check at (500, 400) px of the picture: (297.5, 204.0) pt on the page.
    private val check = """{"page": 2, "marks": [{"kind": "check", "x": 500, "y": 400, "width": 40}]}"""

    private fun png(w: Int, h: Int): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFFFFFF.toInt()) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** How many of Claude's purple pixels the page shows around the check. */
    private fun purple(page: Page): Int {
        val bitmap = Bitmap.createBitmap(page.width.toInt(), page.height.toInt(), Bitmap.Config.ARGB_8888)
        Render().page(Canvas(bitmap), page)
        var n = 0
        for (x in 270..325) for (y in 180..230) if (bitmap.getPixel(x, y) == Render.CLAUDE) n++
        return n
    }

    @Test fun marksAreDrawnInClaudesColourAndHiddenWhenAsked() {
        val doc = Document(Notebook("nb", "x", "", "", listOf(Page("p1", 595f, 842f, Paper.GRID, emptyList()), Page("p2", 595f, 842f, Paper.GRID, emptyList(), favourite = true))))
        doc.receive(Delivery.parse("a.json", check), null)
        assertTrue("the check is drawn", purple(doc.pages[1]) > 20)
        assertEquals("the other page has nothing", 0, purple(doc.pages[0]))
        doc.hideClaude(1, true)
        assertEquals("hidden: nothing drawn", 0, purple(doc.pages[1]))
    }

    @Test fun marksArrivingShowANoticeThatGoesToThem() {
        val screen = open()
        screen.page.showPage(0)
        screen.received(screen.document.receive(Delivery.parse("a.json", check), null)!!)
        assertEquals(View.VISIBLE, screen.claudeNotice.visibility)
        assertTrue(find(screen.claudeNotice, Strings.claudeMarked(2, 1)) != null)
        find(screen.claudeNotice, Strings.CLAUDE_SEE)!!.performClick()
        idle()
        assertEquals(1, screen.page.currentPage)
        assertEquals(View.GONE, screen.claudeNotice.visibility)
        // Saved with the notebook.
        (WriteActivity::class.java.getDeclaredField("store").also { it.isAccessible = true }.get(screen) as Store).saveNow(screen.document)
        assertEquals(1, NotebookFile.read(file).pages[1].claude.size)
    }

    @Test fun aStatementIsANewPageAndDeshacerTakesItBack() {
        val screen = open()
        screen.received(screen.document.receive(Delivery.parse("e.json", """{"statement": {"image": "e.png", "after": 3}}"""), png(800, 400))!!)
        assertEquals(4, screen.document.pages.size)
        assertEquals("it goes to the new page", 3, screen.page.currentPage)
        assertTrue(find(screen.claudeNotice, Strings.claudeAdded(4)) != null)
        find(screen.claudeNotice, Strings.CLAUDE_UNDO)!!.performClick()
        assertEquals(3, screen.document.pages.size)
    }

    @Test fun deshacerNeverTakesBackHisWriting() {
        val screen = open()
        screen.received(screen.document.receive(Delivery.parse("e.json", """{"statement": {"image": "e.png"}}"""), png(800, 400))!!)
        // He writes on the new page before tapping it.
        screen.document.add(3, StrokeBuilder(Tool.PEN, Render.INK_ON_LIGHT, 1.1f).apply { add(10f, 10f, 0.5f, 0f); add(50f, 10f, 0.5f, 10f) }.build())
        find(screen.claudeNotice, Strings.CLAUDE_UNDO)!!.performClick()
        assertEquals("the page and his stroke stay", 1, screen.document.pages[3].strokes.size)
        assertEquals(View.GONE, screen.claudeNotice.visibility)
    }

    @Test fun thePageMenuHidesAndDeletesClaudesLayerOnly() {
        val screen = open()
        screen.received(screen.document.receive(Delivery.parse("a.json", check), null)!!)
        screen.bar.getChildAt(0).performClick(); idle()
        val scroll = (0 until screen.pages.view.childCount).map { screen.pages.view.getChildAt(it) }.first { it is android.widget.ScrollView } as ViewGroup
        val item = (scroll.getChildAt(0) as ViewGroup).getChildAt(1)
        item.performLongClick()
        assertTrue("a page with nothing of Claude's has no such options", find(screen.pages.menuLayer, Strings.CLAUDE_HIDE) != null)
        find(screen.pages.menuLayer, Strings.CLAUDE_HIDE)!!.let { (it.parent as View).performClick() }
        assertTrue(screen.document.pages[1].claudeHidden)
        item.performLongClick()
        find(screen.pages.menuLayer, Strings.CLAUDE_DELETE)!!.let { (it.parent as View).performClick() }
        assertTrue(screen.document.pages[1].claude.isEmpty())
        assertEquals("his line stays", 1, screen.document.pages[1].strokes.size)
        (scroll.getChildAt(0) as ViewGroup).getChildAt(0).performLongClick()
        assertFalse(find(screen.pages.menuLayer, Strings.CLAUDE_HIDE) != null || find(screen.pages.menuLayer, Strings.CLAUDE_DELETE) != null)
    }
}
