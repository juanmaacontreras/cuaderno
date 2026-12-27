package com.cuaderno.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.PathParser
import com.cuaderno.app.page.Render
import com.cuaderno.app.page.Thumbnail
import com.juanma.kit.Ui
import cuaderno.core.Library
import cuaderno.core.Notebook
import cuaderno.core.NotebookFile
import cuaderno.core.Page
import cuaderno.core.Paper
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Proposals for phase 6, slice 1 (the page being viewed, to the Drive, for Claude), drawn over
 * the real writing screen so Juanma judges images. Nothing here is the app yet.
 * Run by tools/screens.sh.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-xhdpi")
class CloudDesignTest {
    private val out = System.getProperty("cuaderno.screens") ?: ""
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private fun dp(v: Float) = Ui.dp(context, v)
    private val now = "2026-12-01T21:00:00-03:00"

    // --- icons (Material, Apache 2.0): the cloud in its states -----------------------------

    private val cloud = "M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96zM19 18H6c-2.21 0-4-1.79-4-4s1.79-4 4-4h.71C7.37 7.69 9.48 6 12 6c3.04 0 5.5 2.46 5.5 5.5v.5H19c1.66 0 3 1.34 3 3s-1.34 3-3 3z"
    private val cloudDone = "M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96zM10 17l-3.5-3.5 1.41-1.41L10 14.17 15.18 9l1.41 1.41L10 17z"
    private val cloudUp = "M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96zM14 13v4h-4v-4H7l5-5 5 5h-3z"
    private val cloudOff = "M19.35 10.04C18.67 6.59 15.64 4 12 4c-1.48 0-2.85.43-4.01 1.17l1.46 1.46C10.21 6.23 11.08 6 12 6c3.04 0 5.5 2.46 5.5 5.5v.5H19c1.66 0 3 1.34 3 3 0 1.13-.64 2.11-1.56 2.62l1.45 1.45C23.16 18.16 24 16.68 24 15c0-2.64-2.05-4.78-4.65-4.96zM3 5.27l2.75 2.74C2.56 8.15 0 10.77 0 14c0 3.31 2.69 6 6 6h11.73l2 2L21 20.73 4.27 4 3 5.27zM7.73 10l8 8H6c-2.21 0-4-1.79-4-4s1.79-4 4-4h1.73z"

    private class Glyph(data: String, color: Int) : Drawable() {
        private val source = PathParser.createPathFromPathData(data)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        private val scaled = Path()
        override fun draw(canvas: Canvas) {
            val m = Matrix(); m.setScale(bounds.width() / 24f, bounds.height() / 24f)
            m.postTranslate(bounds.left.toFloat(), bounds.top.toFloat())
            source.transform(m, scaled); canvas.drawPath(scaled, paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** The top bar's button: like the other tools, a 44 dp square, the cloud in its state's colour. */
    private fun cloudTool(data: String, color: Int, ring: Boolean = false): View = View(context).apply {
        val inset = dp(11f)
        background = android.graphics.drawable.LayerDrawable(arrayOf(
            if (ring) Ui.rounded(Ui.RAISED, 12f, context) else GradientDrawable(), Glyph(data, color))).apply {
            setLayerInset(1, inset, inset, inset, inset)
        }
        layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
    }

    // --- the notebook ------------------------------------------------------------------------

    private fun writing(): WriteActivity {
        val root = File(context.filesDir, "notebooks")
        root.deleteRecursively()
        val library = Library(root)
        library.addSubject("Circuitos", Ui.ACCENT_DEEP)
        val file = File(root, "Circuitos/nb-teoria.cuaderno")
        file.parentFile!!.mkdirs()
        val pages = (1..6).map { Page("p$it", Page.A4_WIDTH, Page.A4_HEIGHT, Paper.GRID, emptyList()) }
        NotebookFile.write(file, Notebook("nb-teoria", "Teoría · Unidad 3", now, now, pages))
        library.last = file
        WriteActivity.lowLatency = false
        val intent = Intent(context, WriteActivity::class.java).putExtra(WriteActivity.NOTEBOOK, file.path)
        val activity = Robolectric.buildActivity(WriteActivity::class.java, intent).setup().get()
        layout(activity.window.decorView)
        activity.page.showPage(3)
        layout(activity.window.decorView)
        activity.page.color = Render.ink(false)
        Replay.into(activity.page, Replay.load("synthetic.csv"), scale = 0.62f, dx = 40f, dy = 150f)
        hideUpdate(activity.window.decorView)
        return activity
    }

    /** Puts [tool] in the top bar, just before undo (after the page number). */
    private fun addToBar(activity: WriteActivity, tool: View) {
        val number = findPrefix(activity.window.decorView, "pág. ")!! as TextView
        number.text = Strings.pageOf(4, 6)
        val bar = number.parent as LinearLayout
        bar.addView(tool, bar.indexOfChild(number) + 1)
    }

    /** A card hanging under the cloud button, at the top right, over the page. */
    private fun popover(activity: WriteActivity, build: LinearLayout.() -> Unit) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as FrameLayout
        val card = Ui.column(activity).apply {
            background = Ui.rounded(Ui.RAISED, 16f, activity)
            elevation = dp(8f).toFloat()
            setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
            build()
        }
        content.addView(card, FrameLayout.LayoutParams(dp(360f), -2, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(52f); rightMargin = dp(300f)
        })
    }

    private fun LinearLayout.line(view: View, top: Float = 10f) =
        addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })

