/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.work

import androidx.work.Data
import org.mozilla.fenix.tabarchive.TabArchiveEngine
import org.mozilla.fenix.tabarchive.TabArchiveResult

/**
 * A read-back view of what a tab archive job reported as its output.
 *
 * @property archivedCount Number of tabs the pass moved into the archive.
 * @property skippedCount Number of tabs the pass considered and kept open.
 * @property prunedCount Number of archive entries dropped by the retention pass.
 * @property archivedTabIds Ids of archived tabs, truncated for large passes.
 * @property skippedTabIds Ids of kept tabs, truncated for large passes.
 */
data class ArchiveWorkSummary(
    val archivedCount: Int,
    val skippedCount: Int,
    val prunedCount: Int,
    val archivedTabIds: List<String>,
    val skippedTabIds: List<String>,
)

/**
 * Translates tab archive outcomes to and from the [Data] bundles WorkManager
 * carries as worker output.
 *
 * The counts are always exact, while the id lists are truncated so a pass over
 * a very large tab set cannot exceed the size limit WorkManager places on
 * worker output.
 */
object ArchiveWorkResultMapper {

    /**
     * Serialises the outcome of an archive pass run by
     * [TabArchiveEngine.runArchivePass] into worker output.
     */
    fun toData(result: TabArchiveResult): Data {
        val archivedIds = result.archived.take(MAX_REPORTED_IDS).map { it.tabId }
        val skippedIds = result.skipped.take(MAX_REPORTED_IDS)

        return Data.Builder()
            .putInt(KEY_ARCHIVED_COUNT, result.archived.size)
            .putInt(KEY_SKIPPED_COUNT, result.skipped.size)
            .putStringArray(KEY_ARCHIVED_IDS, archivedIds.toTypedArray())
            .putStringArray(KEY_SKIPPED_IDS, skippedIds.toTypedArray())
            .build()
    }

    /** Serialises the number of entries dropped by a retention pass. */
    fun toPrunedData(prunedCount: Int): Data = Data.Builder()
        .putInt(KEY_PRUNED_COUNT, prunedCount)
        .build()

    /**
     * Reads a summary back out of worker output. Keys written by an earlier
     * version of the worker, or absent because the pass did nothing, read back
     * as zero counts and empty id lists.
     */
    fun fromData(data: Data): ArchiveWorkSummary = ArchiveWorkSummary(
        archivedCount = data.getInt(KEY_ARCHIVED_COUNT, 0),
        skippedCount = data.getInt(KEY_SKIPPED_COUNT, 0),
        prunedCount = data.getInt(KEY_PRUNED_COUNT, 0),
        archivedTabIds = data.getStringArray(KEY_ARCHIVED_IDS)?.toList() ?: emptyList(),
        skippedTabIds = data.getStringArray(KEY_SKIPPED_IDS)?.toList() ?: emptyList(),
    )

    private const val KEY_ARCHIVED_COUNT = "archived_count"
    private const val KEY_SKIPPED_COUNT = "skipped_count"
    private const val KEY_PRUNED_COUNT = "pruned_count"
    private const val KEY_ARCHIVED_IDS = "archived_tab_ids"
    private const val KEY_SKIPPED_IDS = "skipped_tab_ids"
    private const val MAX_REPORTED_IDS = 50
}
