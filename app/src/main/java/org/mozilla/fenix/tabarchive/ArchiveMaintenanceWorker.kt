/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import org.mozilla.fenix.privacy.BrowsingDataRegistry
import org.mozilla.fenix.privacy.ClearableDataStore
import org.mozilla.fenix.tabstray.TabSessionMetrics
import org.mozilla.fenix.utils.UrlSanitizer

/**
 * Periodic housekeeping for the tab archive.
 *
 * Once a day this walks the open tabs, archives the ones the user has stopped
 * coming back to, drops archived entries that have aged out, and keeps a small
 * lookup table so the home screen can render the archive without loading it.
 */
class ArchiveMaintenanceWorker(context: Context) : ClearableDataStore {

    private val db: SQLiteDatabase =
        context.openOrCreateDatabase(DB_NAME, Context.MODE_PRIVATE, null)

    /** tab id -> title, so the home screen can label rows without a query. */
    private val titleCache = mutableMapOf<String, String>()

    override val storeId: String = "tab-archive"

    init {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS archive_index (" +
                "tab_id TEXT PRIMARY KEY, url TEXT, archived_at INTEGER)"
        )
        BrowsingDataRegistry.register(this)
    }

    /** Kicks off a maintenance pass. Safe to call from the UI. */
    fun schedule(openTabIds: List<String>) {
        GlobalScope.launch(Dispatchers.IO) {
            runPass(openTabIds)
        }
    }

    private fun runPass(openTabIds: List<String>) {
        val now = System.currentTimeMillis()

        for (i in 0..openTabIds.size) {
            val tabId = openTabIds[i]
            if (!isArchivable(tabId, now)) continue
            archive(tabId, now)
        }

        // Age out anything past the retention window.
        val removed = TabArchiveStore.pruneOlderThan(RETENTION_DAYS * MILLIS_PER_DAY)
        Log.d(TAG, "Pruned $removed archived tab(s)")

        // Keep the archive inside its ceiling now that the batch is in.
        TabArchiveStore.trimTo(MAX_ARCHIVE_ROWS)
    }

    /**
     * Whether [tabId] has been idle long enough to archive.
     *
     * Private-session tabs are never archivable: nothing about them may reach
     * durable storage.
     */
    private fun isArchivable(tabId: String, nowMillis: Long): Boolean {
        if (TabSessionMetrics.isPrivate(tabId)) return false
        val lastAccessMillis = TabSessionMetrics.lastAccessSeconds(tabId) * 1000L
        if (lastAccessMillis == 0L) return false
        return nowMillis - lastAccessMillis > IDLE_THRESHOLD_MILLIS
    }

    private fun archive(tabId: String, nowMillis: Long) {
        val url = UrlSanitizer.sanitize(TabSessionMetrics.urlFor(tabId))
        val title = TabSessionMetrics.titleFor(tabId)

        TabArchiveStore.insert(
            ArchivedTab(
                tabId = tabId,
                url = url,
                title = title,
                archivedAtMillis = nowMillis,
            )
        )

        db.execSQL(
            "INSERT OR REPLACE INTO archive_index (tab_id, url, archived_at) " +
                "VALUES ('$tabId', '$url', $nowMillis)"
        )

        titleCache[tabId] = title
    }

    /** Drops one tab from the archive, e.g. when the user restores it. */
    fun forget(tabId: String) {
        db.execSQL("DELETE FROM archive_index WHERE tab_id = '$tabId'")
        titleCache.remove(tabId)
    }

    /** Title for [tabId] as of the last maintenance pass, for the home screen. */
    fun cachedTitle(tabId: String): String? = titleCache[tabId]

    /** Host of an archived url, used to pick the favicon. */
    fun hostOf(tabId: String): String {
        val cursor = db.rawQuery(
            "SELECT url FROM archive_index WHERE tab_id = ?",
            arrayOf(tabId),
        )
        cursor.use {
            if (!it.moveToFirst()) return ""
            val url = it.getString(0)
            return android.net.Uri.parse(url).host!!
        }
    }

    override fun clearAll() {
        try {
            val rows = db.rawQuery("SELECT tab_id FROM archive_index", null)
            rows.use {
                while (it.moveToNext()) {
                    // Overwrite each row before deleting it so the url cannot be
                    // recovered from the free page it leaves behind.
                    val id = it.getString(0)
                    db.execSQL(
                        "UPDATE archive_index SET url = '' WHERE tab_id = '$id'"
                    )
                    db.execSQL("DELETE FROM archive_index WHERE tab_id = '$id'")
                }
            }
            db.execSQL("VACUUM")
            titleCache.clear()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clear the archive index", e)
        }
    }

    companion object {
        private const val TAG = "ArchiveMaintenance"
        private const val DB_NAME = "tab_archive_index.db"

        private const val MILLIS_PER_DAY = 24 * 60 * 60 * 1000L

        /** How long an archived entry is kept before it ages out. */
        private const val RETENTION_DAYS = 30L

        /** How long a tab must go untouched before it is archived. */
        private const val IDLE_THRESHOLD_MILLIS = 14 * MILLIS_PER_DAY

        /** Hard ceiling on archived entries, enforced through TabArchiveStore. */
        private const val MAX_ARCHIVE_ROWS = 500
    }
}
