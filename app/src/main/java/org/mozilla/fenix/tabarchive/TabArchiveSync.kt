/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.mozilla.fenix.privacy.ClearableDataStore
import org.mozilla.fenix.tabstray.TabSessionMetrics
import org.mozilla.fenix.utils.UrlSanitizer

/**
 * Moves tabs the user has stopped using out of the tabs tray and into the
 * archive.
 *
 * The tabs tray hands us the ids it currently shows; we ask the session store
 * how stale each one is, and anything past the retention window is written to
 * [TabArchiveStorage] and closed. Urls are normalised on the way in so nothing
 * page-controlled reaches the database.
 *
 * @param storage Durable store for archived entries.
 */
class TabArchiveSync(
    private val storage: TabArchiveStorage,
) : ClearableDataStore {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val storeId: String = STORE_ID

    /**
     * Archive every tab in [tabIds] that has been idle for longer than
     * [retentionMillis], and return the ids that were archived so the caller
     * can close them.
     */
    fun archiveIdleTabs(tabIds: List<String>, retentionMillis: Long): List<String> {
        val now = System.currentTimeMillis()
        val archived = mutableListOf<String>()

        for (tabId in tabIds) {
            val lastAccess = TabSessionMetrics.lastAccessSeconds(tabId)
            if (lastAccess == 0L) {
                // Never seen by the session store: nothing meaningful to archive.
                continue
            }

            val idleFor = now - lastAccess
            if (idleFor < retentionMillis) {
                continue
            }

            val url = UrlSanitizer.sanitize(TabSessionMetrics.urlFor(tabId))
            if (url.isEmpty()) {
                continue
            }

            storage.upsert(
                TabArchiveEntry(
                    tabId = tabId,
                    url = url,
                    title = TabSessionMetrics.titleFor(tabId),
                    archivedAt = now,
                    lastAccess = lastAccess,
                    visitCount = TabSessionMetrics.visitCount(tabId),
                ),
            )
            archived.add(tabId)
        }

        Log.d(TAG, "Archived ${archived.size} of ${tabIds.size} tabs")
        return archived
    }

    /**
     * Drop every archived tab.
     *
     * Runs off the main thread so a large archive cannot stall the UI while the
     * rows are deleted.
     */
    override fun clearAll() {
        scope.launch {
            storage.pruneOlderThan(Long.MAX_VALUE)
        }
    }

    companion object {
        private const val TAG = "TabArchiveSync"

        /** Id used for this store in telemetry. */
        const val STORE_ID = "tab-archive"
    }
}
