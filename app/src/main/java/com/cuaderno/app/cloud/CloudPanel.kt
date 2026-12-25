package com.cuaderno.app.cloud

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.cuaderno.app.Strings
import com.juanma.kit.Icons
import com.juanma.kit.Ui

/**
 * The cloud in the top bar, coloured by [CloudNow.state]: tapped, the page goes up now; held (or
 * while not connected or off), the card: connecting the
 * Google account, or the switch, when the page last went up and which account. "Hace 12 s" is
 * worked out when the card opens; nothing ticks to keep it fresh.
 */
class CloudPanel(private val activity: Activity, private val cloud: CloudNow,
                 /** The notebooks' backup, its block under the page's (phase 6, slice 2). */
                 private val backup: CloudBackup? = null,
                 /** Opens "Recuperar desde el Drive". */
                 private val onRestore: (() -> Unit)? = null,
                 /** A tap sent the page: the screen also backs the open notebook up, so its other pages are current too. */
                 private val onSent: () -> Unit = {},
                 /** The page in view and its name, for a tap that sends it now. */
                 private val current: () -> Pair<cuaderno.core.ShowRule.Shown, CloudNow.Label>? = { null }) {
    /** Over everything while the card is open; a tap outside the card closes it. */
    val layer: FrameLayout = FrameLayout(activity).apply {
        visibility = View.GONE
        setOnClickListener { close() }
    }
    private val card = Ui.column(activity).apply {
        Ui.float(this, 22f, solid = true)
        setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
        isClickable = true
    }
    private var anchor: View? = null
    /** Claude's deliveries (phase 7): its block, to allow reading the Drive. */
    var inbox: ClaudeInbox? = null
    /** Claude, live (the connector): its block on top, and the cloud's look while connected. */
    var live: ClaudeLive? = null
    /** Claude just looked: the cloud glows purple. */
    var looking: () -> Boolean = { false }

    init {
        layer.addView(card, FrameLayout.LayoutParams(dp(360f), -2, Gravity.TOP or Gravity.START))
    }

    val open: Boolean get() = layer.visibility == View.VISIBLE

    /** The top bar's button for the state now. */
    fun button(): View = View(activity).apply {
        val linked = live?.linked == true
        val glowing = looking()
        val (glyph, color) = when {
            glowing -> "cloud" to com.cuaderno.app.page.Render.CLAUDE
            linked -> look(live!!.state)
            else -> look(cloud.state)
        }
        val inset = dp(11f)
        val under = when {
            glowing -> Ui.rounded((com.cuaderno.app.page.Render.CLAUDE and 0x00FFFFFF) or 0x33000000, 12f, activity)
            open -> Ui.rounded(Ui.RAISED, 12f, activity)
            else -> GradientDrawable()
        }
        background = LayerDrawable(arrayOf(under,
            Icons.drawable(glyph, color))).apply { setLayerInset(1, inset, inset, inset, inset) }
        layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
        contentDescription = Strings.CLOUD_TITLE
        // On: a tap sends the page now and the cloud shows it going up; held, the card.
        // Off or not connected: a tap opens the card, to connect or turn it on.
        setOnClickListener {
            when {
                open -> close()
                // Linked, Claude sees the page as it is: nothing to send, the tap shows the card.
                linked -> show(this)
                current().let { cloud.sendNow(it?.first, it?.second ?: CloudNow.Label(null, "")) } -> onSent()
                else -> show(this)
            }
        }
        setOnLongClickListener { show(this); true }
        anchor = this
    }

    fun show(from: View) {
        anchor = from
        backup?.look()
        fill()
        // Under the button, its right edge lined up with the button's, kept on screen.
        val area = layer.parent as View
        val at = IntArray(2); from.getLocationInWindow(at)
        val base = IntArray(2); area.getLocationInWindow(base)
        (card.layoutParams as FrameLayout.LayoutParams).apply {
            leftMargin = (at[0] - base[0] + from.width - dp(360f)).coerceAtLeast(dp(8f))
            topMargin = at[1] - base[1] + from.height + dp(4f)
        }
        layer.visibility = View.VISIBLE
        Ui.reveal(card, 4f)
        layer.requestLayout()
    }

    fun close() { layer.visibility = View.GONE }

    /** The card again, with the state now (after an upload or the switch). */
    fun refresh() { if (open) fill() }

    private fun fill() {
        card.removeAllViews()
        live?.let { liveBlock(it); rule(); card.addView(View(activity), LinearLayout.LayoutParams(-1, dp(4f))) }
        if (!cloud.connected) {
            card.addView(Ui.text(activity, Strings.CLOUD_TITLE, 17f, Ui.BRIGHT, bold = true))
            line(Ui.text(activity, Strings.CLOUD_WHAT, 14f, Ui.TEXT))
            line(Ui.text(activity, Strings.CLOUD_WHEN, 13f, Ui.QUIET))
            line(Ui.button(activity, Strings.CLOUD_CONNECT, filled = true) { close(); cloud.connect(activity) }, 16f)
            line(Ui.text(activity, Strings.CLOUD_WHICH, 12f, Ui.QUIET), 8f)
            return
        }
        // Linked, Claude sees the page itself: ahora.png and its switch no longer matter.
        if (!cloud.paused()) {
            card.addView(Ui.row(activity).apply {
                addView(Ui.text(activity, Strings.CLOUD_TITLE, 16f, Ui.BRIGHT, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
                addView(switch(cloud.on, Strings.CLOUD_SWITCH).apply { setOnClickListener { cloud.setOn(!cloud.on) } })
            })
            val (glyph, color) = look(cloud.state)
            line(Ui.row(activity).apply {
                addView(View(activity).apply { background = Icons.drawable(glyph, color) }, LinearLayout.LayoutParams(dp(18f), dp(18f)))
                addView(Ui.text(activity, status(), 14f, Ui.TEXT).apply { setPadding(dp(8f), 0, 0, 0) })
            }, 14f)
            line(Ui.text(activity, Strings.CLOUD_WHERE, 13f, Ui.QUIET), 6f)
            line(Ui.text(activity, Strings.CLOUD_TAP, 13f, Ui.QUIET), 6f)
            rule()
        }
        backup?.let { b ->
            line(Ui.row(activity).apply {
                addView(Ui.text(activity, Strings.BACKUP_TITLE, 16f, Ui.BRIGHT, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
                addView(switch(b.on, Strings.BACKUP_SWITCH).apply { setOnClickListener { b.setOn(!b.on); fill() } })
            }, 16f)
            val (glyph, color) = look(b.state)
            line(Ui.row(activity).apply {
                addView(View(activity).apply { background = Icons.drawable(glyph, color) }, LinearLayout.LayoutParams(dp(18f), dp(18f)))
                addView(Ui.text(activity, backupStatus(b), 14f, Ui.TEXT).apply { setPadding(dp(8f), 0, 0, 0) })
            }, 12f)
            line(Ui.text(activity, Strings.BACKUP_WHAT, 13f, Ui.QUIET), 6f)
            onRestore?.let { open ->
                line(Ui.text(activity, Strings.BACKUP_RESTORE, 14f, Ui.ACTION).apply {
                    setPadding(0, dp(6f), 0, dp(2f))
                    setOnClickListener { close(); open() }
                }, 10f)
            }
            rule()
        }
        inbox?.let { box ->
            line(Ui.row(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(View(activity).apply {
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(com.cuaderno.app.page.Render.CLAUDE) }
                }, LinearLayout.LayoutParams(dp(10f), dp(10f)))
                addView(Ui.text(activity, Strings.CLAUDE_TITLE, 16f, Ui.BRIGHT, bold = true).apply { setPadding(dp(10f), 0, 0, 0) })
            }, 16f)
            if (box.allowed) {
                line(Ui.text(activity, Strings.CLAUDE_ON, 14f, Ui.TEXT), 10f)
            } else {
                line(Ui.text(activity, Strings.CLAUDE_WHY, 14f, Ui.TEXT), 10f)
                line(Ui.text(activity, Strings.CLAUDE_GOOGLE, 13f, Ui.QUIET), 6f)
                line(Ui.button(activity, Strings.CLAUDE_ALLOW, filled = true) { close(); box.allow(activity) }, 12f)
            }
            line(Ui.text(activity, Strings.CLAUDE_WHEN, 12f, Ui.QUIET), 8f)
            rule()
        }
        line(Ui.row(activity).apply {
            addView(Ui.text(activity, cloud.account ?: Strings.CLOUD_ACCOUNT, 13f, Ui.QUIET), LinearLayout.LayoutParams(0, -2, 1f))
            addView(Ui.text(activity, Strings.CLOUD_DISCONNECT, 13f, Ui.ACTION).apply {
                setPadding(dp(8f), dp(6f), 0, dp(6f))
                setOnClickListener { cloud.disconnect(); backup?.forget(); inbox?.forget(); fill() }
            })
        }, 12f)
    }

    /** Claude, live: how to link, or the connection and its switch (docs/design/conector-*.png). */
    private fun liveBlock(l: ClaudeLive) {
        val dot = { color: Int -> View(activity).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) } } }
        val head = Ui.row(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(dot(com.cuaderno.app.page.Render.CLAUDE), LinearLayout.LayoutParams(dp(10f), dp(10f)))
            addView(Ui.text(activity, if (l.linked) Strings.LIVE_TITLE else Strings.LIVE_CONNECT_TITLE, 17f, Ui.BRIGHT, bold = true).apply { setPadding(dp(10f), 0, 0, 0) })
        }
        card.addView(head)
        if (!l.linked) {
            line(Ui.text(activity, Strings.LIVE_HOW, 14f, Ui.TEXT))
            line(Ui.text(activity, Strings.LIVE_BEFORE, 13f, Ui.QUIET), 6f)
            return
        }
        val (word, color) = when (l.state) {
            ClaudeLive.State.LIVE -> Strings.LIVE_ON to Ui.GREEN
            ClaudeLive.State.OFFLINE -> Strings.LIVE_OFFLINE to Ui.YELLOW
            else -> Strings.LIVE_CONNECTING to Ui.QUIET
        }
        line(Ui.row(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(Ui.BG, 14f, activity)
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            addView(dot(color), LinearLayout.LayoutParams(dp(10f), dp(10f)))
            addView(Ui.column(activity).apply {
                setPadding(dp(12f), 0, 0, 0)
                addView(Ui.text(activity, word, 14f, Ui.BRIGHT, bold = true))
                if (l.state == ClaudeLive.State.LIVE) addView(Ui.text(activity, Strings.LIVE_ON_ABOUT, 13f, Ui.QUIET))
            })
        }, 14f)
        line(Ui.text(activity, Strings.LIVE_USE, 13f, Ui.QUIET))
        line(Ui.row(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.text(activity, Strings.LIVE_SHOW_LOOKS, 14f, Ui.TEXT), LinearLayout.LayoutParams(0, -2, 1f))
            addView(switch(l.showLooks, Strings.LIVE_SHOW_LOOKS).apply { setOnClickListener { l.showLooks = !l.showLooks; fill() } })
        }, 12f)
        line(Ui.row(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.text(activity, Strings.liveLinkedAt((System.currentTimeMillis() - l.linkedAt) / 1000), 13f, Ui.QUIET), LinearLayout.LayoutParams(0, -2, 1f))
            addView(Ui.text(activity, Strings.LIVE_UNLINK, 13f, Ui.ACTION).apply {
                setPadding(dp(8f), dp(6f), 0, dp(6f))
                setOnClickListener { l.unlink(); fill() }
            })
        }, 10f)
    }

    private fun status(): String = when (cloud.state) {
        CloudNow.State.OFF -> Strings.CLOUD_OFF
        CloudNow.State.UPLOADING -> Strings.CLOUD_UPLOADING
        CloudNow.State.OFFLINE -> Strings.CLOUD_OFFLINE
        CloudNow.State.WAITING -> Strings.CLOUD_WAITING
        CloudNow.State.DONE -> if (cloud.sentAt == 0L) Strings.CLOUD_NONE_YET
            else Strings.cloudSent((System.currentTimeMillis() - cloud.sentAt) / 1000, cloud.sentPage + 1)
    }

    private fun backupStatus(b: CloudBackup): String = when (b.state) {
        CloudBackup.State.OFF -> Strings.BACKUP_OFF
        CloudBackup.State.RUNNING -> Strings.backupRunning(b.running ?: "")
        CloudBackup.State.OFFLINE -> Strings.backupOffline(b.pending)
        CloudBackup.State.PENDING -> Strings.backupPending(b.pending)
        CloudBackup.State.DONE -> if (!b.counted) Strings.BACKUP_LOOKING else Strings.backupDone(b.total, b.doneAt.takeIf { it > 0 }?.let { (System.currentTimeMillis() - it) / 1000 })
    }

    private fun rule() = card.addView(View(activity).apply { setBackgroundColor(Ui.MUTED) },
        LinearLayout.LayoutParams(-1, dp(1f)).apply { topMargin = dp(14f) })

    private fun line(view: View, top: Float = 10f) =
        card.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })

    private fun switch(on: Boolean, name: String): View = FrameLayout(activity).apply {
        background = Ui.rounded(if (on) Ui.ACTION else Ui.MUTED, 14f, activity)
        addView(View(activity).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (on) Ui.BG else Ui.QUIET) } },
            FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER_VERTICAL or if (on) Gravity.END else Gravity.START).apply {
                leftMargin = dp(4f); rightMargin = dp(4f)
            })
        layoutParams = LinearLayout.LayoutParams(dp(48f), dp(28f))
        contentDescription = name
    }

    private fun dp(v: Float) = Ui.dp(activity, v)

    companion object {
        /** The backup's line, as in the approved design (fase6b-2-estados). */
        fun look(state: CloudBackup.State): Pair<String, Int> = when (state) {
            CloudBackup.State.OFF -> "cloud-off" to Ui.QUIET
            CloudBackup.State.PENDING -> "cloud" to Ui.QUIET
            CloudBackup.State.RUNNING -> "cloud-up" to Ui.ACTION
            CloudBackup.State.DONE -> "cloud-done" to Ui.GREEN
            CloudBackup.State.OFFLINE -> "cloud-off" to Ui.YELLOW
        }

        /** The connector's states: green live, yellow without a line, grey while connecting. */
        fun look(state: ClaudeLive.State): Pair<String, Int> = when (state) {
            ClaudeLive.State.LIVE -> "cloud-done" to Ui.GREEN
            ClaudeLive.State.OFFLINE -> "cloud-off" to Ui.YELLOW
            else -> "cloud" to Ui.QUIET
        }

        /** Icon and colour of each state, as in the approved design (fase6-3-estados). */
        fun look(state: CloudNow.State): Pair<String, Int> = when (state) {
            CloudNow.State.OFF -> "cloud-off" to Ui.QUIET
            CloudNow.State.WAITING -> "cloud" to Ui.QUIET
            CloudNow.State.UPLOADING -> "cloud-up" to Ui.ACTION
            CloudNow.State.DONE -> "cloud-done" to Ui.GREEN
            CloudNow.State.OFFLINE -> "cloud-off" to Ui.YELLOW
        }
    }
}
