package cuaderno.core

import java.io.File

/**
 * What restoring needs from the Drive (phase 6, slice 2): the notebooks backed up there, the
 * parts in one's folder, a file's bytes. The app's is `app/.../cloud/DriveBackup.kt`.
 */
interface BackupSource {
    /** A notebook's folder in the Drive. [subject] null right in `Cuaderno/`; [retired] in its Papelera. */
    class Found(val folder: String, val id: String, val title: String, val subject: String?, val retired: Boolean)

    fun notebooks(): List<Found>

    /** The files in [folder] by part name (`manifest.json`, `pages/p1.strokes`…) to their ids. */
    fun parts(folder: String): Map<String, String>

    fun download(file: String): ByteArray
}

/**
 * Puts a notebook from the Drive back in the tablet's library: its parts put together with the
 * file's own code ([NotebookFile.fromParts]: every part checked, a missing one refuses the whole)
 * and written atomically. **Never over a notebook already in the tablet:** if one with the same
 * id is there, this comes in as a copy, its own id and "(del Drive)" after the title.
 */
object Restore {
    const val COPY = " (del Drive)"

    /** The ids of the notebooks in [library] now. */
    fun present(library: File): Set<String> {
        val top = library.listFiles { f -> f.isFile && f.name.endsWith(Library.EXTENSION) }?.toList() ?: emptyList()
        val inSubjects = (library.listFiles { f -> f.isDirectory } ?: emptyArray()).flatMap { dir ->
            dir.listFiles { f -> f.isFile && f.name.endsWith(Library.EXTENSION) }?.toList() ?: emptyList()
        }
        return (top + inSubjects).mapNotNull { NotebookFile.id(it) }.toSet()
    }

    /**
     * Restores [found] into [library], in its subject (none for one from the Papelera). [newId]
     * names a copy. Returns the file written. Throws [FormatException] for an incomplete backup
     * and whatever the Drive throws; nothing is written then.
     */
    fun into(library: File, found: BackupSource.Found, source: BackupSource, newId: () -> String): File {
        val ids = source.parts(found.folder).filterKeys { !it.startsWith("paginas/") }
        if (BackupPlan.MANIFEST !in ids) throw FormatException("no manifest in the Drive's copy")
        val notebook = NotebookFile.fromParts(ids.keys) { name -> source.download(ids[name] ?: throw FormatException("missing '$name'")) }
        val copy = notebook.id in present(library)
        val written = if (copy) Notebook(newId(), notebook.title + COPY, notebook.created, notebook.modified, notebook.pages,
            notebook.attachments, notebook.delivered) else notebook
        val dir = found.subject?.takeIf { !found.retired }?.let { File(library, it) } ?: library
        dir.mkdirs()
        var file = File(dir, written.id + Library.EXTENSION)
        var n = 2
        while (file.exists()) file = File(dir, "${written.id}-${n++}${Library.EXTENSION}")
        NotebookFile.write(file, written)
        return file
    }
}