    private fun switch(on: Boolean): View = FrameLayout(context).apply {
        background = Ui.rounded(if (on) Ui.ACCENT else Ui.MUTED, 14f, context)
        addView(View(context).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (on) Ui.BG else Ui.QUIET) } },
            FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER_VERTICAL or if (on) Gravity.END else Gravity.START).apply {
                leftMargin = dp(4f); rightMargin = dp(4f)
            })
        layoutParams = LinearLayout.LayoutParams(dp(48f), dp(28f))
    }

    // --- 1: not connected yet ----------------------------------------------------------------

    private fun notConnected(): View {
        val activity = writing()
        addToBar(activity, cloudTool(cloudOff, Ui.QUIET, ring = true))
        popover(activity) {
            addView(Ui.text(activity, "Mostrarle tu página a Claude", 17f, Ui.BRIGHT, bold = true))
            line(Ui.text(activity, "Cuaderno sube al Drive la página que estás mirando. En cualquier sesión " +
                "de Claude (PC, tablet o celu) decís «mirá mi nota» y la ve.", 14f, Ui.TEXT))
            line(Ui.text(activity, "Sube solo si la página cambió: al pasar de página, o 20 s después de " +
                "dejar de escribir. Con la app cerrada, nada.", 13f, Ui.QUIET))
            line(Ui.button(activity, "Conectar con Google", filled = true) {}, 16f)
            line(Ui.text(activity, "Elegí la cuenta del cerebro. Cuaderno solo ve la carpeta que crea él.", 12f, Ui.QUIET), 8f)
        }
        return activity.window.decorView
    }

    // --- 2: connected, on, just uploaded -------------------------------------------------------

    private fun connected(): View {
        val activity = writing()
        addToBar(activity, cloudTool(cloudDone, Ui.GREEN, ring = true))
        popover(activity) {
            addView(Ui.row(activity).apply {
                addView(Ui.text(activity, "Mostrarle tu página a Claude", 16f, Ui.BRIGHT, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
                addView(switch(true))
            })
            line(Ui.row(activity).apply {
                addView(View(activity).apply { background = Glyph(cloudDone, Ui.GREEN) }, LinearLayout.LayoutParams(dp(18f), dp(18f)))
                addView(Ui.text(activity, "Subida hace 12 s · pág. 4", 14f, Ui.TEXT).apply { setPadding(dp(8f), 0, 0, 0) })
            }, 14f)
            line(Ui.text(activity, "Drive › Cuaderno › ahora.png", 13f, Ui.QUIET), 6f)
            addView(View(activity).apply { setBackgroundColor(Ui.MUTED) }, LinearLayout.LayoutParams(-1, dp(1f)).apply { topMargin = dp(14f) })
            line(Ui.row(activity).apply {
                addView(Ui.text(activity, "cuenta@gmail.com", 13f, Ui.QUIET), LinearLayout.LayoutParams(0, -2, 1f))
                addView(Ui.text(activity, "Desconectar", 13f, Ui.ACCENT))
            }, 12f)
        }
        return activity.window.decorView
    }

    // --- 3: the button's states, close up -----------------------------------------------------

    private fun states(): View {
        val activity = writing()
        val strip = Ui.column(activity).apply {
            setBackgroundColor(Ui.BG)
            setPadding(dp(40f), dp(30f), dp(40f), dp(30f))
        }
        strip.addView(Ui.text(activity, "El botón de la nube, en la barra de arriba", 20f, Ui.BRIGHT, bold = true))
        for ((glyph, color, what) in listOf(
            Triple(cloudOff, Ui.QUIET, "Apagado o sin conectar. No sube nada."),
            Triple(cloud, Ui.QUIET, "Cambió algo: sube cuando pasen 20 s sin escribir o cambies de página."),
            Triple(cloudUp, Ui.ACCENT, "Subiendo (un segundo, unos 100 KB)."),
            Triple(cloudDone, Ui.GREEN, "Claude ya ve esta página tal cual está."),
            Triple(cloudOff, Ui.YELLOW, "Sin internet: vuelve a probar en el próximo cambio, nunca solo."),
        )) {
            strip.addView(Ui.row(activity).apply {
                setPadding(0, dp(16f), 0, 0)
                addView(cloudTool(glyph, color, ring = true))
                addView(Ui.text(activity, what, 16f, Ui.TEXT).apply { setPadding(dp(16f), 0, 0, 0) })
            })
        }
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        content.removeAllViews()
        content.addView(strip, FrameLayout.LayoutParams(-1, -1))
        return activity.window.decorView
    }

    // --- 4: what Claude gets --------------------------------------------------------------------

    /** The uploaded image: the page on light paper, with a caption naming it, as Claude would see it. */
    private fun whatClaudeSees(activity: WriteActivity): Bitmap {
        val sheet = activity.document.pages[3]
        val width = 1000
        val pageImage = Thumbnail.draw(sheet, width, false, 1f)
        val head = 56
        val image = Bitmap.createBitmap(width, pageImage.height + head, Bitmap.Config.ARGB_8888)
        val c = Canvas(image)
        c.drawColor(0xFFFFFFFF.toInt())
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2E3440.toInt(); textSize = 24f }
        c.drawText("Circuitos · Teoría · Unidad 3 · pág. 4 de 6 · mar 1/12 21:03", 24f, 36f, label)
        c.drawLine(0f, head - 1f, width.toFloat(), head - 1f, Paint().apply { color = 0xFFD8DEE9.toInt() })
        c.drawBitmap(pageImage, 0f, head.toFloat(), null)
        return image
    }

    @Test fun cloudProposals() {
        assumeTrue(out.isNotEmpty())
        save(notConnected(), "fase6-1-sin-conectar.png")
        save(connected(), "fase6-2-conectado.png")
        save(states(), "fase6-3-estados.png")
        val activity = writing()
        File(out).mkdirs()
        File(out, "fase6-4-lo-que-ve-claude.png").outputStream().use { whatClaudeSees(activity).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun hideUpdate(view: View) {
        if (view is TextView && view.text.startsWith(Strings.UPDATE)) view.visibility = View.GONE
        if (view is ViewGroup) for (i in 0 until view.childCount) hideUpdate(view.getChildAt(i))
    }

    private fun find(view: View, text: String): View? {
        if (view is TextView && view.text.toString() == text) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), text)?.let { return it }
        return null
    }

    private fun findPrefix(view: View, text: String): View? {
        if (view is TextView && view.text.startsWith(text)) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) findPrefix(view.getChildAt(i), text)?.let { return it }
        return null
    }

    private fun layout(view: View) {
        view.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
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
