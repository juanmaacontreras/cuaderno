package cuaderno.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * The backup run against a Drive in memory: what goes up, in what order, what is recorded, and
 * that a cut at any point leaves the Drive's copy whole and the next run finishing the job.
 */
class BackupRunTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A Drive in memory: folders by notebook id, files by (folder, name). [cutAfter] puts, then it fails. */
    class Memory : BackupRemote {  // also read back by RestoreTest
        class Folder(val id: String, var subject: String?, var title: String, var retired: Boolean = false)
        val folders = linkedMapOf<String, Folder>()
        val files = linkedMapOf<Pair<String, String>, ByteArray>()
        val log = mutableListOf<String>()
        /** Puts allowed before it fails, counted from when it is set. */
        var cutAfter = Int.MAX_VALUE
            set(v) { field = v; puts = 0 }
        private var puts = 0

        /** Bumped when he deletes a folder by hand: the next one is made anew. */
        var generation = ""
        override fun folder(id: String, subject: String?, title: String, known: String?): String {
            log += "folder $title"
            val key = "F-$id$generation"
            val f = folders.getOrPut(key) { Folder(id, subject, title) }
            f.subject = subject; f.title = title; f.retired = false
            return key
        }
        override fun put(folder: String, name: String, bytes: ByteArray, type: String, known: String?): String {
            if (puts++ >= cutAfter) throw IOException("cut")
            log += "put $name"
            files[folder to name] = bytes
            return "$folder/$name"
        }
        override fun trash(file: String) { log += "trash $file"; files.remove(file.substringBefore('/') to file.substringAfter('/')) }
        override fun retire(folder: String) { log += "retire $folder"; folders.getValue(folder).retired = true }

        /** What a restore would put back together from the Drive. */
        fun restore(folder: String): Notebook {
            val names = files.keys.filter { it.first == folder && !it.second.startsWith("paginas/") }.map { it.second }
            return NotebookFile.fromParts(names) { files[folder to it] ?: throw FormatException("missing '$it'") }
        }
    }

    private val drive = Memory()
    private lateinit var library: File
    private lateinit var run: BackupRun

    private fun stroke(y: Float) = StrokeBuilder(Tool.PEN, 0xFF2E3440.toInt(), 1.1f).apply {
        for (i in 0..10) add(100f + i * 5f, y + i, 0.5f, i * 4f, 0f, 0f)
    }.build()

    private fun setUp() {
        library = tmp.newFolder("notebooks")
        run = BackupRun(library, File(tmp.root, "backup"), drive) { _, i -> "png $i".toByteArray() }
    }

    private fun write(path: String, id: String, title: String, pages: List<Page>): File {
        val file = File(library, path); file.parentFile.mkdirs()
        NotebookFile.write(file, Notebook(id, title, "2026-12-02T18:00:00-03:00", "2026-12-02T19:00:00-03:00", pages))
        file.setLastModified(file.lastModified() + 2000)  // a new time even within the same second
        return file
    }

    private fun page(id: String, vararg ys: Float) = Page(id, 595f, 842f, Paper.GRID, ys.map { stroke(it) })

    @Test fun theFirstRunSendsEveryPartAndPictureTheManifestLast() {
        setUp()
        write("Circuitos/nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f), page("p2", 200f)))
        assertEquals(1, run.pending().size)
        assertEquals(0, run.run())
        val puts = drive.log.filter { it.startsWith("put") }
        assertEquals(listOf("put pages/p1.strokes", "put pages/p2.strokes", "put paginas/001.png", "put paginas/002.png", "put manifest.json"), puts)
        assertEquals("Circuitos", drive.folders.getValue("F-nb-1").subject)
        assertTrue("nothing pending after", run.pending().isEmpty())
    }

    @Test fun whatIsUpPutsTheSameNotebookBackTogether() {
        setUp()
        val guide = "%PDF-1.4 handout".toByteArray() + ByteArray(400) { it.toByte() }
        val photo = ByteArray(200) { (it * 3).toByte() }
        val pages = listOf(
            Page("p1", 595f, 842f, Paper.BLANK, listOf(stroke(100f)), pdf = PdfPage(PdfPage.nameFor(guide), guide, 0)),
            Page("p2", 595f, 842f, Paper.RULED, listOf(stroke(150f)), listOf(Picture(Picture.nameFor(photo, "jpg"), photo, 1f, 2f, 3f, 4f)), favourite = true))
        val file = write("nb-2.cuaderno", "nb-2", "Guía", pages)
        run.run()
        val back = File(tmp.root, "back.cuaderno")
        NotebookFile.write(back, drive.restore("F-nb-2"))
        val a = NotebookFile.parts(NotebookFile.read(file)); val b = NotebookFile.parts(NotebookFile.read(back))
        assertEquals(a.keys.toList(), b.keys.toList())
        for ((name, bytes) in a) assertArrayEquals(name, bytes, b[name])
    }

    @Test fun nothingChangedNothingIsReadOrSent() {
        setUp()
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f)))
        run.run(); drive.log.clear()
        run.run()
        assertEquals(emptyList<String>(), drive.log)
    }

    @Test fun savedAgainUnchangedSendsNothing() {
        setUp()
        val pages = listOf(page("p1", 100f))
        write("nb-1.cuaderno", "nb-1", "Teoría", pages)
        run.run(); drive.log.clear()
        write("nb-1.cuaderno", "nb-1", "Teoría", pages)
        assertEquals("its time changed: looked at", 1, run.pending().size)
        run.run()
        assertEquals(emptyList<String>(), drive.log)
        assertTrue(run.pending().isEmpty())
    }

    @Test fun writingOnOnePageSendsThatPageItsPictureAndTheManifest() {
        setUp()
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f), page("p2", 200f)))
        run.run(); drive.log.clear()
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f), page("p2", 200f, 300f)))
        run.run()
        assertEquals(listOf("folder Teoría", "put pages/p2.strokes", "put paginas/002.png", "put manifest.json"), drive.log)
    }

    @Test fun aCutHalfWayLeavesTheOldManifestAndTheNextRunFinishes() {
        setUp()
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f)))
        run.run()
        val before = drive.files.getValue("F-nb-1" to "manifest.json")
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f, 150f), page("p2", 200f)))
        // Cut after the first part: the Drive still has the old manifest, and it still restores.
        drive.cutAfter = 1
        try { run.run(); throw AssertionError("should have failed") } catch (e: IOException) {}
        assertArrayEquals("the old manifest stays until the end", before, drive.files.getValue("F-nb-1" to "manifest.json"))
        assertEquals(1, drive.restore("F-nb-1").pages.size)
        assertEquals(1, run.pending().size)
        drive.cutAfter = Int.MAX_VALUE; drive.log.clear()
        run.run()
        assertEquals("only what had not got up", listOf("folder Teoría", "put pages/p2.strokes", "put paginas/001.png", "put paginas/002.png", "put manifest.json"), drive.log)
        // And with a fresh run object (the app restarted): the record on disk is what counts.
        assertTrue(BackupRun(library, File(tmp.root, "backup"), drive) { _, _ -> ByteArray(0) }.pending().isEmpty())
        assertEquals(2, drive.restore("F-nb-1").pages.size)
    }

    @Test fun aDeletedPageIsTrashedAfterTheManifest() {
        setUp()
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f), page("p2", 200f)))
        run.run(); drive.log.clear()
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f)))
        run.run()
        val manifest = drive.log.indexOf("put manifest.json")
        assertTrue(drive.log.toString(), manifest >= 0 && drive.log.drop(manifest + 1).toSet() ==
            setOf("trash F-nb-1/pages/p2.strokes", "trash F-nb-1/paginas/002.png"))
        assertEquals(1, drive.restore("F-nb-1").pages.size)
    }

    @Test fun movedToAnotherSubjectMovesTheFolderAndSendsNothingAgain() {
        setUp()
        val file = write("Circuitos/nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f)))
        run.run(); drive.log.clear()
        File(library, "Electrónica").mkdirs()
        file.renameTo(File(library, "Electrónica/nb-1.cuaderno"))
        run.run()
        assertEquals(listOf("folder Teoría"), drive.log)
        assertEquals("Electrónica", drive.folders.getValue("F-nb-1").subject)
        assertTrue("not taken for deleted", !drive.folders.getValue("F-nb-1").retired)
    }

    @Test fun deletedInTheAppItsFolderGoesToThePapeleraNeverDeleted() {
        setUp()
        val file = write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f)))
        run.run(); drive.log.clear()
        file.delete()
        run.run()
        assertEquals(listOf("retire F-nb-1"), drive.log)
        assertTrue(drive.files.containsKey("F-nb-1" to "manifest.json"))
        drive.log.clear(); run.run()
        assertEquals("only once", emptyList<String>(), drive.log)
    }

    @Test fun anUnreadableNotebookIsLeftAloneNotTakenForDeleted() {
        setUp()
        val file = write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f)))
        run.run(); drive.log.clear()
        file.writeText("not a zip")
        assertEquals(1, run.run())
        assertEquals(emptyList<String>(), drive.log)
    }

    @Test fun aLostRecordSendsAgainNothingIsLost() {
        setUp()
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f)))
        run.run()
        run.forget(); drive.log.clear()
        run.run()
        assertTrue(drive.log.contains("put manifest.json"))
        assertEquals(1, drive.restore("F-nb-1").pages.size)
    }

    @Test fun itsFolderDeletedByHandEverythingGoesIntoTheNewOne() {
        setUp()
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f), page("p2", 200f)))
        run.run()
        drive.generation = "-again"
        write("nb-1.cuaderno", "nb-1", "Teoría", listOf(page("p1", 100f), page("p2", 200f, 250f)))
        run.run()
        assertEquals(2, drive.restore("F-nb-1-again").pages.size)
    }
}
