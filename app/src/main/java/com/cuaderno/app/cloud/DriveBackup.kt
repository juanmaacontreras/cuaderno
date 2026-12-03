package com.cuaderno.app.cloud

import cuaderno.core.BackupRemote
import cuaderno.core.BackupSource
import java.io.IOException
import java.net.URLEncoder

/**
 * The backup's side of the Drive (phase 6, slice 2), for one run with one [token]: the folders
 * `Cuaderno/<subject>/<title>/` and the parts in them, as docs/format.md lays out. A notebook's
 * folder carries its id in `appProperties` (`cuaderno` = id), so it is found wherever it went.
 * `Cuaderno/` itself is [DriveNow]'s, shared through [ids]. It also reads them back to restore
 * ([BackupSource]). Every failure throws.
 */
class DriveBackup(
    private val ids: DriveNow.Ids,
    private val token: String,
    private val base: String = "https://www.googleapis.com",
) : BackupRemote, BackupSource {
    private val now = DriveNow(ids, base)
    /** Folders found or made in this run, by parent and name. */
    private val made = HashMap<Pair<String, String>, String>()

    private class Meta(val id: String, val name: String, val parents: List<String>, val trashed: Boolean, val folder: Boolean = false)

    override fun folder(id: String, subject: String?, title: String, known: String?): String {
        val parent = where(subject)
        val found = known?.let { meta(it) }?.takeIf { !it.trashed } ?: marked(id)
        if (found == null) return create(title, parent, FOLDER_TYPE, """"appProperties":{"$MARK":${DriveHttp.quote(id)}}""")
        if (found.name != title || found.parents != listOf(parent)) {
            val move = if (found.parents == listOf(parent)) "" else
                "&addParents=$parent&removeParents=${found.parents.joinToString(",")}"
            ok(DriveHttp.send("POST", "$base/drive/v3/files/${found.id}?fields=id$move", token, JSON,
                """{"name":${DriveHttp.quote(title)}}""".toByteArray(), DriveHttp.PATCH))
        }
        return found.id
    }

    override fun put(folder: String, name: String, bytes: ByteArray, type: String, known: String?): String {
        if (known != null && replace(known, bytes, type)) return known
        val dir = name.substringBeforeLast('/', "")
        val parent = if (dir.isEmpty()) folder else child(folder, dir)
        val file = name.substringAfterLast('/')
        // Lost track of its id (a record lost, a notebook back from the Papelera): the same name is replaced, never doubled.
        search("name = ${DriveHttp.literal(file)} and ${DriveHttp.literal(parent)} in parents and trashed = false").firstOrNull()?.let {
            if (replace(it.id, bytes, type)) return it.id
        }
        val boundary = "cuaderno-${System.nanoTime()}"
        val meta = """{"name":${DriveHttp.quote(file)},"parents":["$parent"]}"""
        val body = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
            "--$boundary\r\nContent-Type: $type\r\n\r\n").toByteArray() + bytes + "\r\n--$boundary--\r\n".toByteArray()
        return id(ok(DriveHttp.send("POST", "$base/upload/drive/v3/files?uploadType=multipart&fields=id", token,
            "multipart/related; boundary=$boundary", body)))
    }

    override fun trash(file: String) {
        val (status, _) = DriveHttp.send("POST", "$base/drive/v3/files/$file?fields=id", token, JSON,
            """{"trashed":true}""".toByteArray(), DriveHttp.PATCH)
        if (status != 404) ok(status to "")
    }

    override fun retire(folder: String) {
        val found = meta(folder) ?: return
        val bin = child(now.folder(token), TRASH)
        if (found.parents == listOf(bin)) return
        ok(DriveHttp.send("POST", "$base/drive/v3/files/$folder?fields=id&addParents=$bin&removeParents=${found.parents.joinToString(",")}",
            token, JSON, "{}".toByteArray(), DriveHttp.PATCH))
    }

    // --- reading back (restore) --------------------------------------------------------------

    override fun notebooks(): List<BackupSource.Found> {
        val top = now.folder(token)
        // With drive.file the app sees only what it made: every folder of it, in one list.
        val all = list("mimeType = '$FOLDER_TYPE' and trashed = false")
        val byId = all.associateBy { it.first.id }
        val bin = all.firstOrNull { it.first.name == TRASH && it.first.parents == listOf(top) }?.first?.id
        return all.mapNotNull { (m, mark) ->
            val id = mark ?: return@mapNotNull null
            val parent = m.parents.firstOrNull() ?: return@mapNotNull null
            when {
                parent == top -> BackupSource.Found(m.id, id, m.name, null, false)
                parent == bin -> BackupSource.Found(m.id, id, m.name, null, true)
                byId[parent]?.first?.parents == listOf(top) -> BackupSource.Found(m.id, id, m.name, byId.getValue(parent).first.name, false)
                else -> null  // somewhere else (moved by hand): not offered
            }
        }.sortedWith(compareBy({ it.retired }, { it.subject ?: "" }, { it.title }))
    }

    override fun parts(folder: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((m, _) in list("${DriveHttp.literal(folder)} in parents and trashed = false", withType = true)) {
            if (m.folder) for ((f, _) in list("${DriveHttp.literal(m.id)} in parents and trashed = false")) out["${m.name}/${f.name}"] = f.id
            else out[m.name] = m.id
        }
        return out
    }

    override fun download(file: String): ByteArray {
        val (status, bytes) = DriveHttp.bytes("GET", "$base/drive/v3/files/$file?alt=media", token)
        if (status !in 200..299) throw IOException("Drive answered $status")
        return bytes
    }

    // --- Claude's deliveries (phase 7) -----------------------------------------------------------

    /**
     * The files Claude left in notebook [id]'s folder, by name: `claude-*.json` deliveries and
     * the pictures they name. Empty when the notebook has no folder (never backed up). Needs the
     * read permission: with `drive.file` alone the connector's files are invisible.
     */
    fun deliveries(id: String): Map<String, String> {
        val folder = marked(id)?.id ?: return emptyMap()
        return list("${DriveHttp.literal(folder)} in parents and name contains 'claude-' and trashed = false")
            .filter { it.first.name.startsWith(PREFIX) }.associate { it.first.name to it.first.id }
    }

    /** Every file matching [query], all pages of the answer, with its `cuaderno` mark if any. */
    private fun list(query: String, withType: Boolean = false): List<Pair<Meta, String?>> {
        val out = ArrayList<Pair<Meta, String?>>()
        var page: String? = null
        do {
            val answer = ok(DriveHttp.send("GET", "$base/drive/v3/files?q=${URLEncoder.encode(query, "UTF-8")}" +
                "&fields=nextPageToken,files(id,name,parents,trashed,mimeType,appProperties)&pageSize=1000&spaces=drive" +
                (page?.let { "&pageToken=${URLEncoder.encode(it, "UTF-8")}" } ?: ""), token))
            for (f in DriveHttp.files(answer)) {
                val m = parse(f)
                out += Meta(m.id, m.name, m.parents, m.trashed, f.contains(FOLDER_TYPE)) to
                    f.substringAfter("\"appProperties\"", "").takeIf { it.isNotEmpty() }?.let { DriveHttp.field(it, MARK) }
            }
            page = DriveHttp.next(answer)
        } while (page != null)
        return out
    }

    // --- folders -------------------------------------------------------------------------------

    /** `Cuaderno/<subject>/`, or `Cuaderno/` for a notebook without one. */
    private fun where(subject: String?): String {
        val top = now.folder(token)
        if (subject == null) return top
        // Remembered `Cuaderno/` gone (he deleted it): found or made again, once.
        return try { child(top, subject) } catch (e: Gone) { ids.folder = null; ids.file = null; made.clear(); child(now.folder(token), subject) }
    }

    private fun child(parent: String, name: String): String = made.getOrPut(parent to name) {
        search("name = ${DriveHttp.literal(name)} and mimeType = '$FOLDER_TYPE' and ${DriveHttp.literal(parent)} in parents and trashed = false")
            .firstOrNull()?.id ?: create(name, parent, FOLDER_TYPE, null)
    }

    private fun create(name: String, parent: String, type: String, extra: String?): String {
        val body = """{"name":${DriveHttp.quote(name)},"mimeType":"$type","parents":["$parent"]${extra?.let { ",$it" } ?: ""}}"""
        val (status, answer) = DriveHttp.send("POST", "$base/drive/v3/files?fields=id", token, JSON, body.toByteArray())
        if (status == 404) throw Gone()
        return id(ok(status to answer))
    }

    private fun marked(id: String): Meta? =
        search("appProperties has { key='$MARK' and value=${DriveHttp.literal(id)} } and trashed = false").firstOrNull()

    private fun meta(file: String): Meta? {
        val (status, answer) = DriveHttp.send("GET", "$base/drive/v3/files/$file?fields=id,name,parents,trashed", token)
        if (status == 404) return null
        return parse(ok(status to answer))
    }

    private fun search(query: String): List<Meta> {
        val answer = ok(DriveHttp.send("GET", "$base/drive/v3/files?q=${URLEncoder.encode(query, "UTF-8")}" +
            "&fields=files(id,name,parents,trashed)&spaces=drive", token))
        return DriveHttp.files(answer).map { parse(it) }
    }

    private fun parse(json: String) = Meta(DriveHttp.field(json, "id") ?: throw IOException("no id in Drive's answer"),
        DriveHttp.field(json, "name") ?: "", DriveHttp.strings(json, "parents"), Regex("\"trashed\"\\s*:\\s*true").containsMatchIn(json))

    // --- files ---------------------------------------------------------------------------------

    /** New content for a file; false when it is gone (404). */
    private fun replace(file: String, bytes: ByteArray, type: String): Boolean {
        val (status, answer) = DriveHttp.send("POST", "$base/upload/drive/v3/files/$file?uploadType=media&fields=id", token,
            type, bytes, DriveHttp.PATCH)
        if (status == 404) return false
        ok(status to answer)
        return true
    }

    private fun ok(answer: Pair<Int, String>): String {
        if (answer.first !in 200..299) throw IOException("Drive answered ${answer.first}")
        return answer.second
    }

    private fun id(json: String) = DriveHttp.field(json, "id") ?: throw IOException("no id in Drive's answer")

    private class Gone : IOException("gone")

    companion object {
        const val MARK = "cuaderno"
        const val TRASH = "Papelera"
        /** What every file Claude leaves in a notebook's folder is named with. */
        const val PREFIX = "claude-"
        const val FOLDER_TYPE = DriveNow.FOLDER_TYPE
        private const val JSON = "application/json; charset=UTF-8"
    }
}
