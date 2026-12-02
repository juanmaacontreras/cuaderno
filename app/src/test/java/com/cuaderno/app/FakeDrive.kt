package com.cuaderno.app

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * Just enough of Google Drive's API, on this machine, to check what Cuaderno sends: folders and
 * files by id, search by name, multipart create, content replace (POST with the PATCH override),
 * the account's address. [fail] makes every answer an error, as a broken connection would.
 */
class FakeDrive : AutoCloseable {
    class Request(val method: String, val path: String, val query: String, val override: String?, val body: ByteArray, val auth: String?)

    val requests = mutableListOf<Request>()
    /** id → (name, parent, content). */
    val files = linkedMapOf<String, Triple<String, String?, ByteArray>>()
    var fail = false
    private var next = 1

    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())

    init {
        thread(isDaemon = true, name = "fake-drive") {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (e: IOException) { break }
                socket.use { serve(it) }
            }
        }
    }

    /** One HTTP/1.1 request, read by hand: the line, the headers, Content-Length bytes of body. */
    private fun serve(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        fun line(): String {
            val out = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b < 0 || b == '\n'.code) break
                if (b != '\r'.code) out.write(b)
            }
            return out.toString("ISO-8859-1")
        }
        val (method, target) = line().split(" ").let { it[0] to it[1] }
        val headers = HashMap<String, String>()
        while (true) {
            val h = line()
            if (h.isEmpty()) break
            val i = h.indexOf(':')
            if (i > 0) headers[h.substring(0, i).trim().lowercase()] = h.substring(i + 1).trim()
        }
        val length = headers["content-length"]?.toInt() ?: 0
        val body = ByteArray(length)
        var read = 0
        while (read < length) { val n = input.read(body, read, length - read); if (n < 0) break; read += n }
        val path = target.substringBefore('?')
        val query = URLDecoder.decode(target.substringAfter('?', ""), "UTF-8")
        val req = Request(method, path, query, headers["x-http-method-override"], body, headers["authorization"])
        synchronized(requests) { requests.add(req) }
        val (status, answer) = if (fail) 500 to "{}" else synchronized(files) { answer(req) }
        val bytes = answer.toByteArray()
        val out = socket.getOutputStream()
        out.write("HTTP/1.1 $status X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(bytes)
        out.flush()
    }

    val base = "http://127.0.0.1:${server.localPort}"

    private fun answer(r: Request): Pair<Int, String> = when {
        r.path == "/drive/v3/about" -> 200 to """{"user":{"emailAddress":"cuenta@gmail.com"}}"""
        r.path == "/drive/v3/files" && r.method == "GET" -> {
            val name = Regex("name = '([^']+)'").find(r.query)?.groupValues?.get(1)
            val parent = Regex("'([^']+)' in parents").find(r.query)?.groupValues?.get(1)
            val hit = files.entries.firstOrNull { (_, f) -> f.first == name && (parent == null || parent == (f.second ?: "root")) }
            200 to (if (hit == null) """{"files":[]}""" else """{"files":[{"id":"${hit.key}"}]}""")
        }
        r.path == "/drive/v3/files" && r.method == "POST" -> {
            val name = Regex("\"name\":\"([^\"]+)\"").find(String(r.body))!!.groupValues[1]
            val id = "F${next++}"
            files[id] = Triple(name, null, ByteArray(0))
            200 to """{"id":"$id"}"""
        }
        r.path == "/upload/drive/v3/files" -> {
            val text = String(r.body, Charsets.ISO_8859_1)
            val parent = Regex("\"parents\":\\[\"([^\"]+)\"\\]").find(text)!!.groupValues[1]
            val start = text.indexOf("Content-Type: image/png\r\n\r\n") + "Content-Type: image/png\r\n\r\n".length
            val end = text.lastIndexOf("\r\n--")
            val id = "P${next++}"
            files[id] = Triple("ahora.png", parent, r.body.copyOfRange(start, end))
            200 to """{"id":"$id"}"""
        }
        r.path.startsWith("/upload/drive/v3/files/") && r.override == "PATCH" -> {
            val id = r.path.substringAfterLast('/')
            val f = files[id]
            if (f == null) 404 to "{}" else { files[id] = Triple(f.first, f.second, r.body); 200 to """{"id":"$id"}""" }
        }
        else -> 400 to "{}"
    }

    override fun close() = server.close()
}
