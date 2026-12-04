package com.cuaderno.app.cloud

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import cuaderno.core.Live
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Claude, live (docs/conector.md): one socket to the connector while a notebook is open and in
 * front ([start] on resume, [stop] on pause; nothing while the app is away). Claude's requests
 * come in through [onRequest] on the main thread, and the screen answers through the reply it
 * is given. A ping a minute keeps the line open; a dropped line is tried again, slower each
 * time. The pen never waits on any of this: it all happens on OkHttp's threads and in short
 * posts to the main thread.
 */
class ClaudeLive(
    private val prefs: SharedPreferences,
    private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).build(),
) {
    enum class State { UNLINKED, CONNECTING, LIVE, OFFLINE }

    /** Something Claude asked; [reply] sends the answer (any thread). Main thread. */
    var onRequest: (Live.Request, reply: (String) -> Unit) -> Unit = { _, _ -> }
    /** [state] may have changed. Main thread. */
    var onState: () -> Unit = {}

    private val main = Handler(Looper.getMainLooper())
    private var socket: WebSocket? = null
    private var wanted = false
    private var failures = 0
    private var live = false

    val server: String? get() = prefs.getString(SERVER, null)
    private val token: String? get() = prefs.getString(TOKEN, null)
    val linked: Boolean get() = server != null && token != null
    /** When it was linked (wall clock), for the card. */
    val linkedAt: Long get() = prefs.getLong(LINKED_AT, 0L)
    /** The cloud glows and says so when Claude looks (a switch in the card). */
    var showLooks: Boolean
        get() = prefs.getBoolean(SHOW_LOOKS, true)
        set(v) { prefs.edit().putBoolean(SHOW_LOOKS, v).apply() }

    val state: State get() = when {
        !linked -> State.UNLINKED
        live -> State.LIVE
        failures > 0 -> State.OFFLINE
        else -> State.CONNECTING
    }

    private val ping = object : Runnable {
        override fun run() {
            socket?.send(Live.PING)
            main.postDelayed(this, Live.PING_EVERY)
        }
    }
    private val retry = Runnable { connect() }

    fun start() {
        wanted = true
        if (socket == null) connect()
    }

    fun stop() {
        wanted = false
        main.removeCallbacks(retry)
        main.removeCallbacks(ping)
        socket?.close(1000, "Cuaderno en pausa")
        socket = null
        live = false
        failures = 0
        onState()
    }

    private fun connect() {
        main.removeCallbacks(retry)
        val server = server ?: return
        val token = token ?: return
        if (!wanted) return
        val url = server.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/tableta"
        val request = try { Request.Builder().url(url).header("Authorization", "Bearer $token").build() } catch (e: Exception) { return }
        onState()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                main.post {
                    if (socket !== webSocket) return@post
                    live = true; failures = 0
                    main.removeCallbacks(ping); main.postDelayed(ping, Live.PING_EVERY)
                    onState()
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val request = Live.parse(text) ?: return
                main.post {
                    if (socket !== webSocket) return@post
                    onRequest(request) { answer -> webSocket.send(answer) }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, null) }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = dropped(webSocket, code)

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = dropped(webSocket, response?.code ?: 0)
        })
    }

    private fun dropped(which: WebSocket, code: Int) { main.post {
        if (socket !== which) return@post
        socket = null
        live = false
        main.removeCallbacks(ping)
        // 401: this tablet's link was replaced or removed on the server; another tablet took
        // over (4000) or it was linked again (4001): linking again is his to do, not a retry.
        if (code == 401) prefs.edit().remove(TOKEN).apply()
        if (code == 401 || code == 4000 || code == 4001 || !wanted) { failures = 0; onState(); return@post }
        failures++
        main.postDelayed(retry, Live.retryAfter(failures))
        onState()
    } }

    /**
     * Trades [code] for this tablet's token at [server] (from Claude's link); [done] gets null
     * when linked, or what to tell him. Off the main thread; [done] on it.
     */
    fun link(server: String, code: String, done: (String?) -> Unit) {
        thread(name = "cuaderno-link") {
            val problem = try {
                val c = URL("$server/vincular").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10_000; c.readTimeout = 10_000
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(JSONObject().put("codigo", code).toString().toByteArray()) }
                val status = c.responseCode
                val body = (if (status in 200..299) c.inputStream else c.errorStream)?.use { String(it.readBytes()) } ?: ""
                val json = runCatching { JSONObject(body) }.getOrNull()
                val got = json?.optString("token")?.takeIf { it.isNotEmpty() }
                if (status in 200..299 && got != null) {
                    prefs.edit().putString(SERVER, server).putString(TOKEN, got).putLong(LINKED_AT, System.currentTimeMillis()).apply()
                    null
                } else json?.optString("error")?.takeIf { it.isNotEmpty() } ?: com.cuaderno.app.Strings.liveServerSaid(status)
            } catch (e: Exception) {
                com.cuaderno.app.Strings.LIVE_NO_SERVER
            }
            main.post {
                if (problem == null) { socket?.cancel(); socket = null; live = false; failures = 0; if (wanted) connect() }
                onState()
                done(problem)
            }
        }
    }

    /** Forgets the link here; Claude's next link makes a new one. */
    fun unlink() {
        val keepWanted = wanted
        stop()
        wanted = keepWanted
        prefs.edit().remove(TOKEN).remove(SERVER).remove(LINKED_AT).apply()
        onState()
    }

    companion object {
        const val SERVER = "live_server"
        const val TOKEN = "live_token"
        const val LINKED_AT = "live_linked_at"
        const val SHOW_LOOKS = "live_show_looks"
    }
}
