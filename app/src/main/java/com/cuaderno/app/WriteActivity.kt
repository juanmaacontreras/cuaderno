package com.cuaderno.app

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import com.cuaderno.app.page.Clipboard
import com.cuaderno.app.page.PageView
import com.cuaderno.app.page.Render
import com.cuaderno.app.cloud.CloudNow
import com.cuaderno.app.cloud.CloudBackup
import com.cuaderno.app.cloud.CloudPanel
import com.cuaderno.app.cloud.RestorePanel
import com.cuaderno.app.cloud.GoogleAccess
import com.cuaderno.app.cloud.ClaudeLive
import com.cuaderno.app.cloud.NowImage
import cuaderno.core.Live
import cuaderno.core.Reading
import com.juanma.kit.Ui
import com.juanma.kit.Updater
import cuaderno.core.Document
import cuaderno.core.Library
import cuaderno.core.ShowRule
import cuaderno.core.Tool
import cuaderno.core.Trash
import java.io.File
import kotlin.concurrent.thread

/**
 * The writing screen: tools down the left edge, the notebook taking the rest
 * (the layout Juanma picked, the one he has in Samsung Notes). It opens the
 * notebook it is given ([NOTEBOOK]), or the last one; the bar's top button
 * goes to the library.
 */
class WriteActivity : Activity() {
    /** The pen's first colour is the paper's plain ink; the rest read on both papers. */
    private val colors get() = if (page.tool == Tool.HIGHLIGHTER && !page.lassoing) Render.HIGHLIGHTS
        else listOf(Render.ink(page.darkPaper), Ui.ACCENT_DEEP, Ui.RED, Ui.GREEN_DEEP, Ui.ORANGE)
    private val prefs by lazy { getSharedPreferences("cuaderno", MODE_PRIVATE) }
    /**
     * Widths in page points. Pen: about 0.25, 0.4 and 0.65 mm on paper. Highlighter:
     * about 2, 3.5 and 5 mm (a grid square is 5 mm).
     */
    private val widths get() = if (page.tool == Tool.HIGHLIGHTER) listOf(6f, 10f, 14f) else listOf(0.7f, 1.1f, 1.8f)
    /** What each tool was last set to (colour, width), so switching tools brings it back. */
    private val chosen = mutableMapOf(Tool.HIGHLIGHTER to Pair(Ui.YELLOW, 10f))
    private val updater = Updater("juanmaacontreras/cuaderno")

