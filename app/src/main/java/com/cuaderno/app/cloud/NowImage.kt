package com.cuaderno.app.cloud

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.cuaderno.app.page.Thumbnail
import cuaderno.core.Page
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
    private const val HEAD = 56

    fun caption(subject: String?, title: String, index: Int, total: Int, at: Date): String {
        val whenText = SimpleDateFormat("EEE d/M HH:mm", Locale("es", "AR")).format(at).replace(".", "")
        return listOfNotNull(subject, title, "pág. ${index + 1} de $total", whenText).joinToString(" · ")
    }

    fun png(page: Page, caption: String): ByteArray {
        val sheet = Thumbnail.draw(page, WIDTH, false, 1f)
        val image = Bitmap.createBitmap(WIDTH, sheet.height + HEAD, Bitmap.Config.ARGB_8888)
        val c = Canvas(image)
        c.drawColor(0xFFFFFFFF.toInt())
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2E3440.toInt(); textSize = 24f }
        c.drawText(caption, 24f, 36f, label)
        c.drawBitmap(sheet, 0f, HEAD.toFloat(), null)
        sheet.recycle()
        val out = ByteArrayOutputStream()
        image.compress(Bitmap.CompressFormat.PNG, 100, out)
        image.recycle()
        return out.toByteArray()
    }
}
