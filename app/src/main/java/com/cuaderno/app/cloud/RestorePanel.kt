package com.cuaderno.app.cloud

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.cuaderno.app.Strings
import com.juanma.kit.Icons
import com.juanma.kit.Ui
import cuaderno.core.BackupSource
import cuaderno.core.Restore
import java.io.File
import java.util.concurrent.Executors

/**
 * "Recuperar desde el Drive" (phase 6, slice 2, as designed in fase6b-3-recuperar): the
 * notebooks backed up, by subject, the Papelera last. One already in the tablet says "ya está";
 * the others bring themselves back with [Restore] (never over one that is there). Reading and
 * restoring run off the main thread.
 */
class RestorePanel(
    private val activity: Activity,
    private val access: Access,
    private val library: File,
    private val source: (token: String) -> BackupSource,
) {
    /** Dims the screen; a tap outside the panel closes it. */
    val layer: FrameLayout = FrameLayout(activity).apply {
        setBackgroundColor(0xB32E3440.toInt())  // Nord's background, 70 %
        visibility = View.GONE
        setOnClickListener { close() }
    }
    private val panel = Ui.column(activity).apply {
        Ui.float(this, 24f, solid = true)
        setPadding(dp(24f), dp(22f), dp(24f), dp(22f))
        isClickable = true
    }
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "cuaderno-restore") }

    private var found: List<BackupSource.Found>? = null
    private var here: Set<String> = emptySet()
    private var problem: String? = null
    private var busy = false

    /** Told after a notebook comes back, so a library on screen shows it. */
    var onRestored: () -> Unit = {}

    init {
        layer.addView(ScrollView(activity).apply { addView(panel); isFillViewport = false },
            FrameLayout.LayoutParams(dp(560f), -2, Gravity.CENTER).apply { topMargin = dp(24f); bottomMargin = dp(24f) })
    }

    val open: Boolean get() = layer.visibility == View.VISIBLE

    fun show() {
        found = null; problem = null
        layer.visibility = View.VISIBLE
        fill()
        load()
    }

    fun close() { layer.visibility = View.GONE }

    private fun load() = background({ s -> found = s.notebooks(); here = Restore.present(library) }) { fill() }

    private fun restore(items: List<BackupSource.Found>) {
        if (busy) return
        busy = true; fill()
        background({ s ->
            for (f in items) Restore.into(library, f, s) { "nb-" + System.currentTimeMillis() }
            here = Restore.present(library)
        }) {
            busy = false
            if (problem == null) {
                Toast.makeText(activity, Strings.restored(items.size, items.singleOrNull()?.title), Toast.LENGTH_LONG).show()
                onRestored()
            }
            fill()
        }
    }

    /** [work] on the worker with a token; [then] on the main thread. A failure is shown, not thrown. */
    private fun background(work: (BackupSource) -> Unit, then: () -> Unit) {
        worker.execute {
            problem = try {
                when (val token = access.token()) {
                    is Access.Token.Ok -> { work(source(token.value)); null }
                    Access.Token.Connect -> Strings.RESTORE_CONNECT
                    Access.Token.Failed -> Strings.RESTORE_OFFLINE
                }
            } catch (e: cuaderno.core.FormatException) {
                Strings.RESTORE_BROKEN
            } catch (e: Exception) {
                Strings.RESTORE_OFFLINE
            }
            main.post(then)
        }
    }

    private fun fill() {
        panel.removeAllViews()
        val list = found
        val missing = list?.filter { it.id !in here && !it.retired } ?: emptyList()
        panel.addView(Ui.row(activity).apply {
            addView(Ui.text(activity, Strings.RESTORE_TITLE, 19f, Ui.BRIGHT, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
            if (missing.isNotEmpty() && !busy) addView(Ui.button(activity, Strings.restoreAll(missing.size), filled = true) { restore(missing) })
        })
        line(Ui.text(activity, Strings.RESTORE_WHAT, 13f, Ui.DIM), 8f)
        when {
            problem != null -> line(Ui.text(activity, problem!!, 14f, Ui.YELLOW), 18f)
            busy -> line(Ui.text(activity, Strings.RESTORING, 14f, Ui.TEXT), 18f)
            list == null -> line(Ui.text(activity, Strings.RESTORE_LOOKING, 14f, Ui.TEXT), 18f)
            list.isEmpty() -> line(Ui.text(activity, Strings.RESTORE_NONE, 14f, Ui.TEXT), 18f)
        }
        if (list == null || busy) return
        for ((group, items) in list.groupBy { if (it.retired) Strings.RESTORE_TRASH else it.subject ?: Strings.RESTORE_NO_SUBJECT }) {
            val trash = items.first().retired
            line(Ui.text(activity, group, 14f, if (trash) Ui.DIM else Ui.ACCENT, bold = true), 18f)
            for (f in items) line(Ui.row(activity).apply {
                background = Ui.rounded(Ui.RAISED, 12f, activity)
                setPadding(dp(16f), dp(10f), dp(12f), dp(10f))
                minimumHeight = dp(52f)
                addView(Ui.text(activity, f.title, 15f, Ui.BRIGHT), LinearLayout.LayoutParams(0, -2, 1f))
                if (f.id in here && !f.retired) addView(Ui.row(activity).apply {
                    addView(View(activity).apply { background = Icons.drawable("cloud-done", Ui.GREEN) }, LinearLayout.LayoutParams(dp(16f), dp(16f)))
                    addView(Ui.text(activity, Strings.RESTORE_HERE, 13f, Ui.DIM).apply { setPadding(dp(6f), 0, dp(8f), 0) })
                }) else addView(Ui.button(activity, Strings.RESTORE_ONE, filled = false) { restore(listOf(f)) })
            }, 8f)
        }
    }

    private fun line(view: View, top: Float) = panel.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })

    private fun dp(v: Float) = Ui.dp(activity, v)

    /** Waits for what was asked so far. For tests. */
    fun await() = worker.submit {}.get()
}
