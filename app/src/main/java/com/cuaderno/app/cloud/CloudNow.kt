package com.cuaderno.app.cloud

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import cuaderno.core.ShowRule
import java.util.Date
import java.util.concurrent.Executors

/**
 * The page being viewed, kept in the Drive for Claude (phase 6, slice 1). [ShowRule] says when;
 * this schedules the one wake-up it asks for, draws the page and uploads it off the main
 * thread, and keeps the state the top bar's cloud shows. Nothing runs while the app is closed,
 * and nothing repeats by itself. Main thread only, except where it says.
 */
class CloudNow(
    private val prefs: SharedPreferences,
    private val access: Access,
    private val drive: DriveNow = DriveNow(PrefIds(prefs)),
    private val rule: ShowRule = ShowRule(),
    private val clock: () -> Long = { SystemClock.uptimeMillis() },
) {
    enum class State { OFF, WAITING, UPLOADING, DONE, OFFLINE }

    /** What the picture is named by: subject, notebook, page. */
    class Label(val subject: String?, val title: String)

    /** Claude sees the page live (the connector): nothing goes up while this says so. */
    var paused: () -> Boolean = { false }
    /** Called on the main thread whenever [state] may have changed. */
    var onState: () -> Unit = {}
    /** Just connected: the backup can start too. */
    var onConnected: () -> Unit = {}
    /** Connecting did not work: the screen says so. */
    var onConnectFailed: () -> Unit = {}

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "cuaderno-cloud") }
    private var inFlight = 0
    private var lastFailed = false
    private var label = Label(null, "")
    private var inView: ShowRule.Shown? = null

    val connected: Boolean get() = prefs.getBoolean(CONNECTED, false)
    val on: Boolean get() = connected && prefs.getBoolean(ON, true)
    val account: String? get() = prefs.getString(ACCOUNT, null)
    /** When the last picture went up (wall clock), and which page it was, from 0. */
    val sentAt: Long get() = prefs.getLong(SENT_AT, 0L)
    val sentPage: Int get() = prefs.getInt(SENT_PAGE, -1)

    val state: State get() = when {
        !on -> State.OFF
        inFlight > 0 -> State.UPLOADING
        lastFailed && rule.pending -> State.OFFLINE
        rule.pending -> State.WAITING
        else -> State.DONE
    }

    private val tick = Runnable { if (!paused()) rule.due(clock())?.let { upload(it) } }

    // --- what happens on the page ----------------------------------------------------------

    fun changed(now: ShowRule.Shown, name: Label) {
        inView = now; label = name
        if (!on || paused()) return
        rule.changed(now, clock()); schedule()
    }

    fun turned(now: ShowRule.Shown, name: Label) {
        inView = now; label = name
        if (!on || paused()) return
        rule.turned(now, clock()); schedule()
    }

    /**
     * The cloud tapped: [now], the page in view, goes up at once, changed or not, without the
     * 20 s wait (Juanma, 2026-12-02: he taps it before asking Claude). Given by the screen, so
     * a notebook just opened, not yet written on or turned, goes too. False when it is off.
     */
    fun sendNow(now: ShowRule.Shown?, name: Label): Boolean {
        if (!on) return false
        main.removeCallbacks(tick)
        if (now != null) {
            inView = now; label = name
            // The rule knows it is the page shown: if the upload fails it stays pending, and
            // the cloud says "sin conexión" instead of looking done.
            rule.changed(now, clock())
            upload(now)
        }
        onState()
        return true
    }

    /** Leaving the notebook or the app: what is pending goes now. */
    fun leaving() {
        main.removeCallbacks(tick)
        if (on && !paused()) rule.leaving()?.let { upload(it) }
        onState()
    }

    private fun schedule() {
        main.removeCallbacks(tick)
        rule.dueAt?.let { main.postDelayed(tick, (it - clock()).coerceAtLeast(0)) }
        onState()
    }

    // --- the switch and the account ------------------------------------------------------------

    fun setOn(value: Boolean) {
        prefs.edit().putBoolean(ON, value).apply()
        main.removeCallbacks(tick)
        rule.reset()
        if (value) inView?.let { upload(it) }
        onState()
    }

    fun connect(activity: Activity) = access.connect(activity) { ok -> if (ok) connectedNow() else onConnectFailed() }

    /** Google's screens came back ([data] null when he backed out). */
    fun connectResult(data: Intent?) { if (data != null && access.connected(data)) connectedNow() else onConnectFailed() }

    private fun connectedNow() {
        prefs.edit().putBoolean(CONNECTED, true).putBoolean(ON, true).apply()
        rule.reset()
        worker.execute {
            val email = (access.token() as? Access.Token.Ok)?.let { runCatching { drive.account(it.value) }.getOrNull() }
            if (email != null) prefs.edit().putString(ACCOUNT, email).apply()
            main.post { onState() }
        }
        inView?.let { upload(it) }
        onState()
        onConnected()
    }

    /** Forgets the account here; the files already in the Drive stay. */
    fun disconnect() {
        main.removeCallbacks(tick)
        rule.reset()
        prefs.edit().remove(CONNECTED).remove(ACCOUNT).remove(SENT_AT).remove(SENT_PAGE)
            .remove(PrefIds.FOLDER).remove(PrefIds.FILE).apply()
        onState()
    }

    // --- the upload ------------------------------------------------------------------------------

    private fun upload(what: ShowRule.Shown) {
        val name = label
        inFlight++
        onState()
        worker.execute {
            val outcome = try {
                when (val token = access.token()) {
                    is Access.Token.Ok -> {
                        val png = NowImage.png(what.page, NowImage.caption(name.subject, name.title, what.index, what.total, Date()))
                        drive.put(token.value, png)
                        Access.Token.Ok("")
                    }
                    else -> token
                }
            } catch (e: Exception) {
                Access.Token.Failed
            }
            main.post {
                inFlight--
                when (outcome) {
                    is Access.Token.Ok -> {
                        rule.sent(what)
                        lastFailed = false
                        prefs.edit().putLong(SENT_AT, System.currentTimeMillis()).putInt(SENT_PAGE, what.index).apply()
                    }
                    Access.Token.Connect -> { rule.failed(); lastFailed = false; prefs.edit().remove(CONNECTED).apply() }
                    Access.Token.Failed -> { rule.failed(); lastFailed = true }
                }
                onState()
            }
        }
    }

    /** Waits for uploads asked for so far (their results still go through the main thread). For tests. */
    fun awaitUploads() = worker.submit {}.get()

    /** The Drive ids in the app's preferences. */
    class PrefIds(private val prefs: SharedPreferences) : DriveNow.Ids {
        override var folder: String?
            get() = prefs.getString(FOLDER, null)
            set(v) { prefs.edit().putString(FOLDER, v).apply() }
        override var file: String?
            get() = prefs.getString(FILE, null)
            set(v) { prefs.edit().putString(FILE, v).apply() }

        companion object {
            const val FOLDER = "cloud_folder"
            const val FILE = "cloud_file"
        }
    }

    companion object {
        const val CONNECTED = "cloud_connected"
        const val ON = "cloud_on"
        const val ACCOUNT = "cloud_account"
        const val SENT_AT = "cloud_sent_at"
        const val SENT_PAGE = "cloud_sent_page"
    }
}
