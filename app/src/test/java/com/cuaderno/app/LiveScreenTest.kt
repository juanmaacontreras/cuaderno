package com.cuaderno.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.cuaderno.app.cloud.ClaudeLive
import com.cuaderno.app.cloud.CloudNow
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
import org.junit.Assume.assumeTrue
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
 * The real screens of Claude, live (docs/design/conector-*.png): the card before linking, the
 * card connected, and the cloud glowing as Claude looks. Run by tools/screens.sh.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-xhdpi")
class LiveScreenTest {
    private val out = System.getProperty("cuaderno.screens") ?: ""
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("cuaderno", Context.MODE_PRIVATE)

    private fun find(view: View, text: String): View? {
        if (view.contentDescription?.toString() == text) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), text)?.let { return it }
        return null
    }

    private fun hideUpdate(view: View) {
        if (view is TextView && view.text.startsWith(Strings.UPDATE)) view.visibility = View.GONE
        if (view is ViewGroup) for (i in 0 until view.childCount) hideUpdate(view.getChildAt(i))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun open(): WriteActivity {
        val file = File(context.filesDir, "notebooks/Circuitos II/nb.cuaderno").apply { parentFile!!.mkdirs() }
        val doc = Document(Notebook("nb", "Práctica 3", "2026-12-04T10:00:00-03:00", "2026-12-04T10:00:00-03:00", emptyList()))
        doc.add(0, StrokeBuilder(Tool.PEN, Render.INK_ON_LIGHT, 1.1f).apply { add(80f, 90f, 0.5f, 0f); add(320f, 110f, 0.5f, 10f) }.build())
        NotebookFile.write(file, doc.notebook("2026-12-04T10:00:00-03:00"))
        WriteActivity.lowLatency = false
        return Robolectric.buildActivity(WriteActivity::class.java,
            Intent(context, WriteActivity::class.java).putExtra(WriteActivity.NOTEBOOK, file.path)).setup().get()
    }

    private fun shoot(screen: WriteActivity, name: String, card: Boolean) {
        val view = screen.window.decorView
        hideUpdate(view)
        repeat(2) {
            view.measure(View.MeasureSpec.makeMeasureSpec(2304, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 2304, 1440)
            if (card && it == 0) screen.cloudPanel.show(find(view, Strings.CLOUD_TITLE)!!)
        }
        val bitmap = Bitmap.createBitmap(2304, 1440, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(out).mkdirs()
        File(out, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theCardBeforeLinking() {
        assumeTrue(out.isNotEmpty())
        prefs.edit().clear().putBoolean(CloudNow.CONNECTED, true).putString(CloudNow.ACCOUNT, "cuenta@gmail.com").commit()
        shoot(open(), "conector-real-vincular.png", card = true)
    }

    @Test fun connectedAndClaudeLooking() {
        assumeTrue(out.isNotEmpty())
        val server = MockWebServer()
        var socket: WebSocket? = null
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { socket = webSocket }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
        }))
        server.start()
        try {
            prefs.edit().clear().putBoolean(CloudNow.CONNECTED, true).putString(CloudNow.ACCOUNT, "cuenta@gmail.com")
                .putString(ClaudeLive.SERVER, server.url("/").toString().trimEnd('/')).putString(ClaudeLive.TOKEN, "t")
                .putLong(ClaudeLive.LINKED_AT, System.currentTimeMillis() - 3 * 3600_000L).commit()
            val screen = open()
            val end = System.currentTimeMillis() + 10_000
            while ((socket == null || screen.live.state != ClaudeLive.State.LIVE) && System.currentTimeMillis() < end) { idle(); Thread.sleep(20) }
            shoot(screen, "conector-real-tarjeta.png", card = true)
            screen.cloudPanel.close()
            socket!!.send("""{"t":"ver","id":"a1","pagina":null,"zona":"pagina"}""")
            val until = System.currentTimeMillis() + 3_000
            while (System.currentTimeMillis() < until) { idle(); Thread.sleep(20) }
            shoot(screen, "conector-real-mirando.png", card = false)
            screen.live.stop()
            Thread.sleep(300)
        } finally {
            server.shutdown()
        }
    }
}
