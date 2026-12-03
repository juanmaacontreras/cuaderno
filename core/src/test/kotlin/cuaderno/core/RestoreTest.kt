package cuaderno.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Backed up with [BackupRun], put back with [Restore]: the same notebook, and never over one that is there. */
class RestoreTest {
    @get:Rule val tmp = TemporaryFolder()

    /** [BackupRunTest.Memory] read back as a source. */
    private class Source(val drive: BackupRunTest.Memory) : BackupSource {
        override fun notebooks() = drive.folders.map { (key, f) -> BackupSource.Found(key, f.id, f.title, f.subject, f.retired) }
        override fun parts(folder: String) = drive.files.keys.filter { it.first == folder }.associate { it.second to "${it.first}|${it.second}" }
        override fun download(file: String) = drive.files.getValue(file.substringBefore('|') to file.substringAfter('|'))
    }

    private val drive = BackupRunTest.Memory()
    private val source = Source(drive)

    private fun stroke(y: Float) = StrokeBuilder(Tool.PEN, 0xFF2E3440.toInt(), 1.1f).apply {
        for (i in 0..10) add(100f + i * 5f, y + i, 0.5f, i * 4f, 0f, 0f)
    }.build()

    private val guide = "%PDF-1.4 handout".toByteArray() + ByteArray(300) { it.toByte() }

    /** A notebook in a library on "another tablet", backed up; that library is then lost. */
    private fun backedUp(subject: String? = "Circuitos"): File {
        val lost = tmp.newFolder()
        val file = File(lost, (subject?.let { "$it/" } ?: "") + "nb-1.cuaderno"); file.parentFile.mkdirs()
        NotebookFile.write(file, Notebook("nb-1", "Teoría · Unidad 3", "2026-12-02T18:00:00-03:00", "2026-12-02T19:00:00-03:00", listOf(
            Page("p1", 595f, 842f, Paper.GRID, listOf(stroke(100f)), favourite = true),
            Page("p2", 595f, 842f, Paper.BLANK, listOf(stroke(200f)), pdf = PdfPage(PdfPage.nameFor(guide), guide, 0)))))
        BackupRun(lost, tmp.newFolder(), drive) { _, _ -> ByteArray(4) }.run()
        return file
    }

    private fun same(a: File, b: File) {
        val x = NotebookFile.parts(NotebookFile.read(a)); val y = NotebookFile.parts(NotebookFile.read(b))
        assertEquals(x.keys.toList(), y.keys.toList())
        for ((name, bytes) in x) assertArrayEquals(name, bytes, y[name])
    }

    @Test fun onANewTabletItComesBackTheSameInItsSubject() {
        val original = backedUp()
        val library = tmp.newFolder("library")
        val found = source.notebooks().single()
        val file = Restore.into(library, found, source) { "nb-new" }
        assertEquals(File(library, "Circuitos/nb-1.cuaderno").canonicalPath, file.canonicalPath)
        same(original, file)
    }

    @Test fun alreadyThereItComesAsACopyNeverOverIt() {
        val original = backedUp()
        val library = tmp.newFolder("library")
        File(library, "Circuitos").mkdirs()
        val mine = File(library, "Circuitos/nb-1.cuaderno")
        original.copyTo(mine)
        val before = mine.readBytes()
        val file = Restore.into(library, source.notebooks().single(), source) { "nb-copy" }
        assertArrayEquals("the one in the tablet is untouched", before, mine.readBytes())
        val copy = NotebookFile.read(file)
        assertEquals("nb-copy", copy.id)
        assertEquals("Teoría · Unidad 3" + Restore.COPY, copy.title)
        assertEquals(2, copy.pages.size)
        assertEquals(setOf("nb-1", "nb-copy"), Restore.present(library))
    }

    @Test fun fromThePapeleraItComesWithoutSubject() {
        val original = backedUp()
        drive.folders.values.single().retired = true
        val library = tmp.newFolder("library")
        val file = Restore.into(library, source.notebooks().single(), source) { "x" }
        assertEquals(library.canonicalPath, file.parentFile.canonicalPath)
        same(original, file)
    }

    @Test fun anIncompleteBackupIsRefusedAndNothingIsWritten() {
        backedUp()
        drive.files.remove(drive.files.keys.first { it.second == "pages/p2.strokes" })
        val library = tmp.newFolder("library")
        try {
            Restore.into(library, source.notebooks().single(), source) { "x" }
            throw AssertionError("restored half a notebook")
        } catch (e: FormatException) {
            assertTrue(e.message!!.contains("p2"))
        }
        assertTrue(Restore.present(library).isEmpty())
        assertTrue(library.walk().none { it.isFile })
    }
}
