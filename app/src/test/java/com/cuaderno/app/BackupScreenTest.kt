package com.cuaderno.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.cuaderno.app.cloud.Access
import com.cuaderno.app.cloud.CloudBackup
import com.cuaderno.app.cloud.CloudNow
import com.cuaderno.app.cloud.DriveBackup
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The real cloud card with the backup (not a mock-up), connected and after a backup. Run by tools/screens.sh. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-xhdpi")
class BackupScreenTest {
    private val out = System.getProperty("cuaderno.screens") ?: ""
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun find(view: View, text: String): View? {
        if (view.contentDescription?.toString() == text) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), text)?.let { return it }
        return null
    }

    private fun hideUpdate(view: View) {
        if (view is TextView && view.text.startsWith(Strings.UPDATE)) view.visibility = View.GONE
        if (view is ViewGroup) for (i in 0 until view.childCount) hideUpdate(view.getChildAt(i))
    }

    @Test fun theCardWithTheBackup() {
        assumeTrue(out.isNotEmpty())
        val drive = FakeDrive()
        val prefs = context.getSharedPreferences("cuaderno", Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean(CloudNow.CONNECTED, true).putString(CloudNow.ACCOUNT, "cuenta@gmail.com").commit()
        val access = object : Access {
            override fun token() = Access.Token.Ok("t")
            override fun connect(activity: Activity, done: (Boolean) -> Unit) = done(true)
            override fun connected(data: Intent?) = true
        }
        val library = File(context.filesDir, "notebooks")
        for ((i, t) in listOf("Circuitos" to "Teoría · Unidad 3", "Circuitos" to "Guía 2", "Comunicaciones" to "Fase 2").withIndex()) {
            val f = File(library, "${t.first}/nb-$i.cuaderno"); f.parentFile.mkdirs()
            NotebookFile.write(f, Notebook("nb-$i", t.second, "2026-12-02T18:00:00-03:00", "2026-12-02T18:00:00-03:00",
                listOf(Page("p1", Page.A4_WIDTH, Page.A4_HEIGHT, Paper.GRID, emptyList()))))
        }
        CloudBackup.shared = CloudBackup(prefs, access, library, File(context.filesDir, "backup")) { DriveBackup(CloudNow.PrefIds(prefs), it, drive.base) }
        try {
            WriteActivity.lowLatency = false
            val intent = Intent(context, WriteActivity::class.java).putExtra(WriteActivity.NOTEBOOK, File(library, "Circuitos/nb-0.cuaderno").path)
            val screen = Robolectric.buildActivity(WriteActivity::class.java, intent).setup().get()
            CloudBackup.shared!!.await(); shadowOf(Looper.getMainLooper()).idle()
            find(screen.window.decorView, Strings.CLOUD_TITLE)!!.performLongClick()
            CloudBackup.shared!!.await(); shadowOf(Looper.getMainLooper()).idle()
            val view = screen.window.decorView
            hideUpdate(view)
            view.measure(View.MeasureSpec.makeMeasureSpec(2304, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 2304, 1440)
            screen.cloudPanel.show(find(view, Strings.CLOUD_TITLE)!!)
            view.measure(View.MeasureSpec.makeMeasureSpec(2304, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 2304, 1440)
            val bitmap = Bitmap.createBitmap(2304, 1440, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(out).mkdirs()
            File(out, "fase6b-real-tarjeta.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

            // Restoring: one notebook lost from the tablet, so it offers to bring it back.
            File(library, "Comunicaciones/nb-2.cuaderno").delete()
            screen.cloudPanel.close()
            screen.restorePanel.show()
            screen.restorePanel.await(); shadowOf(Looper.getMainLooper()).idle()
            view.measure(View.MeasureSpec.makeMeasureSpec(2304, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 2304, 1440)
            val second = Bitmap.createBitmap(2304, 1440, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(second))
            File(out, "fase6b-real-recuperar.png").outputStream().use { second.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            CloudBackup.shared = null
            drive.close()
        }
    }
}