    private lateinit var store: Store
    private lateinit var file: File
    private lateinit var trash: Trash
    lateinit var document: Document
        private set
    lateinit var page: PageView
        private set
    private lateinit var recorder: Recorder
    /** The tools down the left edge. */
    lateinit var bar: LinearLayout
        private set
    private lateinit var widthPanel: LinearLayout
    /** Undo, redo, picture, paste, PDF, paper and ⋯: top right, over the page. */
    private lateinit var actions: LinearLayout
    /** Along the top, floating over the page: "‹ Materia · Cuaderno" to the library, the page, the actions. */
    private lateinit var whereChip: LinearLayout
    private lateinit var pageChip: LinearLayout
    private lateinit var actionsChip: LinearLayout
    lateinit var where: TextView
    private lateinit var pageNumber: TextView
    /** The page and everything floating over it. */
    lateinit var area: FrameLayout
        private set
    private var subject: String? = null
    lateinit var pages: PagesPanel
        private set
    private lateinit var notice: TextView
    /** Something of Claude's just came in (phase 7): what, and a way to it or back. */
    lateinit var claudeNotice: LinearLayout
        private set
    private lateinit var claudeText: TextView
    private lateinit var claudeAction: TextView
    private val hideClaudeNotice = Runnable { claudeNotice.visibility = View.GONE }
    /** Claude's deliveries for the open notebook (phase 7). */
    lateinit var inbox: com.cuaderno.app.cloud.ClaudeInbox
        private set
    /** When the notebook last changed: the pen counts as still [ClaudeInbox.STILL] after it. */
    private var lastChange = 0L
    private val lookTick = object : Runnable {
        override fun run() {
            page.removeCallbacks(this)
            if (!resumed) return
            val still = android.os.SystemClock.uptimeMillis() - lastChange >= com.cuaderno.app.cloud.ClaudeInbox.STILL
            // Writing: never in the way of the pen; looked at once it rests.
            if (!still) { page.postDelayed(this, com.cuaderno.app.cloud.ClaudeInbox.STILL); return }
            lookForClaude(now = true)
            page.postDelayed(this, com.cuaderno.app.cloud.ClaudeInbox.EVERY)
        }
    }
    private lateinit var updateButton: TextView
    private var update: Updater.Release? = null
    /** The page being viewed, kept in the Drive for Claude (phase 6). */
    lateinit var cloud: CloudNow
        private set
    lateinit var cloudPanel: CloudPanel
    lateinit var backup: CloudBackup
    lateinit var restorePanel: RestorePanel
        private set
    /** Claude, live (the connector): the socket while this notebook is in front. */
    lateinit var live: ClaudeLive
        private set
    /** Until when the cloud glows purple: Claude just looked. */
    private var lookingUntil = 0L
    private val endLook = Runnable { renderActions() }
    /** Draws the pages Claude asks for, behind the pen. */
    private val liveWorker = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "cuaderno-live").apply { priority = Thread.MIN_PRIORITY } }
    /** Between onResume and onPause: only then can the installer open. */
    private var resumed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val library = Library(LibraryActivity.notebooks(this))
        // The first notebook, from before there were more, kept its name: it stays where it is.
        // With no last one (it went to the trash), the latest changed; with none at all, a first one.
        val file = intent.getStringExtra(NOTEBOOK)?.let { File(it) } ?: library.last
            ?: library.notebooks().firstOrNull { it.problem == null }?.file ?: File(library.root, "cuaderno.cuaderno")
        this.file = file
        subject = library.subjectOf(file)
        trash = LibraryActivity.trash(this, library)
        store = Store(file)
        document = store.load()
        library.last = file

        page = PageView(this, lowLatency)
        page.document = document
        // Light paper unless he chose dark (Juanma, 2026-11-16: light is what he is used to).
        page.darkPaper = prefs.getBoolean("dark_paper", false)
        page.color = Render.ink(page.darkPaper)
        // Starting to write puts the widths away: the page is for writing, not for a panel in the way.
        page.onPenDown = { if (widthPanel.visibility == View.VISIBLE) widthPanel.visibility = View.GONE }
        page.onChange = {
            lastChange = android.os.SystemClock.uptimeMillis()
            cloudChanged()
            store.saveSoon(document)
            renderBar()
            // The thumbnails follow the writing a moment later, not on every stroke.
            if (pages.open) {
                page.removeCallbacks(refreshPages)
                page.postDelayed(refreshPages, 800)
            }
        }
        pages = PagesPanel(this, page, { document }, { changed() }) { trashPage(it) }
        cloud = CloudNow(prefs, GoogleAccess(this))
        backup = CloudBackup.of(this)
        restorePanel = RestorePanel(this, backup.access, backup.library) { backup.source(it) }
        restorePanel.onRestored = { backup.soon() }
        cloudPanel = CloudPanel(this, cloud, backup, { restorePanel.show() },
            // The tap also brings the notebook's other pages up to date in the backup, so an
            // exercise that started on the page before is there for Claude as written.
            onSent = { store.saveNow(document); backup.soon(); lookForClaude(now = true) }) { shown()?.let { it to cloudLabel() } }
        inbox = claudeInbox ?: com.cuaderno.app.cloud.ClaudeInbox(prefs, GoogleAccess.forClaude(this))
        inbox.onDelivery = { id, delivery, picture ->
            // Only into the notebook it was for, still open.
            if (id == document.id) document.receive(delivery, picture)?.let { received(it) }
        }
        inbox.onState = { cloudPanel.refresh() }
        cloudPanel.inbox = inbox
        backup.onState = { cloudPanel.refresh() }
        live = claudeLive ?: ClaudeLive(prefs)
        live.onState = { renderActions(); cloudPanel.refresh() }
        live.onRequest = { request, reply -> answerClaude(request, reply) }
        cloudPanel.live = live
        cloudPanel.looking = { android.os.SystemClock.uptimeMillis() < lookingUntil }
        // Claude sees the page live: nothing to upload just in case.
        cloud.paused = { live.state == ClaudeLive.State.LIVE }
        cloud.onConnected = { backup.soon() }
        cloud.onState = { renderActions(); cloudPanel.refresh() }
        cloud.onConnectFailed = { toast(Strings.CLOUD_CONNECT_FAILED) }
        page.onPageShown = { pages.markCurrent(it); showPage(it); shown()?.let { cloud.turned(it, cloudLabel()) }; lookForClaude() }
        page.onSelect = { renderBar() }
        page.onAddPage = { document.addPage(); changed() }
        page.canPaste = { Clipboard.clip != null || Pasted.hasSomething(this) }
        page.onPasteAt = { x, y -> pasteAt(x, y) }
        recorder = Recorder(this)
        recorder.addView(page, FrameLayout.LayoutParams(-1, -1))

        // The floating look (2026-12-03, docs/design/refresco.html): the sheet fills the
        // screen, the tools float in a capsule on the left and three pills along the top.
        bar = Ui.floatingColumn(this)
        actions = Ui.row(this)
        where = Ui.text(this, "", 14f, Ui.BRIGHT, bold = true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            val pad = Ui.dp(this@WriteActivity, 12f)
            setPadding(pad, 0, pad, 0)
        }
        whereChip = Ui.chip(this).apply {
            addView(View(this@WriteActivity).apply { background = com.juanma.kit.Icons.drawable("back", Ui.TEXT) },
                LinearLayout.LayoutParams(Ui.dp(this@WriteActivity, 20f), Ui.dp(this@WriteActivity, 20f)).apply {
                    marginStart = Ui.dp(this@WriteActivity, 8f)
                })
            addView(where)
            setOnClickListener { toLibrary() }
        }
        pageNumber = Ui.text(this, "", 14f, Ui.BRIGHT, bold = true).apply {
            val pad = Ui.dp(this@WriteActivity, 14f)
            setPadding(pad, 0, pad, 0)
        }
        pageChip = Ui.chip(this).apply { addView(pageNumber) }
        actionsChip = Ui.chip(this).apply { addView(actions) }
        widthPanel = Ui.row(this).apply {
            Ui.float(this, 22f)
            val pad = Ui.dp(this@WriteActivity, 4f)
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
        }
        notice = Ui.text(this, "", 13f, Ui.YELLOW).apply {
            Ui.float(this, 14f)
            val pad = Ui.dp(this@WriteActivity, 12f)
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
        }
        updateButton = Ui.pill(this, Strings.UPDATE, true) { installUpdate() }.apply { visibility = View.GONE }
        claudeText = Ui.text(this, "", 15f, Ui.BRIGHT).apply { setPadding(Ui.dp(this@WriteActivity, 10f), 0, Ui.dp(this@WriteActivity, 18f), 0) }
        claudeAction = Ui.text(this, "", 15f, Ui.ACCENT, bold = true)
        claudeNotice = Ui.row(this).apply {
            Ui.float(this, 22f)
            setPadding(Ui.dp(this@WriteActivity, 16f), Ui.dp(this@WriteActivity, 12f), Ui.dp(this@WriteActivity, 16f), Ui.dp(this@WriteActivity, 12f))
            addView(View(this@WriteActivity).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(com.cuaderno.app.page.Render.CLAUDE)
                }
            }, LinearLayout.LayoutParams(Ui.dp(this@WriteActivity, 10f), Ui.dp(this@WriteActivity, 10f)))
            addView(claudeText)
            addView(claudeAction)
            visibility = View.GONE
        }

        val edge = Ui.dp(this, EDGE)
        val capsule = Ui.dp(this, CAPSULE)
        val beside = edge + capsule + Ui.dp(this, 10f)
        val below = edge + Ui.dp(this, 44f) + Ui.dp(this, 10f)
        page.chrome(beside.toFloat(), below.toFloat())
        area = FrameLayout(this).apply {
            addView(recorder, FrameLayout.LayoutParams(-1, -1))
            addView(pages.view, FrameLayout.LayoutParams(Ui.dp(this@WriteActivity, 196f), -1, Gravity.START).apply {
                setMargins(beside, below, 0, edge)
            })
            addView(bar, FrameLayout.LayoutParams(capsule, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply {
                marginStart = edge
            })
            addView(whereChip, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
                setMargins(edge, edge, 0, 0)
            })
            addView(pageChip, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = edge })
            addView(actionsChip, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
                setMargins(0, edge, edge, 0)
            })
            addView(widthPanel, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = beside })
            addView(updateButton, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, below, edge, 0) })
            addView(notice, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(beside, 0, edge, edge) })
            addView(claudeNotice, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = Ui.dp(this@WriteActivity, 28f)
            })
        }
        moreLayer = FrameLayout(this).apply { visibility = View.GONE; setOnClickListener { closeMore() } }
        setContentView(FrameLayout(this).apply {
            addView(area, FrameLayout.LayoutParams(-1, -1))
            addView(moreLayer, FrameLayout.LayoutParams(-1, -1))
            // A page's menu, over everything (bar included) so a tap anywhere else closes it.
            addView(pages.menuLayer, FrameLayout.LayoutParams(-1, -1))
            addView(cloudPanel.layer, FrameLayout.LayoutParams(-1, -1))
            addView(restorePanel.layer, FrameLayout.LayoutParams(-1, -1))
        })
        renderBar()
        showProblem(store.problem?.let { Strings.UNREADABLE + it })
    }

    /**
     * The whole screen is the page: no clock and icons above, no gesture line
     * below (as Samsung Notes does). A swipe from the edge brings them back
     * for a moment. Asked again on focus because a dialog or the keyboard
     * returns them.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        fastestScreen()
        Screen.fullscreen(this)
    }

    /**
     * Asks for the screen's fastest mode at its current size (90 Hz on the Tab S10 FE).
     * The page is drawn on its own surface, and Android picks the refresh rate from how
     * regularly a surface is fed: without asking, it can settle on 60 for this one.
     */
    private fun fastestScreen() {
        @Suppress("DEPRECATION") val display = windowManager.defaultDisplay ?: return  // Activity.display needs API 30
        val now = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        if (window.attributes.preferredDisplayModeId != best.modeId) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        // Opening the app: anything left from last time (a cut, a notebook deleted in the library).
        backup.soon()
        updater.check(this) { offer(it) }
        // Claude may have written while the app was away.
        lookForClaude(now = true)
        live.start()
        page.removeCallbacks(lookTick)
        page.postDelayed(lookTick, com.cuaderno.app.cloud.ClaudeInbox.EVERY)
    }

    /**
     * Claude asked through the connector (docs/conector.md): a page drawn as it is now, or
     * marks into this notebook. Main thread; the drawing goes behind the pen.
     */
    private fun answerClaude(request: Live.Request, reply: (String) -> Unit) {
        when (request) {
            is Live.Request.Bad -> reply(Live.refuse(request.id, request.why))
            is Live.Request.Look -> {
                val all = document.pages
                val at = request.page?.minus(1) ?: page.currentPage.coerceIn(0, (all.size - 1).coerceAtLeast(0))
                val sheet = all.getOrNull(at)
                if (sheet == null) { reply(Live.refuse(request.id, Strings.LIVE_NO_PAGE)); return }
                val caption = NowImage.caption(subject, document.title.ifBlank { Strings.UNTITLED }, at, all.size, java.util.Date())
                val from = if (request.recent) Reading.recent(sheet) else 0f
                val notebook = document.id
                looked(at)
                liveWorker.execute {
                    val shot = NowImage.shot(sheet, caption, from)
                    var text = if (Reading.cut(sheet)) "$caption · ${NowImage.BLANK}" else caption
                    if (from > 0f) text += "\n" + Strings.liveCrop(shot.top)
                    reply(Live.answer(request.id, text, shot.png, notebook))
                }
            }
            is Live.Request.Write -> {
                if (request.notebook != null && request.notebook != document.id) { reply(Live.later(request.id, Strings.LIVE_OTHER_NOTEBOOK)); return }
                val target = request.delivery.page
                if (target != null && target !in 1..document.pages.size) { reply(Live.refuse(request.id, Strings.LIVE_NO_PAGE)); return }
                val got = document.receive(request.delivery, null)
                if (got == null) { reply(Live.answer(request.id, Strings.LIVE_ALREADY)); return }
                received(got)
                reply(Live.answer(request.id, got.marked?.let { Strings.liveMarked(it + 1, got.marks) } ?: Strings.LIVE_ALREADY))
            }
        }
    }

    /** Claude just looked at page [at]: the cloud glows for a moment and says which page. */
    private fun looked(at: Int) {
        if (!live.showLooks) return
        lookingUntil = android.os.SystemClock.uptimeMillis() + LOOK_GLOW
        renderActions()
        page.removeCallbacks(endLook)
        page.postDelayed(endLook, LOOK_GLOW + 50)
        toast(Strings.liveLooked(at + 1))
    }

    /** Asks the Drive whether Claude left something for this notebook. */
    private fun lookForClaude(now: Boolean = false) { inbox.look(document.id, document.delivered, now) }

    private fun offer(release: Updater.Release) {
        update = release
        if (!updater.isDownloading()) updateButton.text = updateLabel(release)
        if (updateButton.visibility != View.VISIBLE) Ui.reveal(updateButton)
    }

    /** The menu's version line, tapped: asks GitHub now and says what it found. */
    private fun checkNow() {
        val installed = updater.installedVersion(this)
        thread(name = "update-check-now") {
            val release = updater.latest()
            runOnUiThread {
                when {
                    release == null -> toast(Strings.UPDATE_UNKNOWN)
                    release.version > installed -> offer(release)
                    else -> toast(Strings.upToDate(installed))
                }
            }
        }
    }

    /** Leaving the screen is the last sure moment before the system may kill the app. */
    override fun onPause() {
        super.onPause()
        resumed = false
        page.removeCallbacks(lookTick)
        live.stop()
        store.saveNow(document)
        showProblem(store.problem?.let { Strings.SAVE_FAILED + it })
        cloud.leaving()
        // Saved just above: what changed in this notebook (and anything left from before) goes up.
        backup.soon()
    }

    /** What Claude would see now: this notebook's page in view, as it is. */
    private fun shown(): ShowRule.Shown? {
        val all = document.pages
        val at = page.currentPage.coerceIn(0, (all.size - 1).coerceAtLeast(0))
        val sheet = all.getOrNull(at) ?: return null
        return ShowRule.Shown(file.path, at, all.size, sheet)
    }

    private fun cloudLabel() = CloudNow.Label(subject, document.title.ifBlank { Strings.UNTITLED })

    private fun cloudChanged() { shown()?.let { cloud.changed(it, cloudLabel()) } }

    // --- the bar ------------------------------------------------------------------

    private fun renderBar() {
        bar.removeAllViews()
        // Saved on the way out (onPause), as when leaving the app.
        bar.addView(Ui.tool(this, "pages", on = pages.open) {
            pages.toggle()
            widthPanel.visibility = View.GONE
            renderBar()
        })
        bar.addView(Ui.divider(this))
        for ((tool, icon) in listOf(Tool.PEN to "pen", Tool.HIGHLIGHTER to "highlighter")) {
            val inUse = !page.erasing && !page.lassoing && page.tool == tool
            bar.addView(Ui.tool(this, icon, on = inUse) {
                if (inUse) {
                    // Tapping the tool in use opens its widths, as in Samsung Notes.
                    if (widthPanel.visibility == View.VISIBLE) widthPanel.visibility = View.GONE else Ui.reveal(widthPanel, 0f)
                } else {
                    use(tool)
                    widthPanel.visibility = View.GONE
                }
                renderBar()
            })
        }
        bar.addView(Ui.tool(this, "eraser", on = page.erasing) {
            page.erasing = true
            page.lassoing = false
            widthPanel.visibility = View.GONE
            renderBar()
        })
        bar.addView(Ui.tool(this, if (page.rectangle) "select" else "lasso", on = page.lassoing) {
            // Tapped again it switches between the rectangle and the loop.
            if (page.lassoing) page.rectangle = !page.rectangle
            page.lassoing = true
            page.erasing = false
            widthPanel.visibility = View.GONE
            renderBar()
        })
        bar.addView(Ui.divider(this))
        for (option in colors) {
            // With the lasso, the ring is on the colour of what it took.
            val current = if (page.lassoing) page.selectionColor?.let { Render.shown(it, page.darkPaper) == option } == true
                else !page.erasing && Render.shown(page.color, page.darkPaper) == option
            bar.addView(Ui.swatch(this, option, 22f, current) {
                // A colour with something taken recolours it; otherwise it is the pen's next colour.
                if (!(page.lassoing && page.recolor(option))) {
                    // The lasso shows the pen's colours: one of them goes back to the pen.
                    if (page.lassoing) use(Tool.PEN)
                    page.color = option
                    page.erasing = false
                    page.lassoing = false
                }
                renderBar()
            })
        }

        bar.addView(Ui.divider(this))
        // Undo and redo down here, by the hand (2026-12-03).
        bar.addView(Ui.tool(this, "undo", dim = !document.canUndo) { document.undo(); changed() })
        bar.addView(Ui.tool(this, "redo", dim = !document.canRedo) { document.redo(); changed() })

        val title = document.title.ifBlank { Strings.UNTITLED }
        where.text = subject?.let { "$it · $title" } ?: title
        showPage(page.currentPage)
        renderActions()

        widthPanel.removeAllViews()
        val marker = page.tool == Tool.HIGHLIGHTER
        for (option in widths) {
            val size = if (marker) 6f + option * 1.2f else 3f + option * 6f
            widthPanel.addView(Ui.swatch(this, if (marker) page.color else Ui.TEXT, size, page.widthPt == option) {
                page.widthPt = option
                widthPanel.visibility = View.GONE
                renderBar()
            })
        }
    }

    /** The top bar's actions: the cloud, then what is done every day, each with its icon (2026-12-01); the rare ones under ⋯. */
    private fun renderActions() {
        actions.removeAllViews()
        actions.addView(cloudPanel.button())
        actions.addView(Ui.tool(this, "image") { pickPicture() })
        actions.addView(Ui.tool(this, "paste") { pasteAt(page.width / 2f, page.height / 2f) })
        actions.addView(Ui.tool(this, "pdf") { export() })
        actions.addView(Ui.tool(this, "contrast") {
            page.darkPaper = !page.darkPaper
            prefs.edit().putBoolean("dark_paper", page.darkPaper).apply()
            renderBar()
        })
        lateinit var more: View
        more = Ui.tool(this, "more") { menu(more) }.apply { contentDescription = Strings.MORE }
        actions.addView(more)
    }

    /** The library, on this notebook's subject. Saved on the way out (onPause), as when leaving the app. */
    private fun toLibrary() {
        prefs.edit().putString(LibraryActivity.SHOWN, subject ?: Library.NO_SUBJECT).apply()
        startActivity(Intent(this, LibraryActivity::class.java))
        finish()
    }

    private fun showPage(n: Int) {
        val total = document.pages.size
        pageNumber.text = if (total > 1) Strings.pageOf((n + 1).coerceAtMost(total), total) else ""
        pageChip.visibility = if (total > 1) View.VISIBLE else View.GONE
    }

    /** Switches the stylus to [tool] with the colour and width it had last time. */
    private fun use(tool: Tool) {
        page.erasing = false
        page.lassoing = false
        if (page.tool == tool) return
        chosen[page.tool] = Pair(page.color, page.widthPt)
        page.tool = tool
        val (color, width) = chosen[tool] ?: Pair(Render.ink(page.darkPaper), 1.1f)
        page.color = color
        page.widthPt = width
    }

    private val refreshPages = Runnable { pages.refresh() }

    /** Kept in the trash first; only once it is there does it leave the notebook. Undo brings it back here too. */
    private fun trashPage(index: Int) {
        val sheet = document.pages.getOrNull(index) ?: return
        try {
            trash.page(file, document.title, index, sheet, Screen.now())
        } catch (e: Exception) {
            toast(Strings.TRASH_FAILED)
            return
        }
        document.remove(index)
        changed()
        toast(Strings.TRASHED_PAGE)
    }

    /** Undo, redo and the pages panel change the notebook from outside the page. */
    private fun changed() {
        lastChange = android.os.SystemClock.uptimeMillis()
        page.document = document
        cloudChanged()
        store.saveSoon(document)
        renderBar()
        pages.refresh()
    }

    @Deprecated("Still the simplest way back on every Android it runs on")
    override fun onBackPressed() {
        if (moreLayer.visibility == View.VISIBLE) {
            closeMore()
        } else if (restorePanel.open) {
            restorePanel.close()
        } else if (pages.open) {
            pages.close()
            renderBar()
        } else if (page.deselect()) {
            // Back lets go of what the lasso took before it leaves the notebook.
        } else {
            @Suppress("DEPRECATION") super.onBackPressed()
        }
    }


    /** Over everything while the ⋯ menu is open; a tap outside it closes it. */
    private lateinit var moreLayer: FrameLayout

    /** The ⋯ menu, in the app's own look: what is rarely needed (recording, fluency, the version). */
    private fun menu(anchor: View) {
        val box = Ui.menu(this)
        fun item(label: String, action: () -> Unit) = box.addView(Ui.menuItem(this, null, label) { closeMore(); action() })
        item(if (recorder.recording) Strings.RECORD_STOP else Strings.RECORD) {
            if (recorder.recording) stopRecording() else recorder.begin()
        }
        item(if (page.onFluency != null) Strings.FLUENCY_STOP else Strings.FLUENCY) {
            if (page.onFluency != null) {
                page.onFluency = null
                showProblem(null)
            } else {
                page.onFluency = { frames, worst, hz -> showProblem(Strings.fluency(frames, worst, hz)) }
            }
        }
        // Which version this is, and a way to look for a newer one without waiting.
        item(Strings.version(updater.installedVersion(this))) { checkNow() }
        // Under the actions, its right edge lined up with theirs.
        val edge = Ui.dp(this, EDGE)
        moreLayer.removeAllViews()
        moreLayer.addView(box, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            setMargins(0, (actionsChip.bottom.takeIf { it > 0 } ?: (edge + Ui.dp(this@WriteActivity, 44f))) + Ui.dp(this@WriteActivity, 6f), edge, 0)
        })
        moreLayer.visibility = View.VISIBLE
        Ui.reveal(box, 4f)
    }

    private fun closeMore() { moreLayer.visibility = View.GONE }

    /**
     * The gallery: Android's photo picker where there is one (13 and later: photos and
     * screenshots in a grid, no permission), the file picker otherwise or if it will not open.
     */
    private fun pickPicture() {
        val gallery = if (Build.VERSION.SDK_INT >= 33) Intent(MediaStore.ACTION_PICK_IMAGES) else null
        val files = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        for (pick in listOfNotNull(gallery, files)) {
            try {
                @Suppress("DEPRECATION") startActivityForResult(pick, PICK_PICTURE)
                return
            } catch (e: Exception) {
                // The next one.
            }
        }
        toast(Strings.PICTURE_FAILED)
    }

    /**
     * A finger held on the page and "Pegar" tapped: the newer of what the lasso copied and what
     * another app put on Android's clipboard, at that point. The clipboard is read only now
     * (Android hands it over only to the app in front, and says so).
     */
    private fun pasteAt(x: Float, y: Float) {
        val system = Pasted.systemIsNewer(Clipboard.clip != null, Pasted.hasSomething(this),
            Pasted.stamp(this), Clipboard.systemStamp)
        if (!system) {
            page.paste(x, y)
            renderBar()
            return
        }
        val clip = Pasted.current(this)
        if (Pasted.uris(clip).isEmpty()) {
            toast(Strings.PASTE_NONE)
            return
        }
        thread(name = "cuaderno-paste") {
            val ready = Pasted.picture(this, clip)
            runOnUiThread { if (ready == null) toast(Strings.PASTE_NONE) else place(ready, x, y) }
        }
    }

    private fun place(ready: Pictures.Ready, x: Float = page.width / 2f, y: Float = page.height / 2f) {
        widthPanel.visibility = View.GONE
        page.insertPicture(ready.name, ready.bytes, ready.width, ready.height, x, y)
        renderBar()
    }

    @Deprecated("Still the simplest way back on every Android it runs on")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == GoogleAccess.REQUEST) { cloud.connectResult(if (resultCode == RESULT_OK) data else null); return }
        if (requestCode == GoogleAccess.READ_REQUEST) { inbox.allowResult(if (resultCode == RESULT_OK) data else null); return }
        val uri = data?.data
        if (requestCode != PICK_PICTURE || resultCode != RESULT_OK || uri == null) return
        thread(name = "cuaderno-picture") {
            val ready = Pictures.prepare(this, uri)
            runOnUiThread { if (ready == null) toast(Strings.PICTURE_FAILED) else place(ready) }
        }
    }

    /**
     * Claude's delivery [got] was just taken into the open notebook: the page redrawn, saved,
     * and a notice for a few seconds. A statement offers "Deshacer" (only while nothing else
     * changed, or undo would take his own writing back); marks offer "Ver", which goes to them.
     */
    fun received(got: cuaderno.core.Received) {
        if (got.marked == null && got.added == null) { changed(); return }
        changed()
        val after = document.revision
        if (got.added != null) {
            claudeText.text = Strings.claudeAdded(got.added!! + 1)
            claudeAction.text = Strings.CLAUDE_UNDO
            claudeAction.setOnClickListener {
                if (document.revision == after) { document.undo(); changed() }
                claudeNotice.visibility = View.GONE
            }
            page.showPage(got.added!!)
        } else {
            val at = got.marked!!
            claudeText.text = Strings.claudeMarked(at + 1, got.marks)
            claudeAction.text = Strings.CLAUDE_SEE
            claudeAction.setOnClickListener { page.showPage(at); claudeNotice.visibility = View.GONE }
        }
        Ui.reveal(claudeNotice)
        claudeNotice.removeCallbacks(hideClaudeNotice)
        claudeNotice.postDelayed(hideClaudeNotice, 10_000)
    }

    private fun showProblem(text: String?) {
        notice.text = text ?: ""
        notice.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    // --- out of the app -------------------------------------------------------------

    private fun export() {
        val pages = document.pages
        val dark = page.darkPaper
        val name = document.title.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifEmpty { "cuaderno" }
        val file = File(cacheDir, "exports/$name.pdf")
        thread(name = "cuaderno-export") {
            val done = try { PdfExport.write(this, pages, file, dark) } catch (e: Exception) { null }
            runOnUiThread {
                when (done) {
                    true -> share(file, "application/pdf", Strings.EXPORT_SHARE)
                    false -> toast(Strings.EXPORT_EMPTY)
                    null -> toast(Strings.EXPORT_FAILED)
                }
            }
        }
    }

    /** Saves what the pen sent and opens "share", so it can go to the PC (Enlace: A la compu). */
    private fun stopRecording() {
        val recording = recorder.end()
        if (recording.samples.isEmpty()) {
            toast(Strings.RECORD_EMPTY)
            return
        }
        val file = File(cacheDir, "recordings/trazos-" + System.currentTimeMillis() + ".csv")
        file.parentFile?.mkdirs()
        file.writeText(recording.format())
        share(file, "text/csv", Strings.RECORD_SHARE)
    }

    private fun share(file: File, type: String, title: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, title))
    }

    private fun installUpdate() {
        val release = update ?: return
        updater.install(this, release) { state ->
            when (state) {
                Updater.State.NeedsPermission -> toast(Strings.UPDATE_PERMISSION)
                is Updater.State.Downloading -> updateButton.text = Strings.updateDownloading(state.percent)
                Updater.State.Ready -> {
                    updateButton.text = updateLabel(release)
                    // Android refuses to open the installer for an app off the screen:
                    // then the button says "Instalar" and the next tap opens it.
                    if (resumed && !updater.openInstaller(this, release)) toast(Strings.UPDATE_OPEN_FAILED)
                }
                Updater.State.Failed -> {
                    updateButton.text = updateLabel(release)
                    toast(Strings.UPDATE_FAILED)
                }
            }
        }
    }

    private fun updateLabel(release: Updater.Release) =
        (if (updater.isDownloaded(this, release)) Strings.UPDATE_INSTALL else Strings.UPDATE) + " · v" + release.version

    private fun toast(text: String) = Ui.say(this, text)

    companion object {
        /** Room between the floating tools and the screen's edge, and the capsule's width (dp). */
        private const val EDGE = 14f
        private const val CAPSULE = 60f
        /** The path of the notebook to open. */
        const val NOTEBOOK = "notebook"
        private const val PICK_PICTURE = 7
        /** The tests turn this off: the front buffer needs a real screen. */
        var lowLatency = true
        /** How long the cloud glows when Claude looks (ms). */
        private const val LOOK_GLOW = 2_000L
        /** Tests set their own, on a stand-in server. */
        var claudeLive: ClaudeLive? = null
        /** Tests set their own, on a stand-in Drive. */
        var claudeInbox: com.cuaderno.app.cloud.ClaudeInbox? = null
    }
}
