package cuaderno.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The backup in the Drive (phase 6, slice 2): a notebook taken apart into its file's parts and
 * put back together comes back the same, and only what changed goes up, the manifest last.
 */
class BackupTest {
    @get:Rule val folder = TemporaryFolder()

    private fun stroke(y: Float): Stroke {
        val builder = StrokeBuilder(Tool.PEN, 0xFF2E3440.toInt(), 1.1f)
        for (i in 0..10) builder.add(100f + i * 5f, y + i, 0.5f, i * 4f, 0f, 0f)
        return builder.build()
    }

    private val guide = "%PDF-1.4 a made-up handout".toByteArray() + ByteArray(500) { (it * 13).toByte() }
    private val photo = ByteArray(300) { (it * 7).toByte() }

    /** Two PDF pages, one with a picture, then a page of ink with a star: every kind of part. */
    private fun notebook(pages: List<Page>? = null, title: String = "Teoría · Unidad 3") = Notebook(
        "nb-1", title, "2026-12-02T18:00:00-03:00", "2026-12-02T19:00:00-03:00",
        pages ?: listOf(
            Page("p1", 595f, 842f, Paper.BLANK, listOf(stroke(100f)), pdf = PdfPage(PdfPage.nameFor(guide), guide, 0)),
            Page("p2", 595f, 842f, Paper.BLANK, emptyList(), listOf(Picture(Picture.nameFor(photo, "jpg"), photo, 1f, 2f, 3f, 4f)),
                PdfPage(PdfPage.nameFor(guide), guide, 1)),
            Page("p3", 595f, 842f, Paper.GRID, listOf(stroke(300f), stroke(400f)), favourite = true),
        ))

    /** What the Drive holds after a plan is carried out in full. */
    private fun done(plan: BackupPlan) = plan.fingerprints

    // --- parts ---------------------------------------------------------------------------------

    @Test fun takenApartAndPutBackANotebookIsTheSameFile() {
        val n = notebook()
        val parts = NotebookFile.parts(n)
        assertEquals("manifest first, then pages, then attachments",
            listOf("manifest.json", "pages/p1.strokes", "pages/p2.strokes", "pages/p3.strokes"), parts.keys.take(4))
        val back = NotebookFile.fromParts(parts.keys) { parts.getValue(it) }
        val again = NotebookFile.parts(back)
        assertEquals(parts.keys.toList(), again.keys.toList())
        for ((name, bytes) in parts) assertArrayEquals(name, bytes, again[name])
    }

    @Test fun everyKeptOldFileComesBackFromItsPartsAsItself() {
        for (fixture in listOf("v1", "v2", "v3")) {
            val file = File(javaClass.getResource("/$fixture.cuaderno")!!.toURI())
            val read = NotebookFile.read(file)
            val parts = NotebookFile.parts(read)
            val restored = folder.newFile("$fixture-back.cuaderno")
            NotebookFile.writeParts(restored, parts)
            val again = NotebookFile.parts(NotebookFile.read(restored))
            assertEquals(fixture, parts.keys.toList(), again.keys.toList())
            for ((name, bytes) in parts) assertArrayEquals("$fixture $name", bytes, again[name])
        }
    }

    @Test fun aFileWrittenFromPartsIsTheFileWriteWrites() {
        val n = notebook()
        val written = folder.newFile("a.cuaderno"); NotebookFile.write(written, n)
        val fromParts = folder.newFile("b.cuaderno"); NotebookFile.writeParts(fromParts, NotebookFile.parts(n))
        assertArrayEquals(written.readBytes(), fromParts.readBytes())
    }

    @Test fun aMissingPartIsRefusedNotHalfRestored() {
        val parts = NotebookFile.parts(notebook())
        parts.remove("pages/p3.strokes")
        try {
            NotebookFile.fromParts(parts.keys) { parts[it] ?: throw FormatException("missing '$it'") }
            throw AssertionError("restored a notebook with a page missing")
        } catch (e: FormatException) {
            assertTrue(e.message!!.contains("p3"))
        }
    }

