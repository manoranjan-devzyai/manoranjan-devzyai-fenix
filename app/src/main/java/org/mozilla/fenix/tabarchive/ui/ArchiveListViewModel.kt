/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.fenix.tabarchive.TabArchiveCache
import org.mozilla.fenix.tabarchive.TabArchiveEntry
import org.mozilla.fenix.tabarchive.TabArchiveManager
import org.mozilla.fenix.tabarchive.TabArchiveStorage
import org.mozilla.fenix.tabarchive.TabArchiveTelemetry

/**
 * Holds the archived-tab list for [ArchiveListFragment].
 *
 * Entries are re-read periodically so an archiving pass running in the
 * background shows up without user interaction. Observation of the archive
 * stops once the view model is cleared.
 */
class ArchiveListViewModel(application: Application) : AndroidViewModel(application) {

    private val archiveManager = TabArchiveManager.getInstance(application)
    private val storage = TabArchiveStorage(application)

    /** Search-result cache, shared with the controller so both invalidate together. */
    val archiveCache = TabArchiveCache(application)

    /** Event buffer, shared with the controller and flushed when this screen goes away. */
    val telemetry = TabArchiveTelemetry()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val searchQuery = MutableStateFlow("")

    private val _entries = MutableStateFlow<List<TabArchiveEntry>>(emptyList())

    /** Archived entries matching the current query, most recently archived first. */
    val entries: StateFlow<List<TabArchiveEntry>> = _entries.asStateFlow()

    init {
        scope.launch {
            archiveManager.warmUp()
            while (true) {
                _entries.value = load(searchQuery.value)
                delay(REFRESH_INTERVAL_MS)
            }
        }
        scope.launch {
            searchQuery.debounce(SEARCH_DEBOUNCE_MS).collect { query ->
                _entries.value = load(query)
            }
        }
    }

    /** Narrows the list to entries whose title or url contains [query]. */
    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    /** Re-reads the archive immediately, e.g. after a restore or a clear-all. */
    fun refresh() {
        scope.launch {
            _entries.value = load(searchQuery.value)
        }
    }

    private suspend fun load(query: String): List<TabArchiveEntry> = withContext(Dispatchers.IO) {
        val stored = storage.getAll().filter { archiveManager.isArchived(it.tabId) }
        if (query.isBlank()) {
            stored
        } else {
            stored.filter { entry ->
                entry.title.contains(query, ignoreCase = true) ||
                    entry.url.contains(query, ignoreCase = true)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        telemetry.flush()
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 30_000L
        private const val SEARCH_DEBOUNCE_MS = 250L
    }
}
