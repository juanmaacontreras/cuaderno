package com.cuaderno.app

import com.cuaderno.app.cloud.DriveNow
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `ahora.png` in the Drive, against a stand-in Drive on this machine. */
class DriveNowTest {
    private val drive = FakeDrive()
    private val ids = object : DriveNow.Ids { override var folder: String? = null; override var file: String? = null }
    private val now = DriveNow(ids, drive.base)

    @After fun stop() = drive.close()

    @Test fun theFirstTimeMakesTheFolderAndTheFileThenOnlyReplacesIt() {
        now.put("t", byteArrayOf(1, 2, 3))
        val folder = drive.files.entries.single { it.value.name == "Cuaderno" }.key
        val file = drive.files.entries.single { it.value.name == "ahora.png" }
        assertEquals(folder, file.value.parent)
        assertArrayEquals(byteArrayOf(1, 2, 3), file.value.content)
        assertEquals(folder, ids.folder); assertEquals(file.key, ids.file)

        drive.requests.clear()
        now.put("t", byteArrayOf(9, 9))
        val r = drive.requests.single()
        assertEquals("one request: the new content", "PATCH", r.override)
        assertArrayEquals(byteArrayOf(9, 9), drive.files[file.key]!!.content)
        assertEquals("still one file", 1, drive.files.values.count { it.name == "ahora.png" })
    }

    @Test fun aFolderAndFileAlreadyThereAreReusedNotDoubled() {
        now.put("t", byteArrayOf(1))
        // The ids forgotten (the app reinstalled): it finds them by name.
        ids.folder = null; ids.file = null
        now.put("t", byteArrayOf(2))
        assertEquals(1, drive.files.values.count { it.name == "Cuaderno" })
        assertEquals(1, drive.files.values.count { it.name == "ahora.png" })
    }

    @Test fun aFileDeletedInTheDriveIsMadeAgain() {
        now.put("t", byteArrayOf(1))
        drive.files.clear()
        now.put("t", byteArrayOf(5))
        assertArrayEquals(byteArrayOf(5), drive.files.values.single { it.name == "ahora.png" }.content)
    }

    @Test fun aFailureThrowsAndRemembersNothingNew() {
        drive.fail = true
        val thrown = runCatching { now.put("t", byteArrayOf(1)) }.exceptionOrNull()
        assertTrue(thrown != null)
        assertNull(ids.folder); assertNull(ids.file)
    }

    @Test fun theTokenGoesInEveryRequest() {
        now.put("secret-token", byteArrayOf(1))
        assertTrue(drive.requests.isNotEmpty())
        assertTrue(drive.requests.all { it.auth == "Bearer secret-token" })
        assertEquals("cuenta@gmail.com", now.account("secret-token"))
    }
}
