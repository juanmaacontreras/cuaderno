package com.cuaderno.app.cloud

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import cuaderno.core.Delivery
import cuaderno.core.FormatException
import java.util.concurrent.Executors

/**
 * What Claude leaves for the open notebook (phase 7): `claude-*.json` deliveries, and the
 * statements' pictures, in the notebook's folder in the Drive (docs/format.md). [look] asks the
 * Drive for the folder's list, off the main thread, and downloads only what this notebook has not
 * taken in; each new delivery comes back on the main thread through [onDelivery].
 *
 * When to look is the screen's: on opening, turning the page, tapping the cloud, and every
 * [EVERY] ms while the pen is still. Nothing runs while the app is closed. Main thread only,
 * except where it says.
 */
class ClaudeInbox(
    private val prefs: SharedPreferences,
    private val access: Access,
    private val drive: (String) -> DriveBackup = { DriveBackup(CloudNow.PrefIds(prefs), it) },
    private val clock: () -> Long = { SystemClock.uptimeMillis() },
) {
    /** A delivery for notebook [notebook], with its statement's picture when it has one. */
    var onDelivery: (notebook: String, delivery: Delivery, picture: ByteArray?) -> Unit = { _, _, _ -> }
    /** The permission changed (given, or taken back): the cloud's card shows it. */
    var onState: () -> Unit = {}

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "cuaderno-claude").apply { priority = Thread.MIN_PRIORITY } }
    private var busy = false
    private var lastLook = Long.MIN_VALUE / 2
    /** Files that could not be read, by Drive id: not downloaded again on every look. */
    private val broken = HashSet<String>()

    /** He allowed reading the Drive. Until then nothing is asked of Google. */
    val allowed: Boolean get() = prefs.getBoolean(ALLOWED, false)

    /**
     * Looks for new deliveries for notebook [id], of which [delivered] came in already. Skipped
     * while a look is running, within [SOON] ms of the last one unless [now], and when not
     * allowed. Returns whether it looked.
     */
    fun look(id: String, delivered: Collection<String>, now: Boolean = false): Boolean {
        if (!allowed || busy) return false
        val at = clock()
        if (!now && at - lastLook < SOON) return false
        lastLook = at
        busy = true
        val known = delivered.toHashSet()
        worker.execute {
            val found = ArrayList<Triple<Delivery, ByteArray?, String>>()
            var connect = false
            try {
                when (val token = access.token()) {
                    is Access.Token.Ok -> {
                        val d = drive(token.value)
                        val files = d.deliveries(id)
                        for ((name, file) in files.entries.sortedBy { it.key }) {
                            if (!name.endsWith(".json") || file in broken) continue
                            if (name.removeSuffix(".json") in known) continue
                            val delivery = try {
                                Delivery.parse(name, String(d.download(file)))
                            } catch (e: FormatException) {
                                broken += file; continue
                            }
                            if (delivery.id in known) continue
                            val picture = delivery.statement?.let { s -> files[s.image]?.let { d.download(it) } }
                            found += Triple(delivery, picture, file)
                        }
                    }
                    Access.Token.Connect -> connect = true
                    Access.Token.Failed -> {}
                }
            } catch (e: Exception) {
                // No connection, or the Drive answered badly: the next look tries again.
            }
            main.post {
                busy = false
                if (connect) { prefs.edit().putBoolean(ALLOWED, false).apply(); onState() }
                for ((delivery, picture, _) in found) onDelivery(id, delivery, picture)
            }
        }
        return true
    }

    // --- the permission ------------------------------------------------------------------------

    fun allow(activity: Activity) = access.connect(activity) { ok -> if (ok) allowedNow() }

    /** Google's screens came back ([data] null when he backed out). */
    fun allowResult(data: Intent?) { if (data != null && access.connected(data)) allowedNow() }

    private fun allowedNow() {
        prefs.edit().putBoolean(ALLOWED, true).apply()
        lastLook = Long.MIN_VALUE / 2
        onState()
    }

    fun forget() { prefs.edit().remove(ALLOWED).apply(); onState() }

    /** Waits for the looks asked for so far (their results still go through the main thread). For tests. */
    fun await() = worker.submit {}.get()

    companion object {
        const val ALLOWED = "claude_allowed"
        /** While the notebook is open and the pen still: how often to look. To shorten after measuring the battery. */
        const val EVERY = 30_000L
        /** Looks closer than this (leafing through pages) are one. */
        const val SOON = 5_000L
        /** The pen counts as still this long after the last change. */
        const val STILL = 5_000L
    }
}
