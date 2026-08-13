/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.search.archiveindex

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.mozilla.fenix.tabarchive.TabArchiveCache
import org.mozilla.fenix.tabarchive.TabArchiveEntry

/**
 * Keeps [ArchiveSearchIndex] in step with the archived tabs.
 *
 * Writes are serialized at two levels. This class holds a [Mutex] that orders whole
 * operations against each other, so an incremental update can neither interleave with a
 * rebuild nor be overwritten by one, and the index applies its own lock to each call it
 * receives. The two locks are always taken in that order, writer first and index second,
 * and the index never calls back into this class, so they cannot deadlock.
 *
 * Tokenizing an entire archive is CPU work, so every operation runs on [dispatcher],
 * [Dispatchers.Default] unless a caller overrides it for a test, and never on the main
 * thread. [TabArchiveCache] holds result sets produced from the previous contents of the
 * index, so it is invalidated after each mutation, inside the same serialized section.
 *
 * @property index The index this writer owns the writes to.
 * @property cache Cached search results invalidated whenever the index changes.
 * @property tokenizer Produces the tokens indexed for an entry.
 * @property dispatcher Dispatcher every operation runs on.
 */
class ArchiveSearchIndexWriter(
    private val index: ArchiveSearchIndex,
    private val cache: TabArchiveCache,
    private val tokenizer: ArchiveSearchTokenizer = ArchiveSearchTokenizer(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {

    private val writeMutex = Mutex()

    /**
     * Replaces the contents of the index with the tokens of [entries]. The tokens for
     * every entry are computed first and then handed to the index in one atomic swap, so
     * a search running concurrently sees either the previous index or the new one, never
     * a partially rebuilt one.
     */
    suspend fun rebuild(entries: List<TabArchiveEntry>) {
        withContext(dispatcher) {
            writeMutex.withLock {
                val documents = LinkedHashMap<String, List<String>>(entries.size)
                for (entry in entries) {
                    documents[entry.tabId] = tokensFor(entry)
                }
                index.replaceAll(documents)
                cache.invalidate()
            }
        }
    }

    /**
     * Indexes a tab that has just been archived, replacing anything held for the same tab
     * id so that re-archiving a tab cannot leave stale tokens behind.
     */
    suspend fun onArchived(entry: TabArchiveEntry) {
        withContext(dispatcher) {
            writeMutex.withLock {
                index.add(entry.tabId, tokensFor(entry))
                cache.invalidate()
            }
        }
    }

    /** Drops the tokens of a tab that has left the archive, for instance by being restored. */
    suspend fun onRestored(tabId: String) {
        withContext(dispatcher) {
            writeMutex.withLock {
                index.remove(tabId)
                cache.invalidate()
            }
        }
    }

    /**
     * Tokens indexed for [entry]: those of its title followed by those of its url. The
     * index collapses duplicates and applies its own per-entry cap.
     */
    private fun tokensFor(entry: TabArchiveEntry): List<String> =
        tokenizer.tokenize(entry.title) + tokenizer.tokenizeUrl(entry.url)
}
