package com.cuaderno.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.cuaderno.app.cloud.Access
import com.cuaderno.app.cloud.CloudNow
import com.cuaderno.app.cloud.CloudPanel
import com.cuaderno.app.cloud.DriveNow
import com.juanma.kit.Ui
import cuaderno.core.Page
import cuaderno.core.Paper
import cuaderno.core.ShowRule
import cuaderno.core.StrokeBuilder
import cuaderno.core.Tool
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.time.Duration
import com.cuaderno.app.page.Render

/** The page being viewed goes to the Drive when the rule says, and the top bar's cloud says how it went. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-mdpi")
class CloudNowTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("cuaderno", Context.MODE_PRIVATE)
    private val drive = FakeDrive()
    private var token: Access.Token = Access.Token.Ok("t")
    private val access = object : Access {
        override fun token() = token
        override fun connect(activity: Activity, done: (Boolean) -> Unit) = done(true)
        override fun connected(data: Intent?) = true
    }
    private lateinit var cloud: CloudNow

    @Before fun setUp() {
        prefs.edit().clear().apply()
        cloud = CloudNow(prefs, access, DriveNow(CloudNow.PrefIds(prefs), drive.base))
    }

    @After fun stop() = drive.close()

    private val label = CloudNow.Label("Circuitos", "Teoría")
    private fun page(lines: Int) = Page("p", 595f, 842f, Paper.GRID, (0 until lines).map { i ->
        StrokeBuilder(Tool.PEN, Render.INK_ON_LIGHT, 1.1f).apply { add(100f, 100f + 20f * i, 0.5f, 0f); add(300f, 100f + 20f * i, 0.5f, 10f) }.build()
    })
    private fun at(p: Page, index: Int = 0) = ShowRule.Shown("nb", index, 3, p)

    private fun pass(seconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        cloud.awaitUploads()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun uploads() = drive.requests.count { it.path.startsWith("/upload/") }
    private fun connect() = prefs.edit().putBoolean(CloudNow.CONNECTED, true).apply()

    @Test fun notConnectedNothingGoesUp() {
        cloud.changed(at(page(1)), label)
        pass(60)
        cloud.leaving(); pass(1)
        assertEquals(CloudNow.State.OFF, cloud.state)
        assertTrue(drive.requests.isEmpty())
    }

    @Test fun writingGoesUpTwentySecondsAfterTheLastChangeAsAPicture() {
        connect()
        cloud.changed(at(page(1)), label)
        assertEquals(CloudNow.State.WAITING, cloud.state)
        pass(19)
        assertEquals("not before 20 s", 0, uploads())
        pass(2)
        assertEquals(1, uploads())
        assertEquals(CloudNow.State.DONE, cloud.state)
        val png = drive.files.values.single { it.name == "ahora.png" }.content
        val image = BitmapFactory.decodeByteArray(png, 0, png.size)
        assertEquals("a picture of the page", 1000, image.width)
        // One line near the top: the blank rest of the A4 is left out (a whole page is ~1470 px).
        assertTrue("cut below the writing: ${image.height}", image.height < 400)
        pass(600)
        assertEquals("nothing new, nothing more", 1, uploads())
    }

    @Test fun offlineItWaitsForTheNextMomentAndLeavingTriesAgain() {
        connect()
        drive.fail = true
        cloud.changed(at(page(1)), label)
        pass(21)
        assertEquals(CloudNow.State.OFFLINE, cloud.state)
        val tried = drive.requests.size
        pass(3600)
        assertEquals("never retries by itself", tried, drive.requests.size)
        drive.fail = false
        cloud.leaving(); pass(1)
        assertEquals(CloudNow.State.DONE, cloud.state)
    }

    @Test fun aPermissionTakenBackDisconnects() {
        connect()
        token = Access.Token.Connect
        cloud.changed(at(page(1)), label)
        pass(21)
        assertFalse(cloud.connected)
        assertEquals(CloudNow.State.OFF, cloud.state)
    }

    @Test fun turningOffStopsTurningOnSendsThePageInView() {
        connect()
        cloud.setOn(false)
        cloud.changed(at(page(2)), label)
        pass(30)
        assertEquals(0, uploads())
        cloud.setOn(true); pass(1)
        assertEquals(1, uploads())
    }

    @Test fun aTapSendsThePageNowWithoutWaitingAndNothingMoreAfter() {
        connect()
        cloud.changed(at(page(1)), label)
        pass(3)
        assertEquals(0, uploads())
        assertTrue(cloud.sendNow(at(page(1)), label)); pass(1)
        assertEquals("up at once, not 20 s after", 1, uploads())
        assertEquals(CloudNow.State.DONE, cloud.state)
        pass(60)
        assertEquals("the 20 s wait was dropped, not sent again", 1, uploads())
        assertTrue("unchanged, a tap still sends it", cloud.sendNow(at(page(1)), label)); pass(1)
        assertEquals(2, uploads())
    }

    @Test fun aTapThatFailsSaysSoInsteadOfLookingDone() {
        connect()
        drive.fail = true
        // Just opened: nothing written or turned yet, the tap gives the page.
        cloud.sendNow(at(page(1)), label); pass(1)
        assertEquals(CloudNow.State.OFFLINE, cloud.state)
        val tried = drive.requests.size
        pass(3600)
        assertEquals("never retries by itself", tried, drive.requests.size)
    }

    @Test fun aTapDoesNothingWhileOffOrNotConnected() {
        assertFalse(cloud.sendNow(at(page(1)), label))
        connect(); cloud.setOn(false)
        assertFalse(cloud.sendNow(at(page(1)), label)); pass(1)
        assertEquals(0, uploads())
    }

    // --- in the writing screen ----------------------------------------------------------------

    private fun find(view: View, text: String): View? {
        if (view is TextView && view.text.toString() == text) return view
        if (view.contentDescription?.toString() == text) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), text)?.let { return it }
        return null
    }

    @Test fun theCloudInTheTopBarOpensTheCardToConnect() {
        WriteActivity.lowLatency = false
        val screen = Robolectric.buildActivity(WriteActivity::class.java).setup().get()
        val button = find(screen.window.decorView, Strings.CLOUD_TITLE)
        assertNotNull("the cloud is in the top bar", button)
        assertEquals("looks off until connected", CloudPanel.look(CloudNow.State.OFF), CloudPanel.look(screen.cloud.state))
        button!!.performClick()
        assertTrue(screen.cloudPanel.open)
        assertNotNull(find(screen.cloudPanel.layer, Strings.CLOUD_CONNECT))
    }

    @Test fun connectedATapSendsAndHoldingOpensTheCard() {
        connect()
        WriteActivity.lowLatency = false
        val screen = Robolectric.buildActivity(WriteActivity::class.java).setup().get()
        find(screen.window.decorView, Strings.CLOUD_TITLE)!!.performClick()
        assertFalse("a tap sends, no card in the way", screen.cloudPanel.open)
        find(screen.window.decorView, Strings.CLOUD_TITLE)!!.performLongClick()
        assertTrue(screen.cloudPanel.open)
        assertNotNull("the card says how", find(screen.cloudPanel.layer, Strings.CLOUD_TAP))
    }
}
