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
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import kotlin.concurrent.thread
import com.cuaderno.app.page.Render

/**
 * The real screen against the real connector (`wrangler dev`, server/), as Claude uses it:
 * Claude asks for a link, the tablet links, Claude sees the page and marks it. Runs only from
 * `tools/live-check.sh`, which starts the server; skipped otherwise.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-mdpi")
class LiveServerTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("cuaderno", Context.MODE_PRIVATE)
    private val target = System.getProperty("cuaderno.live").orEmpty()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun <T> waitFor(why: String, what: () -> T?): T {
        val end = System.currentTimeMillis() + 20_000
        while (true) {
            what()?.let { return it }
            if (System.currentTimeMillis() > end) throw AssertionError("timed out: $why")
            idle(); Thread.sleep(20)
        }
    }

    /** A tool call as Claude makes it; off the main thread, which must keep running to answer. */
    private fun claude(server: String, key: String, tool: String, args: String): JSONObject {
        var answer: JSONObject? = null
        thread {
            val c = URL("$server/mcp").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer $key")
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"$tool","arguments":$args}}""".toByteArray()) }
            answer = JSONObject(c.inputStream.use { String(it.readBytes()) }).getJSONObject("result")
        }
        return waitFor("$tool answered") { answer }
    }

    @Test fun claudeSeesAndMarksThroughTheRealServer() {
        assumeTrue("only from tools/live-check.sh", target.contains('|'))
        val (server, key) = target.split('|', limit = 2)
        prefs.edit().clear().apply()
        WriteActivity.lowLatency = false

        // Claude gives the link; the tablet trades its code.
        val text = claude(server, key, "vincular_tablet", "{}").getJSONArray("content").getJSONObject(0).getString("text")
        val code = Regex("/vincular/(\\d{6})").find(text)!!.groupValues[1]
        var problem: String? = "not yet"
        ClaudeLive(prefs).link(server, code) { problem = it }
        waitFor("linked") { problem.takeIf { it != "not yet" } ?: if (problem == null) Unit else null }
        assertEquals(null, problem)

        val file = File(context.filesDir, "notebooks/Circuitos/nb.cuaderno").apply { parentFile!!.mkdirs() }
        val doc = Document(Notebook("nb", "Práctica 3", "2026-12-04T10:00:00-03:00", "2026-12-04T10:00:00-03:00", emptyList()))
        doc.addPage()
        for (i in 0..1) doc.add(i, StrokeBuilder(Tool.PEN, Render.INK_ON_LIGHT, 1.1f).apply { add(100f, 100f, 0.5f, 0f); add(300f, 140f, 0.5f, 10f) }.build())
        NotebookFile.write(file, doc.notebook("2026-12-04T10:00:00-03:00"))
        val screen = Robolectric.buildActivity(WriteActivity::class.java,
            Intent(context, WriteActivity::class.java).putExtra(WriteActivity.NOTEBOOK, file.path)).setup().get()
        waitFor("connected") { if (screen.live.state == ClaudeLive.State.LIVE) Unit else null }

        val t0 = System.nanoTime()
        val page = claude(server, key, "ver_pagina", "{}").getJSONArray("content")
        val ms = (System.nanoTime() - t0) / 1_000_000
        val caption = page.getJSONObject(0).getString("text")
        assertTrue(caption, caption.startsWith("Circuitos · Práctica 3 · pág. 1 de 2"))
        assertEquals("image", page.getJSONObject(1).getString("type"))
        val png = Base64.getDecoder().decode(page.getJSONObject(1).getString("data"))
        assertEquals(0x89.toByte(), png[0])

        val marked = claude(server, key, "escribir", """{"pagina":2,"marcas":[{"kind":"ring","x":200,"y":140,"width":220,"height":60}]}""")
        assertEquals("Marcado en la pág. 2 (1 marca)", marked.getJSONArray("content").getJSONObject(0).getString("text"))
        assertEquals(1, screen.document.pages[1].claude.size)
        println("live check ok · ver_pagina ${ms} ms (Robolectric drawing included) · picture ${png.size / 1024} KB")
        screen.live.stop()
    }
}
