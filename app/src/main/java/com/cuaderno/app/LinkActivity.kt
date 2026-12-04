package com.cuaderno.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.cuaderno.app.cloud.ClaudeLive
import com.juanma.kit.Ui
import cuaderno.core.Live

/**
 * Claude's linking link, tapped on the tablet (`cuaderno://vincular?servidor=…&codigo=…`, from
 * the connector's page): trades the code for this tablet's token and goes back to the notebook,
 * which connects on resuming. Its own small screen, so a notebook is never opened twice.
 */
class LinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = Ui.column(this).apply {
            Ui.float(this, 22f, solid = true)
            val pad = Ui.dp(this@LinkActivity, 24f)
            setPadding(pad, pad, pad, pad)
        }
        val title = Ui.text(this, Strings.LIVE_LINKING, 18f, Ui.BRIGHT, bold = true)
        val about = Ui.text(this, "", 14f, Ui.TEXT)
        column.addView(title)
        column.addView(about, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(this@LinkActivity, 10f) })
        setContentView(FrameLayout(this).apply {
            background = Ui.desk(this@LinkActivity)
            addView(column, FrameLayout.LayoutParams(Ui.dp(this@LinkActivity, 420f), -2, Gravity.CENTER))
        })

        val link = intent?.data?.toString()?.let { Live.link(it) }
        if (link == null) {
            title.text = Strings.LIVE_LINK_BAD
            close(column)
            return
        }
        ClaudeLive(getSharedPreferences("cuaderno", MODE_PRIVATE)).link(link.first, link.second) { problem ->
            if (problem == null) {
                Ui.say(this, Strings.LIVE_LINKED)
                // Back to the notebook as it was (its task), which connects on resuming.
                packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it) }
                finish()
            } else {
                title.text = Strings.LIVE_LINK_FAILED
                about.text = problem
                close(column)
            }
        }
    }

    private fun close(column: LinearLayout) {
        column.addView(Ui.button(this, Strings.CLOSE, filled = true) { finish() },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dp(this@LinkActivity, 18f) })
    }
}
