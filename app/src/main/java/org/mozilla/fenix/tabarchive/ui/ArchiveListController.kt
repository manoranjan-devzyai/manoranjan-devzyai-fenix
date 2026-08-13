/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.fenix.tabarchive.TabArchiveCache
import org.mozilla.fenix.tabarchive.TabArchiveEntry
import org.mozilla.fenix.tabarchive.TabArchiveManager
import org.mozilla.fenix.tabarchive.TabArchiveTelemetry

/** Actions available on the archived-tabs list. */
interface ArchiveListController {

    /** Restores [entry] and opens it in the browser. */
    fun handleEntryClicked(entry: TabArchiveEntry)

    /** Restores [entry] into the session, keeping the user on the list. */
    fun handleRestoreClicked(entry: TabArchiveEntry)

    /** Drops [entry] from the archive without reopening it. */
    fun handleSwipeToDelete(entry: TabArchiveEntry)

    /** Applies [query] to the list of archived tabs. */
    fun handleSearchQueryChanged(query: String)

    /** Discards every archived tab. */
    fun handleClearAll()
}

/**
 * Default controller for the archived-tabs list.
 *
 * Storage work is handed to [TabArchiveManager] and [TabArchiveCache] on the IO
 * dispatcher; [scope] is expected to be a main-thread view lifecycle scope so
 * the navigation and list callbacks run on the UI thread.
 */
class DefaultArchiveListController(
    private val archiveManager: TabArchiveManager,
    private val archiveCache: TabArchiveCache,
    private val telemetry: TabArchiveTelemetry,
    private val scope: CoroutineScope,
    private val openToBrowser: (String) -> Unit,
    private val onArchiveChanged: () -> Unit,
    private val onSearchQueryChanged: (String) -> Unit,
) : ArchiveListController {

    override fun handleEntryClicked(entry: TabArchiveEntry) {
        restore(entry, openAfterRestore = true)
    }

    override fun handleRestoreClicked(entry: TabArchiveEntry) {
        restore(entry, openAfterRestore = false)
    }

    override fun handleSwipeToDelete(entry: TabArchiveEntry) {
        scope.launch {
            archiveManager.restore(entry.tabId)
            archiveCache.invalidate()
            onArchiveChanged()
        }
    }

    override fun handleSearchQueryChanged(query: String) {
        onSearchQueryChanged(query)
    }

    override fun handleClearAll() {
        scope.launch {
            archiveManager.prune(CLEAR_ALL_RETENTION_MS)
            archiveCache.invalidate()
            telemetry.record(TabArchiveTelemetry.Event.Pruned)
            telemetry.flush()
            onArchiveChanged()
        }
    }

    private fun restore(entry: TabArchiveEntry, openAfterRestore: Boolean) {
        scope.launch {
            archiveManager.restore(entry.tabId)
            withContext(Dispatchers.IO) {
                archiveCache.recordRestore(entry)
            }
            archiveCache.invalidate()
            telemetry.record(
                TabArchiveTelemetry.Event.Restored(
                    ageMs = System.currentTimeMillis() - entry.archivedAt,
                ),
            )
            onArchiveChanged()
            if (openAfterRestore) {
                openToBrowser(entry.url)
            }
        }
    }

    companion object {
        private const val CLEAR_ALL_RETENTION_MS = 0L
    }
}
