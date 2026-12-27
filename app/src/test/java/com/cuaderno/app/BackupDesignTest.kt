package com.cuaderno.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.cuaderno.app.page.Render
import com.juanma.kit.Icons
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
 * Proposals for phase 6, slice 2 (the notebooks backed up in the Drive), drawn over the real
 * screens so Juanma judges images. Nothing here is the app yet. Run by tools/screens.sh.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-xhdpi")
class BackupDesignTest {
    private val out = System.getProperty("cuaderno.screens") ?: ""
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private fun dp(v: Float) = Ui.dp(context, v)
    private val now = "2026-12-02T21:00:00-03:00"

    // --- shared bits ---------------------------------------------------------------------------

    private fun shelf(): Library {
        val root = File(context.filesDir, "notebooks")
        root.deleteRecursively()
        val library = Library(root)
        library.addSubject("Circuitos", LibraryActivity.PALETTE[0])
        library.addSubject("Comunicaciones", LibraryActivity.PALETTE[1])
        library.addSubject("Electrónica", LibraryActivity.PALETTE[2])
        for ((n, made) in listOf("Teoría · Unidad 3" to "Circuitos", "Guía 2 · ejercicios" to "Circuitos",
            "Fase 2" to "Comunicaciones").withIndex()) {
            library.create(made.first, made.second, Paper.GRID, now, "nb-$n")
        }
        return library
    }

    private fun writing(): WriteActivity {
        val library = shelf()
        val file = File(library.root, "Circuitos/nb-teoria.cuaderno")
        val pages = (1..6).map { Page("p$it", Page.A4_WIDTH, Page.A4_HEIGHT, Paper.GRID, emptyList()) }
        NotebookFile.write(file, Notebook("nb-teoria", "Teoría · Unidad 3", now, now, pages))
        library.last = file
        WriteActivity.lowLatency = false
        // Connected, with the page up: the top bar's cloud green, as the card says.
        context.getSharedPreferences("cuaderno", Context.MODE_PRIVATE).edit()
            .putBoolean(com.cuaderno.app.cloud.CloudNow.CONNECTED, true).commit()
        val intent = Intent(context, WriteActivity::class.java).putExtra(WriteActivity.NOTEBOOK, file.path)
        val activity = Robolectric.buildActivity(WriteActivity::class.java, intent).setup().get()
        layout(activity.window.decorView)
        activity.page.showPage(3)
        layout(activity.window.decorView)
        activity.page.color = Render.ink(false)
        Replay.into(activity.page, Replay.load("synthetic.csv"), scale = 0.62f, dx = 40f, dy = 150f)
        return activity
    }

    private fun icon(name: String, color: Int, size: Float = 18f) =
        View(context).apply { background = Icons.drawable(name, color) }.also {
            it.layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        }

