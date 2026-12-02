package cuaderno.core

/**
 * When the page being viewed goes up for Claude to see (phase 6, slice 1). What Claude would
 * see is a [Shown]: a notebook's page at a place, as it is now. Nothing goes up unless that
 * differs from what went up last, and never on a repeating timer:
 *
 * - after a change to the page, once [writeWaitMs] pass without another change;
 * - after turning to another page, once [turnWaitMs] pass on it (leafing through uploads nothing);
 * - on leaving the notebook or the app, at once.
 *
 * A failed upload stays pending and is tried again only at the next of those moments.
 * Times are milliseconds from any clock; the caller schedules one wake-up at [dueAt].
 */
class ShowRule(private val writeWaitMs: Long = 20_000, private val turnWaitMs: Long = 5_000) {
    /** A notebook's page as it is: pages never change in place (a changed page is a new object), so identity is the version. */
    class Shown(val notebook: String, val index: Int, val total: Int, val page: Page) {
        fun sameAs(other: Shown?) = other != null && notebook == other.notebook && index == other.index &&
            total == other.total && page === other.page
    }

    private var shown: Shown? = null
    private var sent: Shown? = null

    /** When the pending upload is due, or null when nothing is waiting. */
    var dueAt: Long? = null
        private set

    /** What is in view differs from what Claude has. */
    val pending: Boolean get() = shown != null && !shown!!.sameAs(sent)

    /** The page in view was written on, erased or otherwise changed. */
    fun changed(now: Shown, at: Long) {
        shown = now
        dueAt = if (pending) at + writeWaitMs else null
    }

    /** Another page came into view. */
    fun turned(now: Shown, at: Long) {
        if (now.sameAs(shown)) return
        shown = now
        dueAt = if (pending) at + turnWaitMs else null
    }

    /** What to upload now, if the wait is over: the caller uploads it and reports back. */
    fun due(at: Long): Shown? {
        val d = dueAt ?: return null
        if (at < d || !pending) return null
        dueAt = null
        return shown
    }

    /** Leaving the notebook or the app: what to upload right away, if anything. */
    fun leaving(): Shown? {
        dueAt = null
        return if (pending) shown else null
    }

    /** [what] reached the Drive. */
    fun sent(what: Shown) { sent = what }

    /** The upload failed: it stays pending, for the next change, turn or leaving. Nothing retries by itself. */
    fun failed() { dueAt = null }

    /** Turned off or disconnected: forget what went up, so turning on again sends the page in view. */
    fun reset() { sent = null; dueAt = null }
}
