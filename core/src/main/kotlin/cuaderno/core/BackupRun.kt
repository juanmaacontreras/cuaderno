package cuaderno.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * What the backup needs from the Drive (phase 6, slice 2; layout in docs/format.md). The app's
 * is plain HTTP (`app/.../cloud/DriveBackup.kt`); tests use one in memory. Every call throws on
 * a failure: the run stops there, and what got up is already recorded.
 */
interface BackupRemote {
    /**
     * The notebook's folder, `Cuaderno/<subject>/<title>/`, marked with its [id]: found by that
     * mark (wherever it is, the Papelera included) and moved or renamed to its place, or made.
     * [known] is the folder's id from last time, a hint that saves a search.
     */
    fun folder(id: String, subject: String?, title: String, known: String?): String

    /**
     * Puts [bytes] as [name] (a part's name, `pages/p1.strokes`, or a picture's) inside [folder],
     * replacing what is there by that name. [known] is the file's id from last time. Returns its id.
     */
    fun put(folder: String, name: String, bytes: ByteArray, type: String, known: String?): String

    /** Sends a file the notebook no longer uses to the Drive's own trash. Gone already: fine. */
    fun trash(file: String)

    /** A notebook deleted in the app: its folder goes to `Cuaderno/Papelera/`, never deleted. */
    fun retire(folder: String)
}

/**
 * One notebook's backup as it stands: where its folder is, and each uploaded name's fingerprint
 * and Drive id. Kept in the app's files (`files/backup/`), written after every upload, so a cut
 * anywhere loses nothing: the next run starts from what really got up.
 */
