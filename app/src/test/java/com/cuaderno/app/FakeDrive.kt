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
 * Just enough of Google Drive's API, on this machine, to check what Cuaderno sends: files and
 * folders by id with their parent and `appProperties`, search (name, parent, folder type, mark,
 * trashed), metadata create and update (name, trashed, add and remove parents), multipart
 * create, content replace (POST with the PATCH override), download, the account's address.
 * [fail] makes every answer an error, as a broken connection would; [failAfter] lets that many
 * requests through first.
 */
class FakeDrive : AutoCloseable {
    class Request(val method: String, val path: String, val query: String, val override: String?, val body: ByteArray, val auth: String?)

    class F(var name: String, var parent: String?, var content: ByteArray, val folder: Boolean = false,
            val props: Map<String, String> = emptyMap(), var trashed: Boolean = false)

    val requests = mutableListOf<Request>()
    /** id → file. A parent of null is the top of "Mi unidad". */
    val files = linkedMapOf<String, F>()
    var fail = false
    var failAfter = Int.MAX_VALUE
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
        val query = target.substringAfter('?', "")
        val req = Request(method, path, query, headers["x-http-method-override"], body, headers["authorization"])
        val count = synchronized(requests) { requests.add(req); requests.size }
        val (status, answer) = if (fail || count > failAfter) 500 to "{}".toByteArray() else synchronized(files) { answer(req) }
        val out = socket.getOutputStream()
        out.write("HTTP/1.1 $status X\r\nContent-Type: application/json\r\nContent-Length: ${answer.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(answer)
        out.flush()
    }

    val base = "http://127.0.0.1:${server.localPort}"

    /** The children of [parent] (null: the top), by name. */
    fun inFolder(parent: String?) = files.filter { it.value.parent == parent && !it.value.trashed }
    fun child(parent: String?, name: String) = inFolder(parent).entries.single { it.value.name == name }.key

    private fun param(query: String, key: String) = query.split('&').firstOrNull { it.startsWith("$key=") }
        ?.substringAfter('=')?.let { URLDecoder.decode(it, "UTF-8") }

    private fun quoted(text: String, key: String) =
        Regex("\"$key\":\"((?:[^\"\\\\]|\\\\.)*)\"").find(text)?.groupValues?.get(1)?.replace("\\\"", "\"")?.replace("\\\\", "\\")

    private fun lit(s: String) = s.replace("\\'", "'").replace("\\\\", "\\")

    private fun json(id: String, f: F) =
        """{"id":"$id","name":"${f.name.replace("\\", "\\\\").replace("\"", "\\\"")}","parents":["${f.parent ?: "root"}"],"trashed":${f.trashed},""" +
            """"mimeType":"${if (f.folder) "application/vnd.google-apps.folder" else "application/octet-stream"}"""" +
            (if (f.props.isEmpty()) "" else ""","appProperties":{${f.props.entries.joinToString(",") { "\"${it.key}\":\"${it.value}\"" }}}""") + "}"

    private fun answer(r: Request): Pair<Int, ByteArray> {
        val (status, text) = answerText(r) ?: return 200 to files.getValue(r.path.substringAfterLast('/')).content
        return status to text.toByteArray()
    }

    private fun answerText(r: Request): Pair<Int, String>? = when {
        r.path == "/drive/v3/about" -> 200 to """{"user":{"emailAddress":"cuenta@gmail.com"}}"""
        r.path == "/drive/v3/files" && r.method == "GET" -> {
            val q = param(r.query, "q") ?: ""
            val name = Regex("name = '((?:[^'\\\\]|\\\\.)*)'").find(q)?.groupValues?.get(1)?.let { lit(it) }
            val parent = Regex("'((?:[^'\\\\]|\\\\.)*)' in parents").find(q)?.groupValues?.get(1)?.let { lit(it) }
            val mark = Regex("key='([^']+)' and value='((?:[^'\\\\]|\\\\.)*)'").find(q)?.groupValues
            val hits = files.filter { (_, f) ->
                (name == null || f.name == name) && (parent == null || parent == (f.parent ?: "root")) &&
                    (!q.contains("mimeType") || f.folder) && (mark == null || f.props[mark[1]] == lit(mark[2])) &&
                    (!q.contains("trashed = false") || !f.trashed)
            }
            200 to """{"files":[${hits.entries.joinToString(",") { json(it.key, it.value) }}]}"""
        }
        r.path == "/drive/v3/files" && r.method == "POST" -> {
            val text = String(r.body)
            val id = "F${next++}"
            val props = Regex("\"appProperties\":\\{\"([^\"]+)\":\"([^\"]*)\"\\}").find(text)?.groupValues
            files[id] = F(quoted(text, "name")!!, Regex("\"parents\":\\[\"([^\"]+)\"\\]").find(text)?.groupValues?.get(1),
                ByteArray(0), folder = text.contains("google-apps.folder"),
                props = if (props == null) emptyMap() else mapOf(props[1] to props[2]))
            200 to """{"id":"$id"}"""
        }
        r.path.startsWith("/drive/v3/files/") && r.method == "GET" -> {
            val id = r.path.substringAfterLast('/')
            val f = files[id]
            when {
                f == null -> 404 to "{}"
                param(r.query, "alt") == "media" -> null
                else -> 200 to json(id, f)
            }
        }
        r.path.startsWith("/drive/v3/files/") && r.override == "PATCH" -> {
            val id = r.path.substringAfterLast('/')
            val f = files[id]
            if (f == null) 404 to "{}" else {
                val text = String(r.body)
                quoted(text, "name")?.let { f.name = it }
                if (text.contains("\"trashed\":true")) f.trashed = true
                param(r.query, "addParents")?.let { f.parent = it }
                200 to """{"id":"$id"}"""
            }
        }
        r.path == "/upload/drive/v3/files" -> {
            val text = String(r.body, Charsets.ISO_8859_1)
            val metaStart = text.indexOf("\r\n\r\n") + 4
            val meta = text.substring(metaStart, text.indexOf("\r\n--", metaStart))
            val dataStart = text.indexOf("\r\n\r\n", metaStart) + 4
            val end = text.lastIndexOf("\r\n--")
            val parent = Regex("\"parents\":\\[\"([^\"]+)\"\\]").find(meta)!!.groupValues[1]
            val id = "P${next++}"
            files[id] = F(String(quoted(meta, "name")!!.toByteArray(Charsets.ISO_8859_1)), parent, r.body.copyOfRange(dataStart, end))
            200 to """{"id":"$id"}"""
        }
        r.path.startsWith("/upload/drive/v3/files/") && r.override == "PATCH" -> {
            val id = r.path.substringAfterLast('/')
            val f = files[id]
            if (f == null) 404 to "{}" else { f.content = r.body; 200 to """{"id":"$id"}""" }
        }
        else -> 400 to "{}"
    }

    override fun close() = server.close()
}
