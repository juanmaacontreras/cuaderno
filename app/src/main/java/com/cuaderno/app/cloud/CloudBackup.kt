package com.cuaderno.app.cloud

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.Process
import cuaderno.core.BackupRun
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The notebooks backed up in the Drive (phase 6, slice 2). [soon] is called when leaving a
 * notebook and when the library shows: if any notebook changed since its last backup, a run
 * sends what changed ([BackupRun]); if none did, nothing is read and no request is made.
 * Never on a timer, never with the app closed. Runs at background priority so the pen keeps the
 * processor. Main thread only, except where it says.
 */
class CloudBackup(
    private val prefs: SharedPreferences,
    /** Google's token, shared with restoring. */
    val access: Access,
    /** The notebooks' folder, `files/notebooks`. */
    val library: File,
    records: File,
    private val remote: (token: String) -> DriveBackup = { DriveBackup(CloudNow.PrefIds(prefs), it) },
) {
    /** The Drive to read back from, for restoring. */
    fun source(token: String): cuaderno.core.BackupSource = remote(token)

    enum class State { OFF, PENDING, RUNNING, OFFLINE, DONE }

    /** Called on the main thread whenever [state] may have changed. */
    var onState: () -> Unit = {}

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor {
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); it.run() }, "cuaderno-backup")
    }
    private val queued = AtomicBoolean(false)
    private val run = BackupRun(library, records, object : cuaderno.core.BackupRemote {
        // Filled in per run with that run's token (see [once]).
        override fun folder(id: String, subject: String?, title: String, known: String?) = drive!!.folder(id, subject, title, known)
        override fun put(folder: String, name: String, bytes: ByteArray, type: String, known: String?) = drive!!.put(folder, name, bytes, type, known)
        override fun trash(file: String) = drive!!.trash(file)
        override fun retire(folder: String) = drive!!.retire(folder)
    }) { page, index -> NowImage.png(page, "pág. ${index + 1}") }
    @Volatile private var drive: cuaderno.core.BackupRemote? = null

    /** The title being backed up now, if any. */
    @Volatile var running: String? = null
        private set
    @Volatile var failed = false
        private set
    /** Notebooks in the tablet, and how many changed since their backup: as of the last look. */
    @Volatile var total = 0
        private set
    @Volatile var pending = 0
        private set
    /** Whether [total] and [pending] were counted yet. */
    @Volatile var counted = false
        private set

    val on: Boolean get() = prefs.getBoolean(CloudNow.CONNECTED, false) && prefs.getBoolean(ON, true)
    /** When the last run finished with everything up (wall clock), 0 never. */
    val doneAt: Long get() = prefs.getLong(DONE_AT, 0L)

    val state: State get() = when {
        !on -> State.OFF
        running != null -> State.RUNNING
        failed && pending > 0 -> State.OFFLINE
        pending > 0 -> State.PENDING
        else -> State.DONE
    }

    /** Backs up what changed, off the main thread; once, however many times it is asked meanwhile. */
    fun soon() {
        if (!on || !queued.compareAndSet(false, true)) return
        worker.execute {
            queued.set(false)
            once()
            main.post { onState() }
        }
    }

    /** Only counts (for the card while off, or right after connecting). */
    fun look() = worker.execute { count(); main.post { onState() } }

    fun setOn(value: Boolean) {
        prefs.edit().putBoolean(ON, value).apply()
        if (value) soon() else onState()
    }

    /** Another account, or none: the next backup sends everything again into that one's Drive. */
    fun forget() = worker.execute { run.forget(); prefs.edit().remove(DONE_AT).apply(); count(); main.post { onState() } }

    /** On the worker. */
    private fun once() {
        if (!run.due()) { count(); return }
        when (val token = access.token()) {
            is Access.Token.Ok -> try {
                drive = remote(token.value)
                run.run { title -> running = title; main.post { onState() } }
                failed = false
                prefs.edit().putLong(DONE_AT, System.currentTimeMillis()).apply()
            } catch (e: Exception) {
                failed = true
            } finally {
                drive = null
                running = null
            }
            Access.Token.Connect -> { failed = false; prefs.edit().remove(CloudNow.CONNECTED).apply() }
            Access.Token.Failed -> failed = true
        }
        count()
    }

    private fun count() {
        total = run.notebooks().size
        pending = run.pending().size
        counted = true
    }

    /** Waits for what was asked so far (results still go through the main thread). For tests. */
    fun await() = worker.submit {}.get()

    companion object {
        const val ON = "backup_on"
        const val DONE_AT = "backup_done_at"

        /** One for the app: the library and the notebook both ask, one run at a time. Tests set their own. */
        @Volatile var shared: CloudBackup? = null

        fun of(context: android.content.Context): CloudBackup = shared ?: synchronized(this) {
            shared ?: context.applicationContext.let { app ->
                CloudBackup(app.getSharedPreferences("cuaderno", android.content.Context.MODE_PRIVATE), GoogleAccess(app),
                    File(app.filesDir, "notebooks"), File(app.filesDir, "backup"))
            }.also { shared = it }
        }
    }
}
