/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import org.mozilla.fenix.tabarchive.TabArchiveSettings
import java.util.concurrent.TimeUnit

/**
 * Owns the WorkManager schedule for tab archive maintenance.
 *
 * Maintenance is registered as unique periodic work so that repeated calls from
 * app startup, from the settings screen and from the boot receiver all converge
 * on a single job instead of stacking up. The cadence follows the retention
 * window the user configured: the archive is swept for expired entries about as
 * often as the window itself.
 */
object ArchiveMaintenanceScheduler {

    /**
     * Ensures archive maintenance is scheduled, keeping any job that is already
     * pending. Safe to call on every app start and after a device restart.
     */
    fun schedule(context: Context) {
        enqueue(context, ExistingPeriodicWorkPolicy.KEEP)
    }

    /**
     * Rebuilds the schedule so that a newly saved retention policy takes effect
     * immediately, discarding the job built from the previous policy.
     */
    fun reschedule(context: Context) {
        enqueue(context, ExistingPeriodicWorkPolicy.REPLACE)
    }

    /**
     * Cancels archive maintenance, for instance once the user turns the feature
     * off in settings.
     */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(MAINTENANCE_WORK_NAME)
    }

    /**
     * Builds the periodic prune request and enqueues it under [policy].
     *
     * The job repeats once per retention window and waits one full retention
     * window before its first run, so a window the user has just widened is
     * never swept early. Failed runs are retried with exponential backoff while
     * the device still satisfies the maintenance constraints.
     */
    private fun enqueue(context: Context, policy: ExistingPeriodicWorkPolicy) {
        val settings = TabArchiveSettings(context)
        if (!settings.isEnabled) {
            cancel(context)
            return
        }

        val maintenanceRequest = PeriodicWorkRequestBuilder<ArchivePruneWorker>(
            settings.retentionMs,
            TimeUnit.SECONDS,
        )
            .setInitialDelay(settings.retentionMs, TimeUnit.SECONDS)
            .setConstraints(ArchiveWorkPolicy.maintenanceConstraints())
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                ArchiveWorkPolicy.backoffDelayMs(attempt = 1),
                TimeUnit.MILLISECONDS,
            )
            .addTag(MAINTENANCE_WORK_TAG)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            MAINTENANCE_WORK_NAME,
            policy,
            maintenanceRequest,
        )
    }

    private const val MAINTENANCE_WORK_NAME = "org.mozilla.fenix.tabarchive.maintenance"
    private const val MAINTENANCE_WORK_TAG = "tab-archive-maintenance"
}
