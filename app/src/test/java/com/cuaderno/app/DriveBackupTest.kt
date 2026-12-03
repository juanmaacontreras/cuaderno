package com.cuaderno.app

import com.cuaderno.app.cloud.DriveBackup
import com.cuaderno.app.cloud.DriveNow
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The backup's requests, against a stand-in Drive on this machine. */
class DriveBackupTest {
    private val drive = FakeDrive()
    private val ids = object : DriveNow.Ids { override var folder: String? = null; override var file: String? = null }
    private fun backup() = DriveBackup(ids, "t", drive.base)

    @After fun stop() = drive.close()

    @Test fun theNotebooksFolderGoesUnderItsSubjectMarkedWithItsId() {
        val folder = backup().folder("nb-1", "Circuitos", "Teoría · Unidad 3", null)
        val top = drive.child(null, "Cuaderno")
        val subject = drive.child(top, "Circuitos")
        val f = drive.files.getValue(folder)
        assertEquals(subject, f.parent)
        assertEquals("Teoría · Unidad 3", f.name)
        assertEquals("nb-1", f.props["cuaderno"])
        assertEquals("the page's folder is the same", top, ids.folder)
    }

    @Test fun foundByItsMarkItIsMovedAndRenamedNotMadeAgain() {
        val first = backup().folder("nb-1", "Circuitos", "Teoría", null)
        val again = backup().folder("nb-1", "Electrónica", "Teoría (bis)", known = null)
        assertEquals(first, again)
        val top = drive.child(null, "Cuaderno")
        assertEquals(drive.child(top, "Electrónica"), drive.files.getValue(first).parent)
        assertEquals("Teoría (bis)", drive.files.getValue(first).name)
        assertEquals(1, drive.files.values.count { it.props["cuaderno"] == "nb-1" })
    }

    @Test fun withoutSubjectItGoesRightInCuaderno() {
        val folder = backup().folder("nb-1", null, "Suelto", null)
        assertEquals(drive.child(null, "Cuaderno"), drive.files.getValue(folder).parent)
    }

    @Test fun aPartGoesInItsSubfolderAndIsThenReplacedNotDoubled() {
        val b = backup()
        val folder = b.folder("nb-1", null, "Teoría", null)
        val id = b.put(folder, "pages/p1.strokes", byteArrayOf(1, 2), "application/octet-stream", null)
        assertEquals(drive.child(folder, "pages"), drive.files.getValue(id).parent)
        assertEquals("p1.strokes", drive.files.getValue(id).name)
        assertEquals(id, b.put(folder, "pages/p1.strokes", byteArrayOf(3), "application/octet-stream", id))
        assertArrayEquals(byteArrayOf(3), drive.files.getValue(id).content)
        // Its id forgotten (a lost record): found by name, still one file.
        assertEquals(id, backup().put(folder, "pages/p1.strokes", byteArrayOf(4), "application/octet-stream", null))
        assertEquals(1, drive.files.values.count { it.name == "p1.strokes" })
        assertEquals("one pages folder", 1, drive.files.values.count { it.name == "pages" })
    }

    @Test fun aKnownIdThatIsGoneIsMadeAgain() {
        val b = backup()
        val folder = b.folder("nb-1", null, "Teoría", null)
        val id = b.put(folder, "manifest.json", "{}".toByteArray(), "application/json", null)
        drive.files.remove(id)
        val again = b.put(folder, "manifest.json", "{}".toByteArray(), "application/json", id)
        assertTrue(again != id)
        assertEquals(folder, drive.files.getValue(again).parent)
    }

    @Test fun aRetiredNotebookGoesToThePapeleraWhole() {
        val b = backup()
        val folder = b.folder("nb-1", "Circuitos", "Teoría", null)
        b.put(folder, "manifest.json", "{}".toByteArray(), "application/json", null)
        b.retire(folder)
        val top = drive.child(null, "Cuaderno")
        assertEquals(drive.child(top, "Papelera"), drive.files.getValue(folder).parent)
        assertEquals("nothing deleted", 1, drive.inFolder(folder).size)
        // Back from the app's trash: found by its mark, moved back.
        assertEquals(folder, backup().folder("nb-1", "Circuitos", "Teoría", folder))
        assertEquals(drive.child(top, "Circuitos"), drive.files.getValue(folder).parent)
    }

    @Test fun anUnusedPartGoesToTheDrivesOwnTrash() {
        val b = backup()
        val folder = b.folder("nb-1", null, "Teoría", null)
        val id = b.put(folder, "pages/p2.strokes", byteArrayOf(1), "application/octet-stream", null)
        b.trash(id)
        assertTrue(drive.files.getValue(id).trashed)
        b.trash("not-there")  // gone already: fine
    }

    @Test fun namesWithQuotesAndAccentsGoThroughWhole() {
        val b = backup()
        val folder = b.folder("nb-1", "Señales", "Guía \"2\" de O'Brien", null)
        assertEquals("Guía \"2\" de O'Brien", drive.files.getValue(folder).name)
        assertEquals(folder, b.folder("nb-1", "Señales", "Guía \"2\" de O'Brien", folder))
        assertEquals(folder, backup().folder("nb-1", "Señales", "Guía \"2\" de O'Brien", null))
    }
}
