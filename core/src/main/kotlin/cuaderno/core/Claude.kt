package cuaderno.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * One thing Claude wrote on a page (phase 7), in page points. [CHECK] and [CROSS] are centred
 * on [x], [y], [size] across; [RING] and [BOX] go round the box [x], [y], [width], [height];
 * [NOTE] is [text] starting at [x], [y] (its baseline), with an arrow to [toX], [toY] when
 * there is one. Immutable.
 */
class Mark(
    val kind: Kind,
    val x: Float,
    val y: Float,
    val width: Float = 0f,
    val height: Float = 0f,
    val text: String = "",
    val toX: Float? = null,
    val toY: Float? = null,
) {
    enum class Kind(val code: String) {
        CHECK("check"), CROSS("cross"), RING("ring"), BOX("box"), NOTE("note");

        companion object {
            fun of(code: String) = entries.firstOrNull { it.code == code } ?: throw FormatException("unknown mark '$code'")
        }
    }

    /** A check or a cross: how wide it is drawn. */
    val size: Float get() = if (width > 0f) width else SIZE

    fun json(): JsonObject = buildJsonObject {
        put("kind", kind.code)
        put("x", x); put("y", y)
        if (width != 0f) put("width", width)
        if (height != 0f) put("height", height)
        if (text.isNotEmpty()) put("text", text)
        if (toX != null && toY != null) { put("toX", toX); put("toY", toY) }
    }

    override fun equals(other: Any?) = other is Mark && kind == other.kind && x == other.x && y == other.y &&
        width == other.width && height == other.height && text == other.text && toX == other.toX && toY == other.toY

    override fun hashCode() = (kind.hashCode() * 31 + x.hashCode()) * 31 + y.hashCode()

    companion object {
        /** A check's or a cross's width when the delivery does not say: about a written character. */
        const val SIZE = 14f
        /** A note's text, in points: as tall as his writing on the grid. */
        const val TEXT = 11f
        /** The longest note: a short correction, not an explanation. */
        const val LONGEST = 140

        fun of(o: JsonObject): Mark {
            val kind = Kind.of(o.getValue("kind").jsonPrimitive.content)
            val text = o["text"]?.jsonPrimitive?.content ?: ""
            if (kind == Kind.NOTE && text.isBlank()) throw FormatException("a note without text")
            val toX = o["toX"]?.jsonPrimitive?.floatOrNull
            val toY = o["toY"]?.jsonPrimitive?.floatOrNull
            return Mark(kind, o.getValue("x").jsonPrimitive.float, o.getValue("y").jsonPrimitive.float,
                o["width"]?.jsonPrimitive?.float ?: 0f, o["height"]?.jsonPrimitive?.float ?: 0f,
                text.take(LONGEST), if (toY == null) null else toX, if (toX == null) null else toY)
        }
    }
}

/**
 * What Claude sends to a notebook (phase 7): marks for one page, a statement to solve on a
 * new page, or both. Claude writes one as a `.json` file in the notebook's folder in the Drive,
 * under `claude/` (docs/format.md, "Claude's deliveries"); the app takes each in once.
 *
 * Positions are pixels of the picture of the page Claude saw (`ahora.png` or `paginas/NNN.png`:
 * [imageWidth] wide, the page starting [imageTop] pixels down, under the caption), so Claude
 * places a mark where it sees the writing without knowing anything about points.
 */
class Delivery(
    val id: String,
    /** The page the marks go on, from 1, as the picture's caption counts. */
    val page: Int?,
    val marks: List<Mark>,
    val statement: Statement?,
    val imageWidth: Float = WIDTH,
    val imageTop: Float = TOP,
) {
    /** A statement as a picture ([image] names a PNG beside the delivery) on a new page after page [after] (from 1; 0 first). */
    class Statement(val image: String, val after: Int?, val title: String)

    companion object {
        /** The picture the app uploads for Claude (`NowImage`): 1000 pixels wide, a 56-pixel caption on top. */
        const val WIDTH = 1000f
        const val TOP = 56f
        /** The newest delivery this version reads. */
        const val VERSION = 1
        private val ID = Regex("[A-Za-z0-9_.-]{1,96}")
        private val IMAGE = Regex("[A-Za-z0-9_.-]{1,96}\\.png")

        /** A delivery from its file: [name] is the file's name, the id when the file gives none. */
        fun parse(name: String, text: String): Delivery {
            try {
                val o = Json.parseToJsonElement(text).jsonObject
                val version = o["cuaderno"]?.jsonPrimitive?.intOrNull ?: 1
                if (version > VERSION) throw FormatException("delivery version $version, this app reads up to $VERSION")
                val id = o["id"]?.jsonPrimitive?.content ?: name.removeSuffix(".json")
                if (!ID.matches(id)) throw FormatException("bad delivery id '$id'")
                val image = o["image"]?.jsonObject
                val width = image?.get("width")?.jsonPrimitive?.float ?: WIDTH
                if (width <= 0f) throw FormatException("bad picture width $width")
                val statement = o["statement"]?.jsonObject?.let { s ->
                    val file = s.getValue("image").jsonPrimitive.content
                    if (!IMAGE.matches(file)) throw FormatException("bad statement picture '$file'")
                    Statement(file, s["after"]?.jsonPrimitive?.int, s["title"]?.jsonPrimitive?.content ?: "")
                }
                val marks = o["marks"]?.jsonArray?.map { Mark.of(it.jsonObject) } ?: emptyList()
                val page = o["page"]?.jsonPrimitive?.int
                if (marks.isNotEmpty() && page == null) throw FormatException("marks without a page")
                return Delivery(id, page, marks, statement, width, image?.get("top")?.jsonPrimitive?.float ?: TOP)
            } catch (e: FormatException) {
                throw e
            } catch (e: Exception) {
                throw FormatException("unreadable delivery: ${e.message}")
            }
        }

        /** A PNG's size in pixels, from its header; null when [bytes] is not a PNG. */
        fun pngSize(bytes: ByteArray): Pair<Int, Int>? {
            val signature = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
            if (bytes.size < 24 || !bytes.copyOfRange(0, 8).contentEquals(signature)) return null
            fun int(at: Int) = (bytes[at].toInt() and 0xff shl 24) or (bytes[at + 1].toInt() and 0xff shl 16) or
                (bytes[at + 2].toInt() and 0xff shl 8) or (bytes[at + 3].toInt() and 0xff)
            val w = int(16); val h = int(20)
            return if (w > 0 && h > 0) w to h else null
        }
    }

    /** [m] moved from the picture's pixels onto [page], in points. */
    fun onPage(m: Mark, page: Page): Mark {
        val k = page.width / imageWidth
        fun x(v: Float) = v * k
        fun y(v: Float) = (v - imageTop) * k
        return Mark(m.kind, x(m.x), y(m.y), m.width * k, m.height * k, m.text,
            m.toX?.let { x(it) }, m.toY?.let { y(it) })
    }
}

/** What taking a delivery in changed: the page marked and the page added (from 0), and how many marks. */
class Received(val marked: Int?, val marks: Int, val added: Int?)
