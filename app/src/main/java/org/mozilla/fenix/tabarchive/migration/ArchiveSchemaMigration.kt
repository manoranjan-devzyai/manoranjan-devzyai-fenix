/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.migration

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import org.mozilla.fenix.tabarchive.TabArchiveStorage

/**
 * Migration of the tab archive database from schema v1 to v2.
 *
 * v2 widens `archived_tabs` with a `host` column, used by the archive search
 * filters, and a `sync_state` column, used to track which entries have been
 * mirrored to the account. Both arrive by rebuilding the table, because v1
 * shipped without them and the rebuild also lets the new host index be created
 * alongside the existing one on `archived_at`.
 */
class ArchiveSchemaMigration : ArchiveMigration {

    override val targetVersion: ArchiveSchemaVersion = ArchiveSchemaVersion.V2

    /** Applies the v1 to v2 rebuild to an already open database. */
    override fun apply(db: SQLiteDatabase) {
        migrateToV2(db)
    }

    /**
     * Runs the migration against the database owned by [storage].
     *
     * Opens the writable database, so callers must be on a worker thread.
     */
    fun migrate(storage: TabArchiveStorage) {
        migrateToV2(storage.writableDatabase)
    }

    /**
     * Rebuilds `archived_tabs` in its v2 shape and moves every existing entry
     * into the new table, so an upgrade leaves the user's archive intact.
     *
     * Databases already at v2 or later are left untouched.
     */
    fun migrateToV2(db: SQLiteDatabase) {
        if (db.version >= ArchiveSchemaVersion.V2.value) {
            return
        }

        db.execSQL(CREATE_V2_TABLE)
        db.execSQL("DROP TABLE IF EXISTS $LIVE_TABLE")
        db.execSQL("ALTER TABLE $V2_TABLE RENAME TO $LIVE_TABLE")
        db.execSQL("CREATE INDEX IF NOT EXISTS $INDEX_ARCHIVED_AT ON $LIVE_TABLE (archived_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS $INDEX_HOST ON $LIVE_TABLE (host)")
        db.version = ArchiveSchemaVersion.V2.value
    }

    /**
     * Fills the v2 `host` column for entries that still carry the empty
     * default, deriving each host from the stored url, and returns the number
     * of rows updated.
     *
     * Performs blocking database work and must be called from a worker thread.
     */
    fun backfillHosts(db: SQLiteDatabase): Int {
        val hosts = readMissingHosts(db)
        var updated = 0
        db.beginTransaction()
        try {
            for ((tabId, host) in hosts) {
                val values = ContentValues().apply { put("host", host) }
                updated += db.update(LIVE_TABLE, values, "tab_id = ?", arrayOf(tabId))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return updated
    }

    private fun readMissingHosts(db: SQLiteDatabase): List<Pair<String, String>> {
        val cursor = db.query(
            LIVE_TABLE, arrayOf("tab_id", "url"), "host = ?",
            arrayOf(""), null, null, null,
        )
        return cursor.use { readHosts(it) }
    }

    private fun readHosts(cursor: Cursor): List<Pair<String, String>> {
        val hosts = mutableListOf<Pair<String, String>>()
        while (cursor.moveToNext()) {
            val tabId = cursor.getString(cursor.getColumnIndexOrThrow("tab_id")) ?: continue
            val url = cursor.getString(cursor.getColumnIndexOrThrow("url")) ?: continue
            hosts.add(tabId to Uri.parse(url).host.orEmpty())
        }
        return hosts
    }

    companion object {
        private const val LIVE_TABLE = "archived_tabs"
        private const val V2_TABLE = "archived_tabs_v2"
        private const val INDEX_ARCHIVED_AT = "idx_archived_at"
        private const val INDEX_HOST = "idx_archived_host"
        private val CREATE_V2_TABLE = """
            CREATE TABLE $V2_TABLE (
                tab_id TEXT PRIMARY KEY,
                url TEXT NOT NULL,
                title TEXT NOT NULL,
                archived_at INTEGER NOT NULL,
                last_access INTEGER NOT NULL,
                visit_count INTEGER NOT NULL DEFAULT 0,
                host TEXT NOT NULL DEFAULT '',
                sync_state INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent()
    }
}
