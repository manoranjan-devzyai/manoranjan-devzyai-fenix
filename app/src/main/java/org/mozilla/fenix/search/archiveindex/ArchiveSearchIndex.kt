/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.search.archiveindex

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * In-memory inverted index mapping a normalized token to the ids of the archived tabs
 * whose title or url contains that token.
 *
 * The index is written from background coroutines and read from the search coroutine,
 * so every piece of mutable state below is owned by this class and is only read or
 * written while its [Mutex] is held. That is why all accessors are suspending; the
 * private `*Locked` helpers assume the caller already holds the lock. The index never
 * calls out to another component while holding the lock.
 *
 * Memory is bounded in two ways:
 *  - at most [MAX_TOKENS_PER_ENTRY] distinct tokens are kept for one tab, in the order
 *    the tokenizer produced them, and
 *  - at most [MAX_TOTAL_POSTINGS] (token, tab id) pairs are kept in total. When an
 *    insertion pushes the index past that limit, whole entries are dropped in
 *    least-recently-indexed order until it fits again. The entry currently being
 *    indexed is never the one evicted, so the eviction loop always terminates.
 */
class ArchiveSearchIndex {

    private val mutex = Mutex()

    /** Token to the ids of the tabs carrying it. Guarded by [mutex]. */
    private val postings = HashMap<String, MutableSet<String>>()

    /**
     * Tab id to the tokens indexed for it, in least-recently-indexed order so eviction
     * can drop the oldest entry first. Guarded by [mutex].
     */
    private val entryTokens = LinkedHashMap<String, Set<String>>()

    /** Number of (token, tab id) pairs currently held in [postings]. Guarded by [mutex]. */
    private var postingCount = 0

    /**
     * Indexes [tokens] for [tabId], replacing anything previously indexed for that tab.
     * Duplicate and empty tokens are discarded and the entry becomes the most recently
     * indexed one for the purposes of eviction.
     */
    suspend fun add(tabId: String, tokens: List<String>) {
        mutex.withLock { addLocked(tabId, tokens) }
    }

    /** Drops every posting held for [tabId]. Does nothing when the tab is not indexed. */
    suspend fun remove(tabId: String) {
        mutex.withLock { removeLocked(tabId) }
    }

    /**
     * Returns a snapshot of the ids indexed under [token], or an empty set when the
     * token is unknown. [token] is expected to come from [ArchiveSearchTokenizer] so
     * that it is normalized the same way the indexed tokens were.
     */
    suspend fun lookup(token: String): Set<String> = mutex.withLock {
        postings[token]?.toSet().orEmpty()
    }

    /**
     * Replaces the entire index with [documents], a map of tab id to the tokens to index
     * for it. The swap happens under a single lock acquisition, so a concurrent [lookup]
     * observes either the whole previous index or the whole new one. Entries are indexed
     * in the iteration order of [documents] and the same eviction rule applies.
     */
    suspend fun replaceAll(documents: Map<String, List<String>>) {
        mutex.withLock {
            clearLocked()
            for ((tabId, tokens) in documents) {
                addLocked(tabId, tokens)
            }
        }
    }

    /** Empties the index. */
    suspend fun clear() {
        mutex.withLock { clearLocked() }
    }

    private fun addLocked(tabId: String, tokens: List<String>) {
        removeLocked(tabId)
        val accepted = tokens.asSequence()
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_TOKENS_PER_ENTRY)
            .toSet()
        if (accepted.isEmpty()) {
            return
        }
        entryTokens[tabId] = accepted
        for (token in accepted) {
            if (postings.getOrPut(token) { HashSet() }.add(tabId)) {
                postingCount++
            }
        }
        evictLocked(protectedTabId = tabId)
    }

    private fun removeLocked(tabId: String) {
        val tokens = entryTokens.remove(tabId) ?: return
        for (token in tokens) {
            val ids = postings[token] ?: continue
            if (ids.remove(tabId)) {
                postingCount--
            }
            if (ids.isEmpty()) {
                postings.remove(token)
            }
        }
    }

    private fun evictLocked(protectedTabId: String) {
        while (postingCount > MAX_TOTAL_POSTINGS) {
            val oldest = entryTokens.keys.firstOrNull() ?: return
            if (oldest == protectedTabId) {
                return
            }
            removeLocked(oldest)
        }
    }

    private fun clearLocked() {
        postings.clear()
        entryTokens.clear()
        postingCount = 0
    }

    companion object {
        private const val MAX_TOKENS_PER_ENTRY = 32
        private const val MAX_TOTAL_POSTINGS = 50_000
    }
}
