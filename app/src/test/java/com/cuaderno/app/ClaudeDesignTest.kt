package com.cuaderno.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.cuaderno.app.page.Render
import com.juanma.kit.Icons
import com.juanma.kit.Ui
import cuaderno.core.Notebook
import cuaderno.core.NotebookFile
import cuaderno.core.Page
import cuaderno.core.Paper
import cuaderno.core.Picture
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Proposals for phase 7 (Claude writes on the notes: marks in the margin, the statement on a new
 * page), drawn over the real writing screen so Juanma judges images. Nothing here is the app yet.
 * His own page and a statement can be shown by pointing CUADERNO_DESIGN_PAGE (an ahora.png) and
 * CUADERNO_DESIGN_STATEMENT (a /clase statement PNG) at local files: they never enter the repo.
 * Run by tools/screens.sh.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-xhdpi")
class ClaudeDesignTest {
    private val out = System.getProperty("cuaderno.screens") ?: ""
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private fun dp(v: Float) = Ui.dp(context, v)
    private val now = "2026-12-02T21:00:00-03:00"

    /** Claude's colour: Nord's purple, apart from every ink colour he writes with. */
    private val violet = 0xFFB48EAD.toInt()

    private fun png(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    /** His page (the picture below its 56 px caption), or a plain grid page. */
    private fun herPage(): Page {
        val path = System.getenv("CUADERNO_DESIGN_PAGE")
        if (path == null || !File(path).isFile) return Page("p7", Page.A4_WIDTH, Page.A4_HEIGHT, Paper.GRID, emptyList())
        val full = BitmapFactory.decodeFile(path)
        val sheet = Bitmap.createBitmap(full, 0, 56, full.width, full.height - 56)
        val bytes = png(sheet)
        val h = Page.A4_WIDTH * sheet.height / sheet.width
        return Page("p7", Page.A4_WIDTH, Page.A4_HEIGHT, Paper.BLANK, emptyList(),
            listOf(Picture(Picture.nameFor(bytes, "png"), bytes, 0f, 0f, Page.A4_WIDTH, h)))
    }

    /** A new page with the statement at its top and the rest free to solve on. */
    private fun statementPage(): Page {
        val path = System.getenv("CUADERNO_DESIGN_STATEMENT")
        val pictures = if (path == null || !File(path).isFile) emptyList() else {
            val bytes = File(path).readBytes()
            val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            // One grid square of margin, on the grid's lines, as he leaves it by hand.
            val square = com.cuaderno.app.page.Render.GRID
            val w = Page.A4_WIDTH - 2 * square
            listOf(Picture(Picture.nameFor(bytes, "png"), bytes, square, square, w, w * b.height / b.width))
        }
        return Page("p8", Page.A4_WIDTH, Page.A4_HEIGHT, Paper.GRID, emptyList(), pictures)
    }

    private fun screen(at: Int): WriteActivity {
        val root = File(context.filesDir, "notebooks"); root.deleteRecursively()
        val file = File(root, "Sistemas de Comunicaciones/nb-fase2.cuaderno"); file.parentFile.mkdirs()
        val blank = (1..6).map { Page("p$it", Page.A4_WIDTH, Page.A4_HEIGHT, Paper.GRID, emptyList()) }
        NotebookFile.write(file, Notebook("nb-fase2", "Fase 2", now, now, blank + herPage() + statementPage()))
        WriteActivity.lowLatency = false
        context.getSharedPreferences("cuaderno", Context.MODE_PRIVATE).edit().putBoolean(com.cuaderno.app.cloud.CloudNow.CONNECTED, true).commit()
        val intent = Intent(context, WriteActivity::class.java).putExtra(WriteActivity.NOTEBOOK, file.path)
        val activity = Robolectric.buildActivity(WriteActivity::class.java, intent).setup().get()
        layout(activity.window.decorView)
        activity.page.showPage(at)
        layout(activity.window.decorView)
        return activity
    }

    // --- the marks, drawn where the page is on screen ---------------------------------------------

    private sealed class Mark {
        class Check(val x: Float, val y: Float) : Mark()
        class Cross(val x: Float, val y: Float) : Mark()
        class Ring(val l: Float, val t: Float, val r: Float, val b: Float) : Mark()
        class Note(val x: Float, val y: Float, val text: String, val toX: Float, val toY: Float) : Mark()
    }

    /** Over the page view: page points to screen pixels with the view's own scale and offset. */
    private inner class Marks(val activity: WriteActivity, val index: Int, val marks: List<Mark>) : View(activity) {
        override fun onDraw(c: Canvas) {
            val pv = activity.page
            val at = IntArray(2); pv.getLocationInWindow(at)
            val mine = IntArray(2); getLocationInWindow(mine)
            val s = pv.scale
            val top = Render.top(activity.page.document!!.pages, index)
            fun x(p: Float) = at[0] - mine[0] + pv.offsetX + p * s
            fun y(p: Float) = at[1] - mine[1] + pv.offsetY + (top + p) * s
            val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = violet; style = Paint.Style.STROKE; strokeWidth = 2.2f * s; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            for (m in marks) when (m) {
                is Mark.Check -> c.drawPath(android.graphics.Path().apply {
                    moveTo(x(m.x), y(m.y)); lineTo(x(m.x + 5f), y(m.y + 6f)); lineTo(x(m.x + 15f), y(m.y - 8f))
                }, pen)
                is Mark.Cross -> { c.drawLine(x(m.x), y(m.y - 6f), x(m.x + 12f), y(m.y + 6f), pen); c.drawLine(x(m.x + 12f), y(m.y - 6f), x(m.x), y(m.y + 6f), pen) }
                is Mark.Ring -> c.drawOval(RectF(x(m.l), y(m.t), x(m.r), y(m.b)), pen)
                is Mark.Note -> {
                    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = violet; textSize = 11f * s; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
                    c.drawText(m.text, x(m.x), y(m.y), text)
                    c.drawLine(x(m.x - 3f), y(m.y - 4f), x(m.toX), y(m.toY), pen)
                }
            }
        }
    }

    private fun content(activity: WriteActivity) = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as FrameLayout

    private fun banner(activity: WriteActivity, text: String) = content(activity).addView(
        Ui.text(activity, text, 13f, Ui.BG, bold = true).apply {
            background = Ui.rounded(Ui.YELLOW, 10f, activity); setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
        }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(62f) })

