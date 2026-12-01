package com.cuaderno.app

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import cuaderno.core.Page

/**
 * The PDF's own index: the bookmarks it carries (chapters, sections, exercises), read with
 * PdfBox, each pointing at a page of the notebook. Phase 4, slice 4 (2026-12-01).
 */
object PdfIndex {
    /** One bookmark: its [title], how deep it sits (0 at the top), and the notebook page it opens. */
    data class Entry(val title: String, val depth: Int, val page: Int)

    /**
     * The entry the reader is in on notebook page [page]: the one opening the nearest page at or
     * before it (of several opening the same page, the last, usually the deepest). -1 before the first.
     */
    fun currentEntry(entries: List<Entry>, page: Int): Int {
        var found = -1
        for ((i, e) in entries.withIndex()) if (e.page <= page && (found < 0 || e.page >= entries[found].page)) found = i
        return found
    }

    /** Deeper than this is not shown: an index is for finding a section, not every line. */
    private const val MAX_DEPTH = 3

    /**
     * Every PDF in [pages], in the order they first appear, its bookmarks mapped to the notebook
     * page that shows that PDF page. Bookmarks to a page no longer in the notebook (sent to
     * the trash) are left out. A PDF that cannot be read gives none. Off the main thread.
     */
    fun read(context: Context, pages: List<Page>): List<Entry> {
        PDFBoxResourceLoader.init(context.applicationContext)
        val entries = ArrayList<Entry>()
        val seen = HashSet<String>()
        for (sheet in pages) {
            val pdf = sheet.pdf ?: continue
            if (!seen.add(pdf.name)) continue
            // The notebook page showing each page of this PDF.
            val where = HashMap<Int, Int>()
            for ((i, p) in pages.withIndex()) p.pdf?.takeIf { it.name == pdf.name }?.let { where.putIfAbsent(it.index, i) }
            try {
                PDDocument.load(pdf.bytes).use { doc ->
                    val outline = doc.documentCatalog.documentOutline ?: return@use
                    walk(doc, outline, 0, where, entries)
                }
            } catch (e: Exception) {
                // Unreadable or locked: no index from it.
            }
        }
        return entries
    }

    private fun walk(doc: PDDocument, node: PDOutlineNode, depth: Int, where: Map<Int, Int>, into: MutableList<Entry>) {
        if (depth >= MAX_DEPTH) return
        var item: PDOutlineItem? = node.firstChild
        var guard = 0
        // A broken outline can loop: no more than a few thousand.
        while (item != null && guard++ < 5000) {
            val title = item.title?.trim().orEmpty()
            val target = try {
                item.findDestinationPage(doc)?.let { doc.pages.indexOf(it) }
            } catch (e: Exception) {
                null
            }
            val page = target?.takeIf { it >= 0 }?.let { where[it] }
            if (title.isNotEmpty() && page != null) into.add(Entry(title, depth, page))
            walk(doc, item, depth + 1, where, into)
            item = item.nextSibling
        }
    }
}
