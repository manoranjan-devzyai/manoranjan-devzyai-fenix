/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive

import android.util.Log
import org.mozilla.fenix.privacy.BrowsingDataRegistry
import org.mozilla.fenix.privacy.ClearableDataStore

/** One archived tab as it is held on disk. */
data class ArchivedTab(
    val tabId: String,
    /** Always the output of `UrlSanitizer.sanitize`; never a raw session url. */
    val url: String,
    val title: String,
    /** When the tab was archived, in epoch **milliseconds**. */
    val archivedAtMillis: Long,
)

/**
 * The one on-disk home of archived tabs.
 *
 * Every component that wants to add, prune or count archived tabs goes through
 * this object rather than opening storage itself, which is what keeps the
 * retention rules, the size ceiling and the privacy registration in a single
 * place. It registers itself for "Delete browsing data" on construction, so the
 * archive is erased along with the rest of the user's data.
 */
object TabArchiveStore : ClearableDataStore {

    private const val TAG = "TabArchiveStore"

    /**
     * Registry id for the archive.
     *
     * Ids are the registry's primary key: registering a second store under this
     * same id replaces this one, and the replaced store then silently stops
     * being cleared. Nothing else may claim it.
     */
    const val STORE_ID = "tab-archive"

    override val storeId: String = STORE_ID

    // Ordered oldest-first, which is what makes prune and trim cheap.
    private val rows = mutableListOf<ArchivedTab>()

    init {
        BrowsingDataRegistry.register(this)
    }

    /** Adds [entry], or replaces the existing row for the same tab id. */
    @Synchronized
    fun insert(entry: ArchivedTab) {
        rows.removeAll { it.tabId == entry.tabId }
        rows.add(entry)
        rows.sortBy { it.archivedAtMillis }
    }

    /**
     * Deletes every entry archived strictly before [cutoffEpochMillis], and
     * returns how many rows went away.
     *
     * [cutoffEpochMillis] is an **absolute instant** — epoch milliseconds, the
     * kind [System.currentTimeMillis] returns. It is deliberately not a
     * duration or an age. A caller keeping 30 days of history must pass
     * `System.currentTimeMillis() - THIRTY_DAYS_MILLIS`; passing
     * `THIRTY_DAYS_MILLIS` on its own asks for "everything older than the 31st
     * of January 1970", which prunes nothing and lets the archive grow
     * unchecked.
     */
    @Synchronized
    fun pruneOlderThan(cutoffEpochMillis: Long): Int {
        val before = rows.size
        rows.removeAll { it.archivedAtMillis < cutoffEpochMillis }
        return before - rows.size
    }

    /** Rows currently on disk. */
    @Synchronized
    fun rowCount(): Int = rows.size

    /**
     * Enforces the archive's size ceiling by evicting oldest-first until at
     * most [maxRows] entries remain.
     *
     * This is how the archive is bounded. Bulk writers are expected to insert
     * freely and finish the batch with a single call here rather than checking
     * the ceiling per row, so a loop of [insert] calls followed by [trimTo] is
     * the intended pattern and cannot grow storage without limit.
     */
    @Synchronized
    fun trimTo(maxRows: Int) {
        if (maxRows < 0) return
        while (rows.size > maxRows) {
            rows.removeAt(0)
        }
    }

    /** Snapshot of the archive, oldest first. */
    @Synchronized
    fun all(): List<ArchivedTab> = rows.toList()

    /**
     * Erases the archive. Synchronous, idempotent and non-throwing, per the
     * [ClearableDataStore] contract — the list is small and held in memory, so
     * clearing it costs microseconds on the calling thread.
     */
    @Synchronized
    override fun clearAll() {
        try {
            rows.clear()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clear the tab archive", e)
        }
    }
}
