package com.cuaderno.app.cloud

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.cuaderno.app.page.Thumbnail
import cuaderno.core.Page
import cuaderno.core.Reading
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The picture Claude gets: the page on light paper (easiest to read, whatever paper he writes
 * on), [WIDTH] pixels wide, under a line naming it ("Circuitos · Teoría · pág. 4 de 6 · mar
 * 1/12 21:03"). A PDF page comes with the PDF under the ink, as in the pages panel.
 * Off the main thread.
 */
object NowImage {
    const val WIDTH = 1000
    /** After the caption of a picture that stops where the writing does. */
    const val BLANK = "abajo, en blanco"
    private const val HEAD = 56

    fun caption(subject: String?, title: String, index: Int, total: Int, at: Date): String {
        val whenText = SimpleDateFormat("EEE d/M HH:mm", Locale("es", "AR")).format(at).replace(".", "")
        return listOfNotNull(subject, title, "pág. ${index + 1} de $total", whenText).joinToString(" · ")
    }

    /**
     * The page from its top down to the last thing written ([Reading.bottom]): Claude pays for
     * every pixel it reads, and blank paper tells it nothing. When something is left out the
     * caption says the rest is blank, so the picture is not taken for one cut short.
     */
    fun png(page: Page, caption: String): ByteArray = shot(page, caption).png

    /** A picture and where the page starts in it, in its pixels (Claude's marks are measured from there). */
    class Shot(val png: ByteArray, val top: Int)

    /**
     * Like [png], starting [from] points down the page ([Reading.recent], the connector's "lo
     * último"): the strip pays for itself, and [Shot.top] (above the picture's top when cut,
     * so negative) tells Claude's marks where the page is.
     */
    fun shot(page: Page, caption: String, from: Float = 0f): Shot {
        val sheet = Thumbnail.draw(page, WIDTH, false, 1f)
        val cut = Reading.cut(page)
        val keep = if (cut) (sheet.height * Reading.bottom(page) / page.height).toInt().coerceIn(1, sheet.height) else sheet.height
        val start = (sheet.height * from / page.height).toInt().coerceIn(0, (keep - 1).coerceAtLeast(0))
        val image = Bitmap.createBitmap(WIDTH, keep - start + HEAD, Bitmap.Config.ARGB_8888)
        val c = Canvas(image)
        c.drawColor(0xFFFFFFFF.toInt())
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2E3440.toInt(); textSize = 24f }
        c.drawText(if (cut) "$caption · $BLANK" else caption, 24f, 36f, label)
        c.drawBitmap(sheet, android.graphics.Rect(0, start, WIDTH, keep), android.graphics.Rect(0, HEAD, WIDTH, HEAD + keep - start), null)
        sheet.recycle()
        val out = ByteArrayOutputStream()
        image.compress(Bitmap.CompressFormat.PNG, 100, out)
        image.recycle()
        return Shot(out.toByteArray(), HEAD - start)
    }
}
