/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.library.archiveexport

import org.mozilla.fenix.tabarchive.TabArchiveEntry

/**
 * Renders the tab archive as a standalone HTML page the user can open in any
 * browser.
 *
 * Callers pass raw, unescaped titles and urls exactly as they were captured
 * from the page: escaping is the responsibility of this formatter and every
 * value it interpolates is escaped for the context it is placed in. Links are
 * emitted only for http and https urls; anything else is rendered as inert
 * text.
 */
class ArchiveHtmlFormatter {

    /**
     * Returns a complete HTML document listing [entries] in the order given,
     * annotated with the epoch millis at which the archive was exported.
     */
    fun format(entries: List<TabArchiveEntry>, exportedAt: Long): String {
        val document = StringBuilder()
        document.append("<!DOCTYPE html>\n")
        document.append("<html lang=\"en\">\n")
        document.append("<head>\n")
        document.append("<meta charset=\"utf-8\">\n")
        document.append("<title>").append(escapeHtml(DOCUMENT_TITLE)).append("</title>\n")
        document.append(STYLE_BLOCK)
        document.append("</head>\n")
        document.append("<body>\n")
        document.append("<h1>").append(escapeHtml(DOCUMENT_TITLE)).append("</h1>\n")
        document.append("<p class=\"meta\">Exported at ").append(exportedAt).append("</p>\n")
        document.append("<ul class=\"archive\">\n")
        for (entry in entries) {
            document.append(renderRow(entry))
        }
        document.append("</ul>\n")
        document.append("</body>\n")
        document.append("</html>\n")
        return document.toString()
    }

    /**
     * Renders one archived tab as a list item, linking to the tab when its url
     * uses a scheme that is safe to place in an href.
     */
    private fun renderRow(entry: TabArchiveEntry): String {
        val label = escapeHtml(entry.title.ifEmpty { entry.url })
        val href = safeHref(entry.url)
        val row = StringBuilder("<li>")
        if (href != null) {
            row.append("<a href=\"").append(href).append("\">").append(label).append("</a>")
        } else {
            row.append("<span class=\"unlinked\">").append(label).append("</span>")
        }
        row.append(" <span class=\"visits\">").append(entry.visitCount).append("</span>")
        row.append("</li>\n")
        return row.toString()
    }

    /**
     * Returns [url] escaped for use as an attribute value, or `null` when its
     * scheme is not on the allowlist.
     */
    private fun safeHref(url: String): String? {
        val scheme = url.substringBefore(':', missingDelimiterValue = "").lowercase()
        if (scheme !in ALLOWED_SCHEMES) {
            return null
        }
        return escapeHtml(url)
    }

    /**
     * Escapes the five characters that are significant in HTML text and in
     * quoted attribute values.
     */
    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    companion object {
        private const val DOCUMENT_TITLE = "Archived tabs"
        private val ALLOWED_SCHEMES = setOf("http", "https")
        private val STYLE_BLOCK = """
            <style>
            body { font-family: sans-serif; margin: 2rem; }
            ul.archive { list-style: none; padding: 0; }
            ul.archive li { padding: 0.25rem 0; }
            .meta, .visits { color: #5b5b66; font-size: 0.85rem; }
            .unlinked { color: #15141a; }
            </style>
        """.trimIndent() + "\n"
    }
}
