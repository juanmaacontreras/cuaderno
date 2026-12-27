package com.cuaderno.app

import android.content.Context
import android.content.Intent
import android.app.Activity
import android.graphics.BitmapFactory
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.cuaderno.app.cloud.Access
import com.cuaderno.app.cloud.CloudBackup
import com.cuaderno.app.cloud.CloudNow
import com.cuaderno.app.cloud.DriveBackup
import com.juanma.kit.Ui
import cuaderno.core.Notebook
import cuaderno.core.NotebookFile
import cuaderno.core.Page
import cuaderno.core.Paper
import cuaderno.core.PdfPage
import cuaderno.core.StrokeBuilder
import cuaderno.core.Tool
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
import java.io.File
import com.cuaderno.app.page.Render

/**
 * The notebooks backed up in a stand-in Drive through the app's own code (the run, the requests,
 * the page pictures), then put back together from what the Drive holds: the same file.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-mdpi")
class CloudBackupTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("cuaderno", Context.MODE_PRIVATE)
    private val drive = FakeDrive()
    private var token: Access.Token = Access.Token.Ok("t")
    private var tokens = 0
    private val access = object : Access {
        override fun token() = token.also { tokens++ }
        override fun connect(activity: Activity, done: (Boolean) -> Unit) = done(true)
        override fun connected(data: Intent?) = true
    }
    private val library get() = File(context.filesDir, "notebooks")
    private lateinit var backup: CloudBackup

    @Before fun setUp() {
        prefs.edit().clear().putBoolean(CloudNow.CONNECTED, true).apply()
        library.deleteRecursively(); File(context.filesDir, "backup").deleteRecursively()
        backup = CloudBackup(prefs, access, library, File(context.filesDir, "backup")) {
            DriveBackup(CloudNow.PrefIds(prefs), it, drive.base)
        }
        CloudBackup.shared = backup
    }

    @After fun stop() { CloudBackup.shared = null; drive.close() }

    private fun stroke(y: Float) = StrokeBuilder(Tool.PEN, Render.INK_ON_LIGHT, 1.1f).apply {
        for (i in 0..10) add(100f + i * 8f, y + i, 0.5f, i * 4f)
    }.build()

    private fun write(path: String, id: String, title: String, pages: List<Page>): File {
        val file = File(library, path); file.parentFile.mkdirs()
        NotebookFile.write(file, Notebook(id, title, "2026-12-02T18:00:00-03:00", "2026-12-02T19:00:00-03:00", pages))
        file.setLastModified(file.lastModified() + 2000)
        return file
    }

    private fun settle() { backup.await(); shadowOf(Looper.getMainLooper()).idle() }

    /** Every part of the notebook folder [folder] (pictures left out), as a restore would read them. */
    private fun restore(folder: String): Notebook {
        val names = HashMap<String, ByteArray>()
        for ((id, f) in drive.inFolder(folder)) {
            if (f.name == "paginas") continue
            if (f.name == "pages" || f.name == "attachments") for ((_, g) in drive.inFolder(id)) names["${f.name}/${g.name}"] = g.content
            else names[f.name] = f.content
        }
        return NotebookFile.fromParts(names.keys) { names.getValue(it) }
    }

    @Test fun backedUpAndPutBackFromTheDriveItIsTheSameFile() {
        val guide = "%PDF-1.4 handout".toByteArray() + ByteArray(800) { it.toByte() }
        val file = write("Circuitos/nb-1.cuaderno", "nb-1", "Teoría · Unidad 3", listOf(
            Page("p1", 595f, 842f, Paper.GRID, listOf(stroke(100f), stroke(200f))),
            Page("p2", 595f, 842f, Paper.BLANK, listOf(stroke(300f)), pdf = PdfPage(PdfPage.nameFor(guide), guide, 0), favourite = true)))
        backup.soon(); settle()
        assertEquals(CloudBackup.State.DONE, backup.state)
        assertEquals(1, backup.total)

        val top = drive.child(null, "Cuaderno")
        val folder = drive.child(drive.child(top, "Circuitos"), "Teoría · Unidad 3")
        val back = File(context.cacheDir, "back.cuaderno")
        NotebookFile.write(back, restore(folder))
        val a = NotebookFile.parts(NotebookFile.read(file)); val b = NotebookFile.parts(NotebookFile.read(back))
        assertEquals(a.keys.toList(), b.keys.toList())
        for ((name, bytes) in a) assertArrayEquals(name, bytes, b[name])

        // A picture of each page, to read.
        val pictures = drive.inFolder(drive.child(folder, "paginas")).values.sortedBy { it.name }
        assertEquals(listOf("001.png", "002.png"), pictures.map { it.name })
        val image = BitmapFactory.decodeByteArray(pictures[0].content, 0, pictures[0].content.size)
        assertEquals(1000, image.width)
    }

    @Test fun nothingChangedNoRequestNotEvenForAToken() {
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(Page("p1", 595f, 842f, Paper.GRID, listOf(stroke(100f)))))
        backup.soon(); settle()
        drive.requests.clear(); tokens = 0
        backup.soon(); settle()
        assertTrue(drive.requests.isEmpty())
        assertEquals("not even a token asked for", 0, tokens)
        assertEquals(CloudBackup.State.DONE, backup.state)
    }

    @Test fun offlineItSaysWhatIsMissingAndTheNextTimeSendsIt() {
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(Page("p1", 595f, 842f, Paper.GRID, listOf(stroke(100f)))))
        write("nb-2.cuaderno", "nb-2", "Guía", listOf(Page("p1", 595f, 842f, Paper.GRID, listOf(stroke(100f)))))
        drive.fail = true
        backup.soon(); settle()
        assertEquals(CloudBackup.State.OFFLINE, backup.state)
        assertEquals(2, backup.pending)
        drive.fail = false
        backup.soon(); settle()
        assertEquals(CloudBackup.State.DONE, backup.state)
        assertEquals(0, backup.pending)
    }

    @Test fun turnedOffNothingGoes() {
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(Page("p1", 595f, 842f, Paper.GRID, listOf(stroke(100f)))))
        backup.setOn(false)
        backup.soon(); settle()
        assertTrue(drive.requests.isEmpty())
        assertEquals(CloudBackup.State.OFF, backup.state)
        backup.setOn(true); settle()
        assertEquals(CloudBackup.State.DONE, backup.state)
    }

    // --- in the writing screen -------------------------------------------------------------------

    private fun find(view: View, text: String): View? {
        if (view is TextView && view.text.toString() == text) return view
        if (view.contentDescription?.toString() == text) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), text)?.let { return it }
        return null
    }

    @Test fun leavingTheNotebookBacksItUpAndTheCardSaysSo() {
        WriteActivity.lowLatency = false
        val controller = Robolectric.buildActivity(WriteActivity::class.java).setup()
        val screen = controller.get()
        screen.page.onAddPage!!()
        controller.pause(); settle()
        assertTrue("its folder is in the Drive", drive.files.values.any { it.props["cuaderno"] != null })
        controller.resume(); settle()
        find(screen.window.decorView, Strings.CLOUD_TITLE)!!.performLongClick(); settle()
        assertNotNull(find(screen.cloudPanel.layer, Strings.BACKUP_TITLE))
        assertNotNull(find(screen.cloudPanel.layer, Strings.backupDone(1, 0)))
    }

    @Test fun onANewTabletTheNotebookComesBackFromTheDrive() {
        val original = write("Circuitos/nb-1.cuaderno", "nb-1", "Teoría · Unidad 3",
            listOf(Page("p1", 595f, 842f, Paper.GRID, listOf(stroke(100f), stroke(200f)), favourite = true)))
        backup.soon(); settle()
        val kept = original.readBytes()
        // A new tablet: no notebooks, no record of any backup.
        library.deleteRecursively(); File(context.filesDir, "backup").deleteRecursively()

        WriteActivity.lowLatency = false
        val screen = Robolectric.buildActivity(WriteActivity::class.java).setup().get()
        settle()
        find(screen.window.decorView, Strings.CLOUD_TITLE)!!.performLongClick(); settle()
        find(screen.cloudPanel.layer, Strings.BACKUP_RESTORE)!!.performClick()
        assertTrue(screen.restorePanel.open)
        screen.restorePanel.await(); shadowOf(Looper.getMainLooper()).idle()
        assertNotNull("listed under its subject", find(screen.restorePanel.layer, "Circuitos"))
        assertNotNull(find(screen.restorePanel.layer, "Teoría · Unidad 3"))
        find(screen.restorePanel.layer, Strings.RESTORE_ONE)!!.performClick()
        screen.restorePanel.await(); shadowOf(Looper.getMainLooper()).idle()

        val back = File(library, "Circuitos/nb-1.cuaderno")
        assertTrue("back in its subject", back.isFile)
        val a = NotebookFile.parts(NotebookFile.read(back))
        val b = NotebookFile.parts(NotebookFile.read(File(context.cacheDir, "kept.cuaderno").apply { writeBytes(kept) }))
        assertEquals(b.keys.toList(), a.keys.toList())
        for ((name, bytes) in b) assertArrayEquals(name, bytes, a[name])
        assertNotNull("now it says it is here", find(screen.restorePanel.layer, Strings.RESTORE_HERE))
    }

    @Test fun aTapOnTheCloudAlsoBacksUpTheOpenNotebookWithoutLeavingIt() {
        WriteActivity.lowLatency = false
        val screen = Robolectric.buildActivity(WriteActivity::class.java).setup().get()
        settle()
        screen.page.onAddPage!!()
        drive.requests.clear()
        find(screen.window.decorView, Strings.CLOUD_TITLE)!!.performClick()
        settle(); screen.cloud.awaitUploads(); shadowOf(Looper.getMainLooper()).idle()
        assertTrue("the new page's ink went up", drive.files.values.any { it.name == "002.png" })
        assertEquals("nothing left", 0, backup.pending)
    }
}
