package com.cuaderno.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import com.cuaderno.app.cloud.Access
import com.cuaderno.app.cloud.ClaudeInbox
import com.cuaderno.app.cloud.CloudNow
import com.cuaderno.app.cloud.DriveBackup
import com.juanma.kit.Ui
import cuaderno.core.Document
import cuaderno.core.Notebook
import cuaderno.core.NotebookFile
import cuaderno.core.StrokeBuilder
import cuaderno.core.Tool
import org.junit.After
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
import com.cuaderno.app.page.Render

/**
 * Phase 7, part 3: what Claude leaves in the notebook's folder of a stand-in Drive comes into the
 * open notebook by itself, once, only with his permission, and only into the notebook it is for.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-mdpi")
class ClaudeInboxTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("cuaderno", Context.MODE_PRIVATE)
    private val drive = FakeDrive()
    private var token: Access.Token = Access.Token.Ok("t")
    private var tokens = 0
    private var time = 1_000_000L
    private val access = object : Access {
        override fun token() = token.also { tokens++ }
        override fun connect(activity: Activity, done: (Boolean) -> Unit) = done(true)
        override fun connected(data: Intent?) = true
    }
    private lateinit var inbox: ClaudeInbox
    private val file: File get() = File(context.filesDir, "notebooks/Comu/nb.cuaderno")

    @Before fun setUp() {
        prefs.edit().clear().putBoolean(CloudNow.CONNECTED, true).apply()
        inbox = ClaudeInbox(prefs, access, { DriveBackup(CloudNow.PrefIds(prefs), it, drive.base) }) { time }
        WriteActivity.claudeInbox = inbox
        WriteActivity.lowLatency = false
    }

    @After fun stop() { WriteActivity.claudeInbox = null; drive.close() }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun png(): ByteArray {
        val b = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFFFFFF.toInt()) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** The notebook's folder as the backup leaves it, marked with its id, and Claude's files in it. */
    private fun folder(id: String = "nb"): String {
        drive.files["NB"] = FakeDrive.F("Fase 2", null, ByteArray(0), folder = true, props = mapOf(DriveBackup.MARK to id))
        drive.files["M"] = FakeDrive.F("manifest.json", "NB", "{}".toByteArray())
        return "NB"
    }

    private fun leave(name: String, content: ByteArray) { drive.files[name] = FakeDrive.F(name, "NB", content) }

    private val marks = """{"page": 2, "marks": [{"kind": "check", "x": 500, "y": 400}, {"kind": "cross", "x": 600, "y": 500}]}"""

    private fun open(): WriteActivity {
        file.parentFile!!.mkdirs()
        val doc = Document(Notebook("nb", "Fase 2", "2026-12-02T10:00:00-03:00", "2026-12-02T10:00:00-03:00", emptyList()))
        for (i in 0..1) {
            if (i > 0) doc.addPage()
            doc.add(i, StrokeBuilder(Tool.PEN, Render.INK_ON_LIGHT, 1.1f).apply { add(100f, 100f, 0.5f, 0f); add(300f, 100f, 0.5f, 10f) }.build())
        }
        NotebookFile.write(file, doc.notebook("2026-12-02T10:00:00-03:00"))
        val intent = Intent(context, WriteActivity::class.java).putExtra(WriteActivity.NOTEBOOK, file.path)
        return Robolectric.buildActivity(WriteActivity::class.java, intent).setup().get()
    }

    private fun settle() { inbox.await(); idle() }

    private fun downloads() = drive.requests.count { it.query.contains("alt=media") }

    @Test fun withoutHisPermissionNothingIsAsked() {
        folder(); leave("claude-a.json", marks.toByteArray())
        val screen = open()
        settle()
        assertEquals("no token asked for, no request", 0, tokens)
        assertTrue(drive.requests.isEmpty())
        assertTrue(screen.document.pages[1].claude.isEmpty())
    }

    @Test fun opening_theNotebookBringsInWhatClaudeLeftOnce() {
        prefs.edit().putBoolean(ClaudeInbox.ALLOWED, true).apply()
        folder(); leave("claude-a.json", marks.toByteArray())
        leave("claude-e.json", """{"statement": {"image": "claude-e.png", "after": 2}}""".toByteArray())
        leave("claude-e.png", png())
        val screen = open()
        settle()
        assertEquals(2, screen.document.pages[1].claude.size)
        assertEquals("the statement is a new page at the end", 3, screen.document.pages.size)
        assertEquals(1, screen.document.pages[2].pictures.size)
        assertEquals(listOf("claude-a", "claude-e"), screen.document.delivered)
        assertEquals(View.VISIBLE, screen.claudeNotice.visibility)
        val before = downloads()
        assertEquals("the manifest is not Claude's: never downloaded", 3, before)
        // Looked at again: nothing new is downloaded, nothing comes in twice.
        time += ClaudeInbox.EVERY
        assertTrue(screen.inbox.look("nb", screen.document.delivered, now = true))
        settle()
        assertEquals(before, downloads())
        assertEquals(3, screen.document.pages.size)
        // Saved: it is still known when the notebook opens again.
        (WriteActivity::class.java.getDeclaredField("store").also { it.isAccessible = true }.get(screen) as Store).saveNow(screen.document)
        assertEquals(listOf("claude-a", "claude-e"), NotebookFile.read(file).delivered)
    }

    @Test fun aDeliveryForAnotherNotebookNeverComesIn() {
        prefs.edit().putBoolean(ClaudeInbox.ALLOWED, true).apply()
        folder(id = "otro"); leave("claude-a.json", marks.toByteArray())
        val screen = open()
        settle()
        assertTrue(screen.document.pages.all { it.claude.isEmpty() })
        assertEquals(0, downloads())
    }

    @Test fun aBrokenDeliveryIsDownloadedOnceAndTheRestStillComesIn() {
        prefs.edit().putBoolean(ClaudeInbox.ALLOWED, true).apply()
        folder(); leave("claude-a.json", "{ no es json".toByteArray()); leave("claude-b.json", marks.toByteArray())
        val screen = open()
        settle()
        assertEquals(2, screen.document.pages[1].claude.size)
        time += ClaudeInbox.EVERY
        screen.inbox.look("nb", screen.document.delivered, now = true); settle()
        assertEquals("the broken one is not fetched again", 2, downloads())
    }

    @Test fun leafingThroughPagesLooksOnce() {
        prefs.edit().putBoolean(ClaudeInbox.ALLOWED, true).apply()
        folder()
        open(); settle()
        val looked = tokens
        assertFalse("within a few seconds: not again", inbox.look("nb", emptyList()))
        time += ClaudeInbox.SOON
        assertTrue(inbox.look("nb", emptyList()))
        settle()
        assertEquals(looked + 1, tokens)
    }

    @Test fun thePermissionTakenBackStopsLookingAndTheCardAsksAgain() {
        prefs.edit().putBoolean(ClaudeInbox.ALLOWED, true).apply()
        token = Access.Token.Connect
        folder()
        open(); settle()
        assertFalse(inbox.allowed)
        time += ClaudeInbox.EVERY
        assertFalse(inbox.look("nb", emptyList(), now = true))
    }
}
