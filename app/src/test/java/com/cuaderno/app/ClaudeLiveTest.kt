package com.cuaderno.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import com.cuaderno.app.cloud.ClaudeLive
import com.juanma.kit.Ui
import cuaderno.core.Document
import cuaderno.core.Notebook
import cuaderno.core.NotebookFile
import cuaderno.core.StrokeBuilder
import cuaderno.core.Tool
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import com.cuaderno.app.page.Render

/**
 * Claude, live (docs/conector.md): the real screen against a stand-in connector. Linking, the
 * socket opened with the tablet's token while a notebook is in front, a page asked and drawn,
 * marks taken into the right notebook only, and the socket closed when leaving.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-mdpi")
class ClaudeLiveTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("cuaderno", Context.MODE_PRIVATE)
    private val server = MockWebServer()
    private val file: File get() = File(context.filesDir, "notebooks/Comu/nb.cuaderno")
    /** The server's side of the socket, and what the tablet sent on it. */
    @Volatile private var socket: WebSocket? = null
    private val got = CopyOnWriteArrayList<String>()
    @Volatile private var closed = false

    @Before fun setUp() {
        prefs.edit().clear().apply()
        WriteActivity.lowLatency = false
        server.start()
    }

    @After fun stop() { server.shutdown() }

    private val base get() = server.url("/").toString().trimEnd('/')

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Lets OkHttp's threads and the main thread run until [what] holds (or fails after 10 s). */
    private fun until(why: String, what: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!what()) {
            if (System.currentTimeMillis() > end) throw AssertionError("timed out: $why")
            idle(); Thread.sleep(20)
        }
    }

    private fun upgrade() = MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) { socket = webSocket }
        override fun onMessage(webSocket: WebSocket, text: String) { got += text }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { closed = true; webSocket.close(1000, null) }
    })

    private fun linked() = prefs.edit().putString(ClaudeLive.SERVER, base).putString(ClaudeLive.TOKEN, "token-de-la-tablet").apply()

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

    private fun answer(n: Int) = JSONObject(got[n])

    @Test fun linkingTradesTheCodeForATokenKeptHere() {
        server.enqueue(MockResponse().setBody("""{"token":"token-largo-de-la-tablet-0123456789"}"""))
        var problem: String? = "not yet"
        ClaudeLive(prefs).link(base, "481923") { problem = it }
        until("linked") { problem != "not yet" }
        assertNull(problem)
        val asked = server.takeRequest()
        assertEquals("/vincular", asked.path)
        assertEquals("481923", JSONObject(asked.body.readUtf8()).getString("codigo"))
        assertEquals("token-largo-de-la-tablet-0123456789", prefs.getString(ClaudeLive.TOKEN, null))
        assertEquals(base, prefs.getString(ClaudeLive.SERVER, null))
        assertEquals(ClaudeLive.State.CONNECTING, ClaudeLive(prefs).state)
    }

    @Test fun aWrongCodeSaysWhyAndLinksNothing() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"Código incorrecto o vencido"}"""))
        var problem: String? = "not yet"
        ClaudeLive(prefs).link(base, "000000") { problem = it }
        until("answered") { problem != "not yet" }
        assertEquals("Código incorrecto o vencido", problem)
        assertFalse(ClaudeLive(prefs).linked)
    }

    @Test fun claudeSeesThePageAsItIsAndMarksIt() {
        linked()
        server.enqueue(upgrade())
        val screen = open()
        until("connected") { socket != null && screen.live.state == ClaudeLive.State.LIVE }
        val hello = server.takeRequest()
        assertEquals("/tableta", hello.path)
        assertEquals("Bearer token-de-la-tablet", hello.getHeader("Authorization"))
        assertTrue("live: no ahora.png uploads just in case", screen.cloud.paused())

        // A page: drawn now, with its caption and its notebook.
        socket!!.send("""{"t":"ver","id":"a1","pagina":null,"zona":"pagina"}""")
        until("page answered") { got.isNotEmpty() }
        val page = answer(0)
        assertEquals("a1", page.getString("id"))
        assertTrue(page.getString("texto"), page.getString("texto").startsWith("Comu · Fase 2 · pág. 1 de 2"))
        assertEquals("nb", page.getString("cuaderno"))
        val png = Base64.getDecoder().decode(page.getString("png"))
        assertEquals("a PNG", 0x89.toByte(), png[0])

        // Marks for this notebook: in purple on page 2, and Claude is told.
        socket!!.send("""{"t":"escribir","id":"conector-1","entrega":{"cuaderno":1,"id":"conector-1","page":2,"notebook":"nb",
            "marks":[{"kind":"check","x":500,"y":400},{"kind":"cross","x":600,"y":500}]}}""")
        until("marks answered") { got.size >= 2 }
        assertEquals("Marcado en la pág. 2 (2 marcas)", answer(1).getString("texto"))
        assertEquals(2, screen.document.pages[1].claude.size)

        // The same again (handed over twice): nothing twice.
        socket!!.send("""{"t":"escribir","id":"conector-1","entrega":{"cuaderno":1,"id":"conector-1","page":2,"notebook":"nb","marks":[{"kind":"check","x":1,"y":1}]}}""")
        until("repeat answered") { got.size >= 3 }
        assertEquals(2, screen.document.pages[1].claude.size)

        // For another notebook: kept for later, nothing lands here.
        socket!!.send("""{"t":"escribir","id":"conector-2","entrega":{"cuaderno":1,"id":"conector-2","page":1,"notebook":"otro","marks":[{"kind":"check","x":1,"y":1}]}}""")
        until("other answered") { got.size >= 4 }
        assertTrue(answer(3).getBoolean("espera"))
        assertTrue(screen.document.pages[0].claude.isEmpty())

        // A page that is not there.
        socket!!.send("""{"t":"ver","id":"a2","pagina":9,"zona":"pagina"}""")
        until("missing page answered") { got.size >= 5 }
        assertTrue(answer(4).has("error"))

        // Leaving the notebook closes the socket.
        screen.live.stop()
        until("closed") { closed }
        assertTrue("still linked: still no ahora.png", screen.cloud.paused())
    }

    @Test fun aLinkTheServerNoLongerKnowsIsForgotten() {
        linked()
        server.enqueue(MockResponse().setResponseCode(401))
        val screen = open()
        until("refused") { !screen.live.linked }
        assertEquals(ClaudeLive.State.UNLINKED, screen.live.state)
        assertNull(prefs.getString(ClaudeLive.TOKEN, null))
        assertFalse("unlinked: ahora.png as before", screen.cloud.paused())
    }

    @Test fun withoutALinkNothingConnects() {
        val screen = open()
        idle()
        assertEquals(ClaudeLive.State.UNLINKED, screen.live.state)
        assertEquals(0, server.requestCount)
        assertFalse(screen.cloud.paused())
    }
}