    // --- the plan ------------------------------------------------------------------------------

    @Test fun theFirstTimeEverythingGoesUpTheManifestLast() {
        val plan = BackupPlan.of(notebook(), emptyMap())
        assertEquals("manifest.json", plan.parts.last())
        assertEquals(NotebookFile.parts(notebook()).keys, plan.parts.toSet())
        assertEquals(listOf(0, 1, 2), plan.images)
        assertTrue(plan.gone.isEmpty())
    }

    @Test fun nothingChangedNothingGoes() {
        val plan = BackupPlan.of(notebook(), done(BackupPlan.of(notebook(), emptyMap())))
        assertTrue("parts ${plan.parts} images ${plan.images} gone ${plan.gone}", plan.nothing)
    }

    @Test fun writingOnAPageSendsThatPageItsPictureAndTheManifest() {
        val before = done(BackupPlan.of(notebook(), emptyMap()))
        val n = notebook()
        val written = n.pages.mapIndexed { i, p -> if (i == 2) p.with(p.strokes + stroke(500f)) else p }
        val plan = BackupPlan.of(notebook(written), before)
        assertEquals(listOf("pages/p3.strokes", "manifest.json"), plan.parts)
        assertEquals(listOf(2), plan.images)
        assertTrue(plan.gone.isEmpty())
    }

    @Test fun aPdfAlreadyUpIsNeverSentAgain() {
        val before = done(BackupPlan.of(notebook(), emptyMap()))
        val n = notebook()
        val written = n.pages.mapIndexed { i, p -> if (i == 0) p.with(p.strokes + stroke(600f)) else p }
        val plan = BackupPlan.of(notebook(written), before)
        assertTrue(plan.parts.none { it.startsWith("attachments/") })
        assertEquals(listOf("pages/p1.strokes", "manifest.json"), plan.parts)
    }

    @Test fun aRenamedNotebookSendsOnlyItsManifest() {
        val before = done(BackupPlan.of(notebook(), emptyMap()))
        val plan = BackupPlan.of(notebook(title = "Teoría · Unidad 3 (bis)"), before)
        assertEquals(listOf("manifest.json"), plan.parts)
        assertTrue(plan.images.isEmpty())
    }

    @Test fun aDeletedPageGoesAfterTheManifestAndTheLaterPicturesMove() {
        val before = done(BackupPlan.of(notebook(), emptyMap()))
        val n = notebook()
        val plan = BackupPlan.of(notebook(listOf(n.pages[0], n.pages[2])), before)
        assertEquals("only the manifest: the kept pages' ink is up", listOf("manifest.json"), plan.parts)
        assertEquals("the third page is now the second: its picture again", listOf(1), plan.images)
        assertEquals(setOf("pages/p2.strokes", "paginas/003.png", "attachments/${Picture.nameFor(photo, "jpg")}"), plan.gone.toSet())
    }

    @Test fun aCutHalfWayAndARetrySendOnlyWhatDidNotGetUp() {
        val before = done(BackupPlan.of(notebook(), emptyMap()))
        val n = notebook()
        val written = n.pages.map { it.with(it.strokes + stroke(700f)) }
        val plan = BackupPlan.of(notebook(written), before)
        // The first part got up, then the connection went: only its fingerprint was recorded.
        val partly = before + (plan.parts[0] to plan.fingerprints.getValue(plan.parts[0]))
        val retry = BackupPlan.of(notebook(written), partly)
        assertEquals(plan.parts.drop(1), retry.parts)
        assertEquals("manifest.json", retry.parts.last())
    }

    @Test fun anotherStarOrPaperRedrawsThatPagesPicture() {
        val before = done(BackupPlan.of(notebook(), emptyMap()))
        val n = notebook()
        val plan = BackupPlan.of(notebook(listOf(n.pages[0], n.pages[1], n.pages[2].withPaper(Paper.RULED))), before)
        assertEquals(listOf("manifest.json"), plan.parts)
        assertEquals(listOf(2), plan.images)
    }
}
