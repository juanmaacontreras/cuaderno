package cuaderno.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The connector's messages, as the server (server/src/mesa.js) sends and reads them. */
class LiveTest {
    @Test fun aLookForTheOpenPageOrAnother() {
        val open = Live.parse("""{"t":"ver","id":"a1","pagina":null,"zona":"pagina"}""") as Live.Request.Look
        assertEquals("a1", open.id); assertNull(open.page); assertEquals(false, open.recent)
        val other = Live.parse("""{"t":"ver","id":"a2","pagina":3,"zona":"ultimo"}""") as Live.Request.Look
        assertEquals(3, other.page); assertTrue(other.recent)
    }

    @Test fun aWriteIsADeliveryAsTheAppReadsThem() {
        val w = Live.parse("""{"t":"escribir","id":"conector-20261204-101500-ab12","entrega":{"cuaderno":1,"id":"conector-20261204-101500-ab12",
            "page":7,"marks":[{"kind":"ring","x":380,"y":480,"width":108,"height":38}],"image":{"width":1000,"top":-400},"notebook":"nb-1"}}""") as Live.Request.Write
        assertEquals("conector-20261204-101500-ab12", w.delivery.id)
        assertEquals(7, w.delivery.page)
        assertEquals(1, w.delivery.marks.size)
        assertEquals(-400f, w.delivery.imageTop, 0f)
        assertEquals("nb-1", w.notebook)
    }

    @Test fun whatCannotBeTakenIsAnsweredNotDropped() {
        val bad = Live.parse("""{"t":"escribir","id":"x1","entrega":{"cuaderno":9,"page":1}}""")
        assertTrue(bad is Live.Request.Bad)
        assertTrue(Live.parse("""{"t":"bailar","id":"x2"}""") is Live.Request.Bad)
        assertNull(Live.parse("pong"))
        assertNull(Live.parse("""{"t":"ver"}"""))
    }

    @Test fun answers() {
        val a = Json.parseToJsonElement(Live.answer("a1", "Circuitos · pág. 4", byteArrayOf(1, 2, 3), "nb-1")).jsonObject
        assertEquals("a1", a["id"]!!.jsonPrimitive.content)
        assertEquals("AQID", a["png"]!!.jsonPrimitive.content)
        assertEquals("nb-1", a["cuaderno"]!!.jsonPrimitive.content)
        val later = Json.parseToJsonElement(Live.later("d1", "Ese cuaderno no está abierto")).jsonObject
        assertTrue(later["espera"]!!.jsonPrimitive.boolean)
        assertEquals("no", Json.parseToJsonElement(Live.refuse("d2", "no")).jsonObject["error"]!!.jsonPrimitive.content)
    }

    @Test fun reconnectingSlowsDownToOnceAMinute() {
        assertEquals(2_000L, Live.retryAfter(1))
        assertTrue((1..10).map { Live.retryAfter(it) }.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(60_000L, Live.retryAfter(50))
    }

    @Test fun theLinkingLink() {
        assertEquals("https://c.x.workers.dev" to "481923", Live.link("cuaderno://vincular?servidor=https%3A%2F%2Fc.x.workers.dev&codigo=481923"))
        assertEquals("https://c.x.workers.dev" to "000123", Live.link("intent://vincular?servidor=https%3A%2F%2Fc.x.workers.dev%2F&codigo=000123#Intent;scheme=cuaderno;end"))
        assertNull(Live.link("cuaderno://vincular?servidor=https%3A%2F%2Fc&codigo=12"))
        assertNull(Live.link("cuaderno://vincular?servidor=javascript%3Aalert(1)&codigo=123456"))
        assertNull(Live.link("https://evil/vincular?servidor=https%3A%2F%2Fc&codigo=123456"))
    }

    private fun stroke(y0: Float, y1: Float) = StrokeBuilder(Tool.PEN, 0, 2f).apply { add(100f, y0, 0.5f, 0f); add(200f, y1, 0.5f, 10f) }.build()

    @Test fun lastWrittenIsABandAboveTheLastStrokes() {
        val early = (0 until 20).map { stroke(60f + it * 10f, 70f + it * 10f) }
        val late = (0 until Reading.RECENT).map { stroke(600f + it * 5f, 610f + it * 5f) }
        val p = Page("p", 595f, 842f, Paper.GRID, early + late)
        val top = Reading.recent(p)
        assertTrue("starts above the last strokes: $top", top < 600f - 2f)
        assertTrue("leaves the early ones out: $top", top > 300f)
    }

    @Test fun lastWrittenNearTheTopIsTheWholePage() {
        assertEquals(0f, Reading.recent(Page("p", 595f, 842f, Paper.GRID, listOf(stroke(100f, 120f)))), 0f)
        assertEquals(0f, Reading.recent(Page("p", 595f, 842f, Paper.GRID, emptyList())), 0f)
    }
}
