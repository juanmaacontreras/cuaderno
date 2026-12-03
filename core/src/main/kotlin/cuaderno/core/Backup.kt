package cuaderno.core

/**
 * What a notebook's backup in the Drive needs this time (phase 6, slice 2; layout in
 * docs/format.md, "The backup"). The backup is the notebook file's parts one by one (see
 * [NotebookFile.parts]) plus a picture of each page to read. Only what changed goes up: the app
 * keeps, for each notebook, each uploaded thing's fingerprint ([uploaded]), and this compares.
 *
 * The order keeps the Drive's copy whole at every step: parts and pictures first, the manifest
 * after them, and what is no longer used deleted last. A cut anywhere leaves the previous
 * manifest pointing at parts that are all still there. Recording each fingerprint as soon as
 * its upload succeeds is safe: a retry skips what got up and still sends the manifest last.
 */
class BackupPlan(
    /** Parts to upload, by name, in order; `manifest.json` last when it is among them. */
    val parts: List<String>,
    /** Pages (from 0) whose picture ([image]) to draw and upload, before the manifest. */
    val images: List<Int>,
    /** Names (parts and pictures) to delete from the Drive, after everything else. */
    val gone: List<String>,
    /** Every name's fingerprint once this is done: record each as its upload succeeds. */
    val fingerprints: Map<String, String>,
) {
    val nothing: Boolean get() = parts.isEmpty() && images.isEmpty() && gone.isEmpty()

    companion object {
        const val MANIFEST = "manifest.json"

        /** The picture of page [index] (from 0), named so they sort in reading order. */
        fun image(index: Int) = "paginas/%03d.png".format(index + 1)

        /**
         * The plan for [notebook] against what was [uploaded] (name to fingerprint) last time;
         * empty when nothing was. [parts] is [NotebookFile.parts] of it, passed in when the
         * caller has it already.
         */
        fun of(notebook: Notebook, uploaded: Map<String, String>,
               parts: Map<String, ByteArray> = NotebookFile.parts(notebook)): BackupPlan {
            val now = LinkedHashMap<String, String>()
            for ((name, bytes) in parts) {
                // Attachments are named by their content: the same name is the same bytes.
                now[name] = if (name.startsWith("attachments/")) name else fingerprint(bytes)
            }
            // A page's picture changes with its ink, with anything else about it (paper,
            // pictures, star, PDF) and with its place, which is in the picture's name.
            for ((index, page) in notebook.pages.withIndex()) {
                now[image(index)] = fingerprint((NotebookFile.entry(page).toString() + now.getValue("pages/${page.id}.strokes")).toByteArray())
            }

            val upload = now.keys.filter { !it.startsWith("paginas/") && it != MANIFEST && uploaded[it] != now[it] }
            val images = notebook.pages.indices.filter { uploaded[image(it)] != now[image(it)] }
            val manifest = upload.isNotEmpty() || images.isNotEmpty() || uploaded[MANIFEST] != now[MANIFEST]
            val gone = uploaded.keys.filter { it !in now }
            return BackupPlan(if (manifest) upload + MANIFEST else upload, images, gone, now)
        }

        /** SHA-256 of [bytes] in hex. */
        fun fingerprint(bytes: ByteArray): String =
            java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