    private fun dot(color: Int, size: Float) = View(context).apply {
        background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(color) }
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    /** The short notice when something of Claude's lands while the notebook is open. */
    private fun notice(activity: WriteActivity, text: String, action: String) = content(activity).addView(Ui.row(activity).apply {
        background = Ui.rounded(Ui.RAISED, 14f, activity); elevation = dp(6f).toFloat()
        setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
        addView(dot(violet, 10f))
        addView(Ui.text(activity, text, 15f, Ui.BRIGHT).apply { setPadding(dp(10f), 0, dp(18f), 0) })
        addView(Ui.text(activity, action, 15f, Ui.ACCENT, bold = true))
    }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(28f) })

    // The marks below are an example for the design, placed on his page 7: not a real correction.
    private val example = listOf(
        Mark.Check(252f, 184f), Mark.Check(342f, 210f),
        Mark.Ring(226f, 252f, 290f, 274f),
        Mark.Note(392f, 246f, "revisá este término", 292f, 262f),
        Mark.Cross(392f, 294f),
    )

    private fun marked(): View {
        val activity = screen(6)
        content(activity).addView(Marks(activity, 6, example), FrameLayout.LayoutParams(-1, -1))
        banner(activity, "Diseño: marcas de ejemplo, no es una corrección real")
        notice(activity, "Claude marcó la pág. 7 · 5 marcas", "Ver")
        return activity.window.decorView
    }

    /** The same example, now through the app itself: a delivery in the picture's pixels, taken in and drawn. */
    private fun built(): View {
        val activity = screen(6)
        val delivery = cuaderno.core.Delivery.parse("ejemplo.json", """{"page": 7, "marks": [
            {"kind": "check", "x": 435, "y": 360}, {"kind": "check", "x": 590, "y": 405},
            {"kind": "ring", "x": 380, "y": 480, "width": 108, "height": 38},
            {"kind": "note", "x": 660, "y": 470, "text": "revisá este término", "toX": 490, "toY": 495},
            {"kind": "cross", "x": 665, "y": 550}]}""")
        activity.received(activity.document.receive(delivery, null)!!)
        layout(activity.window.decorView)
        banner(activity, "Hecho con la app: marcas de ejemplo, no es una corrección real")
        return activity.window.decorView
    }

    private fun statement(): View {
        val activity = screen(7)
        notice(activity, "Claude agregó el enunciado como pág. 8", "Deshacer")
        return activity.window.decorView
    }

    private fun menuItem(activity: WriteActivity, glyph: String, text: String, color: Int) = Ui.row(activity).apply {
        setPadding(dp(14f), dp(12f), dp(18f), dp(12f))
        addView(View(activity).apply { background = Icons.drawable(glyph, color) }, LinearLayout.LayoutParams(dp(18f), dp(18f)))
        addView(Ui.text(activity, text, 15f, Ui.TEXT).apply { setPadding(dp(12f), 0, 0, 0) })
    }

    private fun menu(): View {
        val activity = screen(6)
        content(activity).addView(Marks(activity, 6, example), FrameLayout.LayoutParams(-1, -1))
        content(activity).addView(Ui.column(activity).apply {
            background = Ui.rounded(Ui.RAISED, 14f, activity); elevation = dp(8f).toFloat()
            setPadding(0, dp(6f), 0, dp(6f))
            addView(Ui.row(activity).apply {
                setPadding(dp(14f), dp(8f), dp(18f), dp(4f))
                addView(dot(violet, 10f))
                addView(Ui.text(activity, "De Claude en esta página: 5 marcas", 13f, Ui.QUIET).apply { setPadding(dp(10f), 0, 0, 0) })
            })
            addView(menuItem(activity, "dot", "Ocultar lo de Claude", Ui.TEXT))
            addView(menuItem(activity, "delete", "Borrar lo de Claude", Ui.RED))
            addView(View(activity).apply { setBackgroundColor(Ui.MUTED) }, LinearLayout.LayoutParams(-1, dp(1f)).apply { topMargin = dp(4f); bottomMargin = dp(4f) })
            addView(menuItem(activity, "pages", "Duplicar página", Ui.TEXT))
        }, FrameLayout.LayoutParams(dp(300f), -2, Gravity.TOP or Gravity.START).apply { leftMargin = dp(80f); topMargin = dp(120f) })
        banner(activity, "Diseño: el menú de la página (mantener su miniatura)")
        return activity.window.decorView
    }

    private fun card(): View {
        val activity = screen(6)
        content(activity).addView(Ui.column(activity).apply {
            background = Ui.rounded(Ui.RAISED, 16f, activity); elevation = dp(8f).toFloat()
            setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
            addView(Ui.row(activity).apply {
                addView(dot(violet, 12f))
                addView(Ui.text(activity, "Claude escribe en tus notas", 16f, Ui.BRIGHT, bold = true).apply { setPadding(dp(10f), 0, 0, 0) })
            })
            addView(Ui.text(activity, "Para traer lo que escribe Claude, Cuaderno necesita leer tu Drive. Solo mira adentro de " +
                "la carpeta Cuaderno y no puede cambiar nada fuera de ella.", 14f, Ui.TEXT), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f) })
            addView(Ui.text(activity, "Google va a mostrar \"app no verificada\" y la lista de permisos: es tu app.", 13f, Ui.QUIET),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6f) })
            addView(Ui.button(activity, "Conectar de nuevo", filled = true) {}, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14f) })
            addView(Ui.text(activity, "Mira si hay algo nuevo al abrir el cuaderno, al pasar de página, al tocar la nube y cada 30 s con el lápiz quieto.",
                12f, Ui.QUIET), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f) })
        }, FrameLayout.LayoutParams(dp(380f), -2, Gravity.TOP or Gravity.END).apply { topMargin = dp(52f); rightMargin = dp(250f) })
        return activity.window.decorView
    }

    @Test fun claudeWritesProposals() {
        assumeTrue(out.isNotEmpty())
        save(marked(), "fase7-1-marcas.png")
        save(statement(), "fase7-2-enunciado.png")
        save(menu(), "fase7-3-menu.png")
        save(card(), "fase7-4-permiso.png")
        save(built(), "fase7-5-hecho.png")
    }

    private fun hideUpdate(view: View) {
        if (view is TextView && view.text.startsWith(Strings.UPDATE)) view.visibility = View.GONE
        if (view is ViewGroup) for (i in 0 until view.childCount) hideUpdate(view.getChildAt(i))
    }

    private fun layout(view: View) {
        view.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, W, H)
    }

    private fun save(view: View, name: String) {
        hideUpdate(view)
        layout(view)
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(out).mkdirs()
        File(out, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val W = 2304
        const val H = 1440
    }
}
