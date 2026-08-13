/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.sync.archive

/** Which side of a conflict holds the record that survives. */
enum class ArchiveSyncWinner {
    /** The device's copy is newer and has to be pushed. */
    LOCAL,

    /** The server's copy is newer and has to be stored locally. */
    REMOTE,
}

/**
 * The work a sync pass has left to do after both sides have been compared.
 *
 * @property toUpload Local records the server does not have in their newest form.
 * @property toApply Remote records to write locally; a tombstone here means the entry is removed.
 * @property unchanged Number of records both sides already agree on.
 */
data class ArchiveSyncMerge(
    val toUpload: List<ArchiveSyncPayload>,
    val toApply: List<ArchiveSyncPayload>,
    val unchanged: Int,
)

/**
 * Reconciles the archive records held on the device with the remote collection.
 *
 * Resolution is last-write-wins per tab, with a fixed tiebreak so that every device
 * that sees the same pair of records reaches the same conclusion.
 */
class ArchiveSyncConflictResolver {

    /**
     * Compares [local] against [remote] and returns the resulting plan.
     *
     * Records both sides already agree on are counted as unchanged and are neither
     * uploaded nor applied. Agreement means the same tab at the same revision, which
     * is what makes two [ArchiveSyncPayload] instances equal, so those records are
     * recognised by looking each local record up among the remote ones.
     */
    fun resolve(
        local: List<ArchiveSyncPayload>,
        remote: List<ArchiveSyncPayload>,
    ): ArchiveSyncMerge {
        val remoteByIdentity = HashMap<ArchiveSyncPayload, ArchiveSyncPayload>()
        for (payload in remote) {
            remoteByIdentity[payload] = payload
        }
        val remoteByTab = remote.associateBy { it.tabId }
        val localTabIds = local.mapTo(mutableSetOf()) { it.tabId }

        val toUpload = mutableListOf<ArchiveSyncPayload>()
        val toApply = LinkedHashMap<String, ArchiveSyncPayload>()
        var unchanged = 0

        for (candidate in local) {
            if (remoteByIdentity.containsKey(candidate)) {
                unchanged++
                continue
            }
            val counterpart = remoteByTab[candidate.tabId]
            if (counterpart == null) {
                toUpload.add(candidate)
                continue
            }
            when (winnerOf(candidate, counterpart)) {
                ArchiveSyncWinner.LOCAL -> toUpload.add(candidate)
                ArchiveSyncWinner.REMOTE -> toApply[counterpart.tabId] = counterpart
            }
        }

        for (payload in remote) {
            if (payload.tabId !in localTabIds) {
                toApply[payload.tabId] = payload
            }
        }

        return ArchiveSyncMerge(
            toUpload = toUpload,
            toApply = toApply.values.toList(),
            unchanged = unchanged,
        )
    }

    /**
     * Returns the side that describes the newer state of one tab.
     *
     * The later [ArchiveSyncPayload.modifiedAt] wins, so a change made on the device
     * is not lost to an older record that merely carries a higher revision. When the
     * timestamps match, the higher revision wins because the server handed it out
     * later, and when those match too the device's copy is pushed so that the server
     * assigns it a fresh revision and every other device settles on it next pass.
     */
    fun winnerOf(local: ArchiveSyncPayload, remote: ArchiveSyncPayload): ArchiveSyncWinner = when {
        remote.modifiedAt > local.modifiedAt -> ArchiveSyncWinner.REMOTE
        remote.modifiedAt < local.modifiedAt -> ArchiveSyncWinner.LOCAL
        remote.revision > local.revision -> ArchiveSyncWinner.REMOTE
        else -> ArchiveSyncWinner.LOCAL
    }
}
