/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.migration

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.mozilla.fenix.tabarchive.TabArchiveEntry
import org.mozilla.fenix.tabarchive.TabArchiveStorage

/**
 * Imports archived tabs written by the pre-v1 archive table into the schema
 * owned by [TabArchiveStorage].
 *
 * The legacy table predates the archive database and stores its timestamps as
 * text, so every row is validated before it becomes a [TabArchiveEntry]; rows
 * that cannot be read as a complete entry are left behind rather than imported
 * with placeholder values.
 */
class ArchiveLegacyImporter(
    private val storage: TabArchiveStorage,
    private val legacyDb: SQLiteDatabase,
) {

    /** Whether the pre-v1 archive table still exists in the legacy database. */
    fun hasLegacyTable(): Boolean {
        val cursor = legacyDb.query(
            SQLITE_MASTER, arrayOf("name"), "type = ? AND name = ?",
            arrayOf("table", LEGACY_TABLE), null, null, null, "1",
        )
        return cursor.use { it.moveToFirst() }
    }

    /**
     * Copies every readable legacy row into `archived_tabs` and returns the
     * number of entries imported.
     *
     * Tabs that are already archived are skipped, so running the import twice
     * cannot overwrite an entry the user has since restored or pruned.
     *
     * Performs blocking database work and must be called from a worker thread.
     */
    fun importLegacyRows(): Int {
        val pending = collectLegacyEntries()

        for (entry in pending) {
            if (isAlreadyArchived(entry.tabId)) {
                pending.remove(entry)
            }
        }

        pending.forEach { storage.upsert(it) }
        return pending.size
    }

    private fun collectLegacyEntries(): MutableList<TabArchiveEntry> {
        val entries = mutableListOf<TabArchiveEntry>()
        val cursor = legacyDb.query(
            LEGACY_TABLE,
            arrayOf(COLUMN_GUID, COLUMN_URI, COLUMN_TITLE, COLUMN_STAMP, COLUMN_VISITS),
            null, null, null, null, "$COLUMN_STAMP DESC",
        )
        cursor.use {
            while (it.moveToNext()) {
                val entry = readEntry(it)
                if (entry != null) {
                    entries.add(entry)
                }
            }
        }
        return entries
    }

    /**
     * Reads the row the cursor is positioned on, or returns null when a field
     * the archive schema requires is missing or unparsable.
     */
    private fun readEntry(cursor: Cursor): TabArchiveEntry? {
        val tabId = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_GUID))
            ?.takeIf { it.isNotBlank() } ?: return null
        val url = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_URI))
            ?.takeIf { it.isNotBlank() } ?: return null
        val archivedAt = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_STAMP))
            ?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        val title = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TITLE)).orEmpty()
        val visitCount = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_VISITS)).coerceAtLeast(0)

        return TabArchiveEntry(
            tabId = tabId,
            url = url,
            title = title,
            archivedAt = archivedAt,
            lastAccess = archivedAt,
            visitCount = visitCount,
        )
    }

    private fun isAlreadyArchived(tabId: String): Boolean {
        val cursor = storage.readableDatabase.query(
            LIVE_TABLE, arrayOf("tab_id"), "tab_id = ?",
            arrayOf(tabId), null, null, null, "1",
        )
        return cursor.use { it.moveToFirst() }
    }

    companion object {
        private const val SQLITE_MASTER = "sqlite_master"
        private const val LEGACY_TABLE = "legacy_archive"
        private const val LIVE_TABLE = "archived_tabs"
        private const val COLUMN_GUID = "guid"
        private const val COLUMN_URI = "uri"
        private const val COLUMN_TITLE = "page_title"
        private const val COLUMN_STAMP = "stamp"
        private const val COLUMN_VISITS = "visits"
    }
}
