package com.juanma.kit

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import kotlin.concurrent.thread

class UpdaterTest {
    @Test fun theLatestTagNamesTheReleaseAndItsApk() {
        val release = Updater.fromTag("https://github.com/juanmaacontreras/cuaderno/releases/tag/v59",
            "https://github.com", "juanmaacontreras/cuaderno", "cuaderno.apk")!!
        assertEquals(59L, release.version)
        assertEquals("https://github.com/juanmaacontreras/cuaderno/releases/download/v59/cuaderno.apk", release.apkUrl)
    }

    @Test fun anythingElseIsNot() {
        assertNull(Updater.fromTag("", "s", "o/r", "r.apk"))
        assertNull("no release yet: the page itself", Updater.fromTag("https://github.com/o/r/releases", "s", "o/r", "r.apk"))
        assertNull(Updater.fromTag("https://github.com/o/r/releases/tag/nightly", "s", "o/r", "r.apk"))
    }

    /** A site on this machine answering `/releases/latest` with [status] and [location]. */
    private fun site(status: Int, location: String?): Pair<ServerSocket, String> {
        val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (e: Exception) { break }
                socket.use {
                    val input = it.getInputStream().bufferedReader()
                    while (input.readLine()?.isNotEmpty() == true) {}
                    val head = "HTTP/1.1 $status X\r\n" + (location?.let { l -> "Location: $l\r\n" } ?: "") +
                        "Content-Length: 0\r\nConnection: close\r\n\r\n"
                    it.getOutputStream().write(head.toByteArray()); it.getOutputStream().flush()
                }
            }
        }
        return server to "http://127.0.0.1:${server.localPort}"
    }

    @Test fun itReadsTheRedirectWithoutFollowingIt() {
        val (server, base) = site(302, "https://github.com/o/cuaderno/releases/tag/v60")
        server.use {
            val release = Updater("o/cuaderno", site = base).latest()!!
            assertEquals(60L, release.version)
            assertEquals("$base/o/cuaderno/releases/download/v60/cuaderno.apk", release.apkUrl)
        }
    }

    @Test fun aRefusalOffersNothing() {
        val (server, base) = site(403, null)
        server.use { assertNull(Updater("o/cuaderno", site = base).latest()) }
    }
}

/** The download against a server on this machine: no network, no device. */
class UpdaterDownloadTest {
    private val apk = ByteArray(300_000) { (it * 31).toByte() }
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val dir = Files.createTempDirectory("updater").toFile()
    private val target = File(dir, "update-v9.apk")

    @Before fun start() {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (e: IOException) { break }
                socket.use { answer(it.getInputStream().bufferedReader().readLine().split(" ")[1], it.getOutputStream()) }
            }
        }
    }

    private fun answer(path: String, out: OutputStream) {
        fun head(status: String, vararg lines: String) =
            out.write(("HTTP/1.1 $status\r\nConnection: close\r\n" + lines.joinToString("") { "$it\r\n" } + "\r\n").toByteArray())
        when (path) {
            "/apk" -> {
                head("200 OK", "Content-Length: ${apk.size}")
                for (at in apk.indices step 10_000) { out.write(apk, at, minOf(10_000, apk.size - at)); out.flush() }
            }
            // GitHub answers the asset's address with a redirect to where the file is.
            "/moved" -> head("302 Found", "Location: ${url("/apk")}", "Content-Length: 0")
            // Says the whole size, sends a third and hangs up: a dropped connection.
            "/cut" -> {
                head("200 OK", "Content-Length: ${apk.size}")
                out.write(apk, 0, apk.size / 3)
            }
            else -> head("404 Not Found", "Content-Length: 0")
        }
        out.flush()
    }

    @After fun stop() {
        server.close()
        dir.deleteRecursively()
    }

    private fun url(path: String) = "http://127.0.0.1:${server.localPort}$path"

    @Test fun downloadsWholeReportingEachPercentUpTo100() {
        val seen = mutableListOf<Int>()
        Updater.download(url("/apk"), target) { seen += it }
        assertArrayEquals(apk, target.readBytes())
        assertEquals(seen.sorted(), seen)
        assertEquals(seen.distinct(), seen)
        assertEquals(100, seen.last())
        assertTrue("progress before the end, not one jump: $seen", seen.first() < 100)
        assertFalse(File(target.path + ".part").exists())
    }

    @Test fun followsTheRedirect() {
        Updater.download(url("/moved"), target) {}
        assertArrayEquals(apk, target.readBytes())
    }

    @Test fun aCutDownloadLeavesNoFile() {
        assertThrows(IOException::class.java) { Updater.download(url("/cut"), target) {} }
        assertFalse(target.exists())
        assertFalse(File(target.path + ".part").exists())
    }

    @Test fun anErrorStatusFails() {
        assertThrows(IOException::class.java) { Updater.download(url("/gone"), target) {} }
        assertFalse(target.exists())
    }
}