    private fun LinearLayout.line(view: View, top: Float = 10f) =
        addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })

    private fun LinearLayout.rule(top: Float = 14f) =
        addView(View(context).apply { setBackgroundColor(Ui.MUTED) }, LinearLayout.LayoutParams(-1, dp(1f)).apply { topMargin = dp(top) })

    private fun switch(on: Boolean): View = FrameLayout(context).apply {
        background = Ui.rounded(if (on) Ui.ACCENT else Ui.MUTED, 14f, context)
        addView(View(context).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(if (on) Ui.BG else Ui.QUIET)
            }
        }, FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER_VERTICAL or if (on) Gravity.END else Gravity.START).apply {
            leftMargin = dp(4f); rightMargin = dp(4f)
        })
        layoutParams = LinearLayout.LayoutParams(dp(48f), dp(28f))
    }

    private fun status(glyph: String, color: Int, text: String) = Ui.row(context).apply {
        addView(icon(glyph, color))
        addView(Ui.text(context, text, 14f, Ui.TEXT).apply { setPadding(dp(8f), 0, 0, 0) })
    }

    private fun head(title: String, on: Boolean) = Ui.row(context).apply {
        addView(Ui.text(context, title, 16f, Ui.BRIGHT, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        addView(switch(on))
    }

    /** A card hanging under the cloud button (top right), over the page. */
    private fun popover(activity: WriteActivity, build: LinearLayout.() -> Unit) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as FrameLayout
        val card = Ui.column(activity).apply {
            background = Ui.rounded(Ui.RAISED, 16f, activity)
            elevation = dp(8f).toFloat()
            setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
            build()
        }
        content.addView(card, FrameLayout.LayoutParams(dp(380f), -2, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(52f); rightMargin = dp(250f)
        })
    }

    // --- 1: the cloud's card with the backup -------------------------------------------------

    private fun card(): View {
        val activity = writing()
        popover(activity) {
            addView(head("Mostrarle tu página a Claude", true))
            line(status("cloud-done", Ui.GREEN, "Subida hace 12 s · pág. 4"), 12f)
            line(Ui.text(context, "Drive › Cuaderno › ahora.png", 13f, Ui.QUIET), 6f)
            rule(16f)
            line(head("Respaldo de los cuadernos", true), 16f)
            line(status("cloud-done", Ui.GREEN, "Respaldados los 14 · hace 3 min"), 12f)
            line(Ui.text(context, "Sube lo que cambió al salir de un cuaderno. Lo borrado acá queda en " +
                "la Papelera del Drive.", 13f, Ui.QUIET), 6f)
            line(Ui.text(context, "Recuperar desde el Drive", 14f, Ui.ACCENT).apply { setPadding(0, dp(6f), 0, dp(2f)) }, 10f)
            rule(14f)
            line(Ui.row(context).apply {
                addView(Ui.text(context, "cuenta@gmail.com", 13f, Ui.QUIET), LinearLayout.LayoutParams(0, -2, 1f))
                addView(Ui.text(context, "Desconectar", 13f, Ui.ACCENT))
            }, 12f)
        }
        return activity.window.decorView
    }

    /** The backup's line in its other states, close up. */
    private fun states(): View {
        val strip = Ui.column(context).apply {
            setBackgroundColor(Ui.BG)
            setPadding(dp(40f), dp(30f), dp(40f), dp(30f))
        }
        strip.addView(Ui.text(context, "La línea del respaldo, según cómo esté", 20f, Ui.BRIGHT, bold = true))
        for ((glyph, color, what) in listOf(
            Triple("cloud-done", Ui.GREEN, "Respaldados los 14 · hace 3 min"),
            Triple("cloud", Ui.QUIET, "Faltan 2 · suben al salir del cuaderno"),
            Triple("cloud-up", Ui.ACCENT, "Respaldando «Teoría · Unidad 3»…"),
            Triple("cloud-off", Ui.YELLOW, "Sin conexión: faltan 2, suben la próxima vez"),
            Triple("cloud-off", Ui.QUIET, "Apagado: los cuadernos están solo en la tablet"),
        )) {
            strip.addView(Ui.row(context).apply {
                setPadding(0, dp(18f), 0, 0)
                addView(icon(glyph, color, 22f))
                addView(Ui.text(context, what, 16f, Ui.TEXT).apply { setPadding(dp(14f), 0, 0, 0) })
            })
        }
        return FrameLayout(context).apply {
            setBackgroundColor(Ui.BG)
            addView(strip, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
    }

    // --- 2: getting them back --------------------------------------------------------------------

    private fun restore(): View {
        shelf()
        val activity = Robolectric.buildActivity(LibraryActivity::class.java).setup().get()
        activity.refresh()
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        val dim = FrameLayout(activity).apply { setBackgroundColor(0x99000000.toInt()) }
        val panel = Ui.column(activity).apply {
            background = Ui.rounded(Ui.SURFACE, 20f, activity)
            setPadding(dp(24f), dp(22f), dp(24f), dp(22f))
        }
        panel.addView(Ui.row(activity).apply {
            addView(Ui.text(activity, "Recuperar desde el Drive", 19f, Ui.BRIGHT, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(Ui.button(activity, "Recuperar los 2 que faltan", filled = true) {})
        })
        panel.line(Ui.text(activity, "Lo respaldado en Drive › Cuaderno. Lo que ya está en la tablet no se toca; " +
            "si recuperás uno que ya está, entra como copia.", 13f, Ui.QUIET), 8f)
        for ((subject, books) in listOf(
            "Circuitos" to listOf(Triple("Teoría · Unidad 3", "hoy 21:03 · 6 págs.", true),
                Triple("Guía 2 · ejercicios", "ayer 18:40 · 11 págs.", true),
                Triple("Teoría · Unidad 2", "28/11 · 9 págs.", false)),
            "Comunicaciones" to listOf(Triple("Fase 2", "hoy 20:09 · 7 págs.", true),
                Triple("Guía de cátedra (PDF)", "25/11 · 42 págs.", false)),
            "Papelera" to listOf(Triple("Borrador viejo", "borrado el 20/11 · 2 págs.", false)),
        )) {
            panel.line(Ui.text(activity, subject, 14f, if (subject == "Papelera") Ui.QUIET else Ui.ACCENT, bold = true), 18f)
            for ((title, info, here) in books) {
                panel.line(Ui.row(activity).apply {
                    background = Ui.rounded(Ui.RAISED, 12f, activity)
                    setPadding(dp(16f), dp(10f), dp(12f), dp(10f))
                    addView(Ui.column(activity).apply {
                        addView(Ui.text(activity, title, 15f, Ui.BRIGHT))
                        addView(Ui.text(activity, info, 12f, Ui.QUIET))
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    if (here) addView(Ui.row(activity).apply {
                        addView(icon("cloud-done", Ui.GREEN, 16f))
                        addView(Ui.text(activity, "ya está", 13f, Ui.QUIET).apply { setPadding(dp(6f), 0, dp(8f), 0) })
                    }) else addView(Ui.button(activity, "Recuperar", filled = false) {})
                }, 8f)
            }
        }
        dim.addView(panel, FrameLayout.LayoutParams(dp(560f), -2, Gravity.CENTER))
        content.addView(dim, FrameLayout.LayoutParams(-1, -1))
        return activity.window.decorView
    }

    // --- 3: what it looks like in the Drive --------------------------------------------------------

    private fun drive(): View {
        val column = Ui.column(context).apply {
            background = Ui.rounded(Ui.SURFACE, 20f, context)
            setPadding(dp(32f), dp(26f), dp(32f), dp(26f))
        }
        column.addView(Ui.text(context, "Así queda en tu Drive (Mi unidad › Cuaderno)", 20f, Ui.BRIGHT, bold = true))
        column.line(Ui.text(context, "Lo mismo que hay adentro de cada cuaderno, desarmado en partes: al escribir en " +
            "una página sube solo esa página. Un PDF sube una vez.", 14f, Ui.QUIET), 8f)
        for ((depth, glyph, name, note) in listOf(
            Row(0, "library", "Cuaderno", ""),
            Row(1, "image", "ahora.png", "la página que estás mirando (parte 1)"),
            Row(1, "library", "Circuitos", "una carpeta por materia"),
            Row(2, "library", "Teoría · Unidad 3", "una carpeta por cuaderno"),
            Row(3, "toc", "manifest.json", "el índice del cuaderno: va último"),
            Row(3, "library", "pages", "la tinta, una parte por página (unos KB)"),
            Row(3, "library", "attachments", "PDFs e imágenes, por contenido: suben una vez"),
            Row(3, "library", "páginas", "001.png, 002.png…: para que Claude lea el cuaderno"),
            Row(1, "library", "Comunicaciones", ""),
            Row(1, "library", "Papelera", "lo que borrás en la app; lo borrás del todo vos"),
        )) {
            column.line(Ui.row(context).apply {
                setPadding(dp(28f * depth), 0, 0, 0)
                addView(icon(glyph, if (glyph == "library") Ui.ACCENT else Ui.TEXT, 20f))
                addView(Ui.text(context, name, 15f, Ui.BRIGHT).apply { setPadding(dp(10f), 0, 0, 0) },
                    LinearLayout.LayoutParams(dp(260f - 28f * depth), -2))
                if (note.isNotEmpty()) addView(Ui.text(context, note, 13f, Ui.QUIET))
            }, 12f)
        }
        return FrameLayout(context).apply {
            setBackgroundColor(Ui.BG)
            addView(column, FrameLayout.LayoutParams(dp(820f), -2, Gravity.CENTER))
        }
    }

    private data class Row(val depth: Int, val glyph: String, val name: String, val note: String)

    @Test fun backupProposals() {
        assumeTrue(out.isNotEmpty())
        save(card(), "fase6b-1-tarjeta.png")
        save(states(), "fase6b-2-estados.png")
        save(restore(), "fase6b-3-recuperar.png")
        save(drive(), "fase6b-4-en-el-drive.png")
    }

    private fun hideUpdate(view: View) {
        if (view is TextView && view.text.startsWith(Strings.UPDATE)) view.visibility = View.GONE
        if (view is ViewGroup) for (i in 0 until view.childCount) hideUpdate(view.getChildAt(i))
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
