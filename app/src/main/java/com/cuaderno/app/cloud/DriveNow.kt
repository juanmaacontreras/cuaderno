package com.cuaderno.app.cloud

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Puts the page being viewed in the Drive as `Cuaderno/ahora.png`, always the same file, so a
 * Claude session finds it by name. With the `drive.file` permission the app sees only what it
 * made, so the folder lives at the top of "Mi unidad". The folder's and the file's ids are
 * remembered ([Ids]); after the first time an upload is one request: the file's new content.
 * Plain HTTP like the kit's Updater, no Drive library. Never on the main thread.
 */
class DriveNow(private val ids: Ids, private val base: String = "https://www.googleapis.com") {
    /** Where the ids are kept between runs (the app's preferences; a map in tests). */
    interface Ids {
        var folder: String?
        var file: String?
    }

    /** Replaces `ahora.png` with [png]. Throws on any failure: the caller keeps it pending. */
    fun put(token: String, png: ByteArray) {
        val known = ids.file
        if (known != null) {
            val status = send("POST", "$base/upload/drive/v3/files/$known?uploadType=media", token,
                "image/png", png, mapOf("X-HTTP-Method-Override" to "PATCH")).first
            if (status in 200..299) return
            // Gone (he deleted it, or the folder): make it again below.
            if (status != 404) throw IOException("Drive answered $status")
            ids.file = null
            ids.folder = null
        }
        val folder = folder(token)
        val found = find(token, "name = '$FILE' and '$folder' in parents and trashed = false")
        if (found != null) {
            ids.file = found
            put(token, png)
            return
        }
        val boundary = "cuaderno-${System.nanoTime()}"
        val meta = """{"name":"$FILE","parents":["$folder"]}"""
        val body = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
            "--$boundary\r\nContent-Type: image/png\r\n\r\n").toByteArray() + png + "\r\n--$boundary--\r\n".toByteArray()
        val (status, answer) = send("POST", "$base/upload/drive/v3/files?uploadType=multipart&fields=id", token,
            "multipart/related; boundary=$boundary", body)
        if (status !in 200..299) throw IOException("Drive answered $status")
        ids.file = id(answer) ?: throw IOException("no id in Drive's answer")
    }

    /** The account's address, to show which one is connected. */
    fun account(token: String): String? {
        val (status, answer) = send("GET", "$base/drive/v3/about?fields=user(emailAddress)", token)
        if (status !in 200..299) return null
        return Regex("\"emailAddress\"\\s*:\\s*\"([^\"]+)\"").find(answer)?.groupValues?.get(1)
    }

    private fun folder(token: String): String {
        ids.folder?.let { return it }
        val found = find(token, "name = '$FOLDER' and mimeType = '$FOLDER_TYPE' and 'root' in parents and trashed = false")
        val id = found ?: run {
            val (status, answer) = send("POST", "$base/drive/v3/files?fields=id", token, "application/json; charset=UTF-8",
                """{"name":"$FOLDER","mimeType":"$FOLDER_TYPE"}""".toByteArray())
            if (status !in 200..299) throw IOException("Drive answered $status")
            id(answer) ?: throw IOException("no id in Drive's answer")
        }
        ids.folder = id
        return id
    }

    private fun find(token: String, query: String): String? {
        val (status, answer) = send("GET", "$base/drive/v3/files?q=${URLEncoder.encode(query, "UTF-8")}&fields=files(id)&spaces=drive", token)
        if (status !in 200..299) throw IOException("Drive answered $status")
        return id(answer)
    }

    private fun id(json: String) = Regex("\"id\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)

    private fun send(method: String, url: String, token: String, type: String? = null, body: ByteArray? = null,
                     headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", type)
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            return status to (stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val FOLDER = "Cuaderno"
        const val FILE = "ahora.png"
        const val FOLDER_TYPE = "application/vnd.google-apps.folder"
        /** Only what the app makes: nothing else of his Drive. */
        const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
