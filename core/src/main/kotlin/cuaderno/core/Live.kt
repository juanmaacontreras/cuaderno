package cuaderno.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.Base64

/**
 * The connector's messages between the server and the tablet (docs/conector.md, "Tablet
 * protocol"): what Claude asks, and the tablet's answers. Plain Kotlin, no socket here.
 */
object Live {
    /** The keep-alive: sent every [PING_EVERY] ms while connected; the server answers "pong". */
    const val PING = "ping"
    const val PING_EVERY = 60_000L

    sealed class Request(val id: String) {
        /** Claude wants to see a page: [page] from 1 (null: the open one); [recent], only what was written last. */
        class Look(id: String, val page: Int?, val recent: Boolean) : Request(id)
        /** Claude's marks, for the notebook [notebook] (its id; null: the open one). */
        class Write(id: String, val delivery: Delivery, val notebook: String?) : Request(id)
        /** Something the tablet cannot take: answered with [why], so Claude is told. */
        class Bad(id: String, val why: String) : Request(id)
    }

    /** A message from the server, or null when it is not one ("pong", or no id). */
    fun parse(text: String): Request? {
        val o = try { Json.parseToJsonElement(text).jsonObject } catch (e: Exception) { return null }
        val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return null
        return when (o["t"]?.jsonPrimitive?.contentOrNull) {
            "ver" -> Request.Look(id, o["pagina"]?.jsonPrimitive?.intOrNull, o["zona"]?.jsonPrimitive?.contentOrNull == "ultimo")
            "escribir" -> {
                val entrega = o["entrega"] as? JsonObject ?: return Request.Bad(id, "Sin entrega")
                try {
                    Request.Write(id, Delivery.parse(id, entrega.toString()), entrega["notebook"]?.jsonPrimitive?.contentOrNull)
                } catch (e: FormatException) {
                    Request.Bad(id, "La tablet no pudo leer las marcas: ${e.message}")
                }
            }
            else -> Request.Bad(id, "La tablet no conoce ese pedido: actualizá Cuaderno")
        }
    }

    /** A page, or a delivery taken: [text] for Claude, the picture, and the notebook it was. */
    fun answer(id: String, text: String, png: ByteArray? = null, notebook: String? = null): String = buildJsonObject {
        put("id", id)
        put("texto", text)
        if (png != null) put("png", Base64.getEncoder().encodeToString(png))
        if (notebook != null) put("cuaderno", notebook)
    }.toString()

    /** Refused: Claude is told [why]; a delivery refused is not tried again. */
    fun refuse(id: String, why: String): String = buildJsonObject { put("id", id); put("error", why) }.toString()

    /** A delivery for a notebook that is not open: Claude is told [text], and the server keeps it for later. */
    fun later(id: String, text: String): String = buildJsonObject { put("id", id); put("texto", text); put("espera", true) }.toString()

    /** Waits before reconnecting after [failures] failed tries in a row: quick at first, then once a minute. */
    fun retryAfter(failures: Int): Long = when {
        failures <= 1 -> 2_000L
        failures == 2 -> 5_000L
        failures == 3 -> 15_000L
        failures == 4 -> 30_000L
        else -> 60_000L
    }

    /** A linking link (`cuaderno://vincular?servidor=…&codigo=…`): the server and the code, or null. */
    fun link(uri: String): Pair<String, String>? {
        if (!uri.startsWith("cuaderno://vincular?") && !uri.startsWith("intent://vincular?")) return null
        val query = uri.substringAfter('?').substringBefore('#')
        val values = query.split('&').mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq < 0) null else part.substring(0, eq) to java.net.URLDecoder.decode(part.substring(eq + 1), "UTF-8")
        }.toMap()
        val server = values["servidor"]?.trimEnd('/') ?: return null
        val code = values["codigo"] ?: return null
        if (!server.startsWith("https://") && !server.startsWith("http://")) return null
        if (!Regex("\\d{6}").matches(code)) return null
        return server to code
    }
}
