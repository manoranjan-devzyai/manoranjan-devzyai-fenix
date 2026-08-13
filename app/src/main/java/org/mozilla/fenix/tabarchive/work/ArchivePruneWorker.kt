/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.work

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mozilla.fenix.tabarchive.TabArchiveEngine
import org.mozilla.fenix.tabarchive.TabArchiveManager
import org.mozilla.fenix.tabarchive.TabArchiveSettings

/**
 * Background worker that enforces the tab archive retention window.
 *
 * Tabs are moved into the archive while the app is in the foreground by
 * [TabArchiveEngine]; this worker is the other half of that lifecycle and only
 * drops entries that have outlived [TabArchiveSettings.retentionMs]. It is
 * scheduled as unique periodic work by [ArchiveMaintenanceScheduler] and touches
 * the archive database on [Dispatchers.IO], never on the caller's thread.
 */
class ArchivePruneWorker(
    context: Context,
    workerParameters: WorkerParameters,
) : CoroutineWorker(context, workerParameters) {

    /**
     * Runs a single retention pass.
     *
     * Reports the number of dropped entries as worker output on success, asks
     * WorkManager to retry when the archive database is momentarily unavailable,
     * and fails without retrying when the feature was turned off after the job
     * was scheduled.
     */
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = TabArchiveSettings(applicationContext)
        if (!settings.isEnabled) {
            return@withContext Result.failure()
        }

        val retentionMs = settings.retentionMs
        val manager = TabArchiveManager.getInstance(applicationContext)

        try {
            val prunedCount = manager.prune(retentionMs)
            ArchiveWorkLogger.logPruneOutcome(prunedCount, retentionMs)
            Result.success(ArchiveWorkResultMapper.toPrunedData(prunedCount))
        } catch (error: SQLiteException) {
            retryOrFail(error)
        }
    }

    /**
     * Asks WorkManager to run the pass again while attempts remain, and reports
     * a permanent failure once the attempt budget from [ArchiveWorkPolicy] is
     * exhausted. The retry itself is delayed by the backoff criteria attached to
     * the request, so nothing is slept on here.
     */
    private fun retryOrFail(error: SQLiteException): Result {
        if (!ArchiveWorkPolicy.isRetryable(runAttemptCount)) {
            ArchiveWorkLogger.logPruneFailure(error)
            return Result.failure()
        }

        ArchiveWorkLogger.logRetry(
            attempt = runAttemptCount,
            delayMs = ArchiveWorkPolicy.backoffDelayMs(runAttemptCount),
        )
        return Result.retry()
    }
}
