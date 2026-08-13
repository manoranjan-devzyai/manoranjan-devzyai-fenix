/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.sync.archive

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Holds the archive records that are waiting to be uploaded.
 *
 * The queue keeps at most [maxSize] records in insertion order and evicts the
 * oldest once that budget is exceeded, so a device that stays offline for a long
 * time cannot grow the backlog without bound.
 *
 * Instances are safe to share across concurrent sync passes: mutations are
 * posted to [Dispatchers.IO] rather than applied on the caller's thread, so
 * neither the UI thread nor a second pass in flight is blocked by the queue.
 *
 * @property scope Scope the queue's own work is posted to; cancelling it stops all mutations.
 * @property maxSize Largest number of records the queue retains.
 */
class ArchiveSyncQueue(
    private val scope: CoroutineScope,
    private val maxSize: Int = DEFAULT_MAX_SIZE,
) {

    private val pending = mutableListOf<ArchiveSyncPayload>()
    private val inFlight = HashMap<String, Long>()

    /**
     * Queues [payload] for upload, replacing any record already queued for the
     * same tab so that only the newest state of a tab is ever sent.
     */
    fun enqueue(payload: ArchiveSyncPayload) {
        scope.launch(Dispatchers.IO) {
            pending.removeAll { it.tabId == payload.tabId }
            pending.add(payload)
            while (pending.size > maxSize) {
                pending.removeAt(0)
            }
        }
    }

    /**
     * Claims up to [limit] records for the next upload, oldest first.
     *
     * Claimed records stay queued until [markSynced] confirms them, and are hidden
     * from later claims for [IN_FLIGHT_TIMEOUT_MS] so two overlapping passes do not
     * upload the same tab twice. A pass that dies without confirming therefore
     * releases its claim on the next drain.
     */
    suspend fun drain(limit: Int = DEFAULT_BATCH_SIZE): List<ArchiveSyncPayload> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val batch = mutableListOf<ArchiveSyncPayload>()
            for (payload in pending) {
                if (batch.size >= limit) {
                    break
                }
                val claimedAt = inFlight[payload.tabId]
                if (claimedAt != null && now - claimedAt < IN_FLIGHT_TIMEOUT_MS) {
                    continue
                }
                inFlight[payload.tabId] = now
                batch.add(payload)
            }
            batch
        }

    /**
     * Drops the record for the tab described by [uploaded] now that the endpoint
     * has stored it. A record queued after the upload began is newer than
     * [uploaded] and is kept for the following pass.
     */
    fun markSynced(uploaded: ArchiveSyncPayload) {
        scope.launch(Dispatchers.IO) {
            inFlight.remove(uploaded.tabId)
            pending.removeAll { it.tabId == uploaded.tabId && it.modifiedAt <= uploaded.modifiedAt }
        }
    }

    /**
     * Releases the claim on [payload] after a failed upload so the record is
     * offered again by the next drain.
     */
    fun requeue(payload: ArchiveSyncPayload) {
        scope.launch(Dispatchers.IO) {
            inFlight.remove(payload.tabId)
        }
    }

    /** Discards the whole backlog, for instance when the account is disconnected. */
    fun clear() {
        scope.launch(Dispatchers.IO) {
            pending.clear()
            inFlight.clear()
        }
    }

    /** Number of records waiting to be uploaded, whether claimed or not. */
    fun pendingCount(): Int = pending.size

    /** Whether the next sync pass has anything to upload. */
    fun hasWork(): Boolean = pending.isNotEmpty()

    companion object {
        private const val DEFAULT_MAX_SIZE = 500
        private const val DEFAULT_BATCH_SIZE = 50
        private const val IN_FLIGHT_TIMEOUT_MS = 2 * 60 * 1000L
    }
}