class BackupRecord(
    val id: String,
    /** The file it was taken from, relative to the library, and its size and time then. */
    var path: String = "",
    var stamp: String = "",
    var folder: String? = null,
    var subject: String? = null,
    var title: String = "",
    /** Name to (fingerprint, Drive id). */
    val names: LinkedHashMap<String, Pair<String, String?>> = LinkedHashMap(),
) {
    val uploaded: Map<String, String> get() = names.mapValues { it.value.first }

    fun write(file: File) {
        file.parentFile?.mkdirs()
        val json = buildJsonObject {
            put("id", id); put("path", path); put("stamp", stamp); put("title", title)
            put("folder", folder?.let { JsonPrimitive(it) } ?: JsonNull)
            put("subject", subject?.let { JsonPrimitive(it) } ?: JsonNull)
            put("names", buildJsonObject {
                for ((name, v) in names) put(name, buildJsonObject {
                    put("sha", v.first); put("file", v.second?.let { JsonPrimitive(it) } ?: JsonNull)
                })
            })
        }
        val temp = File(file.path + ".tmp")
        FileOutputStream(temp).use { it.write(json.toString().toByteArray()); it.fd.sync() }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    companion object {
        /** Null when missing or unreadable: the next run then sends everything again, nothing is lost. */
        fun read(file: File): BackupRecord? = try {
            val o = Json.parseToJsonElement(file.readText()).jsonObject
            fun text(key: String) = o[key]?.jsonPrimitive?.contentOrNull
            val names = LinkedHashMap<String, Pair<String, String?>>()
            for ((name, v) in o.getValue("names").jsonObject) {
                val e = v.jsonObject
                names[name] = e.getValue("sha").jsonPrimitive.content to e["file"]?.jsonPrimitive?.contentOrNull
            }
            BackupRecord(text("id")!!, text("path") ?: "", text("stamp") ?: "", text("folder"), text("subject"),
                text("title") ?: "", names)
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * Backs up the notebooks in [library] (its root) to [remote], keeping one [BackupRecord] each in
 * [records]. A notebook is looked at only when its file's size or time changed since its last
 * backup, so a run with nothing new reads no notebook and makes no request. [picture] draws a
 * page to PNG (the app's NowImage; off the main thread). Not thread-safe: one run at a time.
 */
class BackupRun(
    private val library: File,
    private val records: File,
    private val remote: BackupRemote,
    private val picture: (page: Page, index: Int) -> ByteArray,
) {
    /** A notebook file in the library and its subject (null right in the root). */
    class Item(val file: File, val subject: String?)

    fun notebooks(): List<Item> {
        val top = library.listFiles { f -> f.isFile && f.name.endsWith(Library.EXTENSION) }?.map { Item(it, null) } ?: emptyList()
        val inSubjects = (library.listFiles { f -> f.isDirectory } ?: emptyArray()).sortedBy { it.name }.flatMap { dir ->
            (dir.listFiles { f -> f.isFile && f.name.endsWith(Library.EXTENSION) } ?: emptyArray()).sortedBy { it.name }.map { Item(it, dir.name) }
        }
        return top.sortedBy { it.file.name } + inSubjects
    }

    private fun all(): List<Pair<File, BackupRecord>> =
        (records.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: emptyArray()).mapNotNull { f -> BackupRecord.read(f)?.let { f to it } }

    private fun relative(file: File) = file.canonicalFile.relativeTo(library.canonicalFile).path
    private fun stamp(file: File) = "${relative(file)}|${file.length()}|${file.lastModified()}"
    private fun recordFile(id: String) = File(records, BackupPlan.fingerprint(id.toByteArray()).take(24) + ".json")

    /** The notebooks changed since their last backup (or never backed up). */
    fun pending(): List<Item> {
        val done = all().map { it.second.stamp }.toSet()
        return notebooks().filter { stamp(it.file) !in done }
    }

    /** Whether a run has anything to do: a notebook changed, or one deleted in the app. */
    fun due(): Boolean = pending().isNotEmpty() || all().any { !File(library, it.second.path).exists() }

    /**
     * Backs up every pending notebook, then retires those deleted in the app. [onNotebook] is
     * told each title as it starts. Throws at the first failure of the Drive; a notebook that
     * cannot be read is left alone (and counted in the result), never taken for deleted.
     */
    fun run(onNotebook: (String) -> Unit = {}): Int {
        var unreadable = 0
        for (item in pending()) {
            if (!one(item, onNotebook)) unreadable++
        }
        // Deleted in the app (or moved to its trash): the file is gone. Only after every other
        // notebook got up, so a notebook that moved but failed is never taken for deleted.
        for ((file, record) in all()) {
            if (File(library, record.path).exists()) continue
            record.folder?.let { remote.retire(it) }
            file.delete()
        }
        return unreadable
    }

    /** One notebook; false when its file cannot be read. */
    private fun one(item: Item, onNotebook: (String) -> Unit): Boolean {
        // Taken before reading: a save while this runs makes the next run look again.
        val stamp = stamp(item.file)
        val notebook = try { NotebookFile.read(item.file) } catch (e: FormatException) { return false }
        val where = recordFile(notebook.id)
        val record = BackupRecord.read(where) ?: BackupRecord(notebook.id)
        val parts = NotebookFile.parts(notebook)
        var plan = BackupPlan.of(notebook, record.uploaded, parts)
        val placed = record.folder != null && record.subject == item.subject && record.title == notebook.title
        if (!plan.nothing || !placed) {
            onNotebook(notebook.title)
            val folder = remote.folder(notebook.id, item.subject, notebook.title, record.folder)
            if (record.folder != null && folder != record.folder) {
                // Another folder (the old one deleted by hand in the Drive): everything goes into it.
                record.names.clear()
                plan = BackupPlan.of(notebook, emptyMap(), parts)
            }
            record.folder = folder; record.subject = item.subject; record.title = notebook.title
            record.write(where)
            fun send(name: String, bytes: ByteArray) {
                val id = remote.put(folder, name, bytes, type(name), record.names[name]?.second)
                record.names[name] = plan.fingerprints.getValue(name) to id
                record.write(where)
            }
            for (name in plan.parts) if (name != BackupPlan.MANIFEST) send(name, parts.getValue(name))
            for (index in plan.images) send(BackupPlan.image(index), picture(notebook.pages[index], index))
            if (BackupPlan.MANIFEST in plan.parts) send(BackupPlan.MANIFEST, parts.getValue(BackupPlan.MANIFEST))
            for (name in plan.gone) {
                record.names[name]?.second?.let { remote.trash(it) }
                record.names.remove(name)
                record.write(where)
            }
        }
        record.path = relative(item.file); record.stamp = stamp
        record.write(where)
        return true
    }

    /** Forgets every record (another account): the next run sends everything again. */
    fun forget() { records.listFiles()?.forEach { it.delete() } }

    companion object {
        fun type(name: String): String = when {
            name == BackupPlan.MANIFEST -> "application/json"
            name.endsWith(".png") -> "image/png"
            name.endsWith(".jpg") || name.endsWith(".jpeg") -> "image/jpeg"
            name.endsWith(".pdf") -> "application/pdf"
            else -> "application/octet-stream"
        }
    }
}
