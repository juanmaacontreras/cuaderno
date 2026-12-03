package com.cuaderno.app.cloud

import java.net.HttpURLConnection
import java.net.URL

/**
 * The few bits of Drive's HTTP API that [DriveNow] and [DriveBackup] share: one request, and
 * reading and writing the flat JSON it speaks. Plain HTTP like the kit's Updater, no Drive
 * library and no JSON library (the answers asked for are a handful of fields).
 */
object DriveHttp {
    /** Status and body. PATCH goes as POST with Google's override header (HttpURLConnection has no PATCH). */
    fun send(method: String, url: String, token: String, type: String? = null, body: ByteArray? = null,
             headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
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

    val PATCH = mapOf("X-HTTP-Method-Override" to "PATCH")

    /** The first string value of [key] in [json], unescaped; null when absent. */
    fun field(json: String, key: String): String? =
        Regex("\"$key\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1)?.let { unescape(it) }

    /** The strings of the array [key] in [json] (a file's `parents`). */
    fun strings(json: String, key: String): List<String> {
        val inside = Regex("\"$key\"\\s*:\\s*\\[([^\\]]*)\\]").find(json)?.groupValues?.get(1) ?: return emptyList()
        return Regex("\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(inside).map { unescape(it.groupValues[1]) }.toList()
    }

    /** Each object of a `files` list, as its own text. */
    fun files(json: String): List<String> = Regex("\\{[^{}]*\\}").findAll(json.substringAfter("\"files\"", "")).map { it.value }.toList()

    /** [s] as a JSON string, quotes included. */
    fun quote(s: String): String = buildString {
        append('"')
        for (c in s) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }

    /** [s] inside single quotes of a Drive search. */
    fun literal(s: String) = "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'"

    private fun unescape(s: String): String {
        if ('\\' !in s) return s
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c != '\\' || i + 1 >= s.length) { out.append(c); i++; continue }
            when (val e = s[i + 1]) {
                'u' -> { out.append(s.substring(i + 2, i + 6).toInt(16).toChar()); i += 6; continue }
                'n' -> out.append('\n'); 't' -> out.append('\t'); 'r' -> out.append('\r')
                'b' -> out.append('\b'); 'f' -> out.append('\u000c')
                else -> out.append(e)
            }
            i += 2
        }
        return out.toString()
    }
}
