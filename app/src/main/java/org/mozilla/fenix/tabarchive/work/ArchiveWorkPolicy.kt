/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.work

import android.os.Build
import androidx.work.Constraints

/**
 * The scheduling policy shared by every tab archive background job.
 *
 * Archive maintenance is pure housekeeping that the user never waits on, so it
 * only runs while the device can spare the resources and it backs off
 * exponentially whenever the archive database is temporarily unavailable.
 */
object ArchiveWorkPolicy {

    /**
     * The constraints archive maintenance runs under: the battery must not be
     * low and storage must not be low, and on devices that support idle
     * scheduling the job also waits for the device to become idle.
     */
    fun maintenanceConstraints(): Constraints {
        val builder = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            builder.setRequiresDeviceIdle(true)
        }

        return builder.build()
    }

    /**
     * The delay in milliseconds to wait before retrying a job that has already
     * failed [attempt] times.
     *
     * The delay starts at 30 seconds for the first retry and doubles with every
     * further attempt, capped at five hours, which is the longest backoff
     * WorkManager honours. Attempt counts below one are treated as the first
     * attempt.
     */
    fun backoffDelayMs(attempt: Int): Long {
        val exponent = (attempt - 1).coerceIn(0, MAX_BACKOFF_EXPONENT)
        return (MIN_BACKOFF_DELAY_MS shl exponent).coerceAtMost(MAX_BACKOFF_DELAY_MS)
    }

    /**
     * Whether a job that has already run [attempt] times should be retried
     * rather than reported as permanently failed.
     */
    fun isRetryable(attempt: Int): Boolean = attempt < MAX_RUN_ATTEMPTS

    private const val MIN_BACKOFF_DELAY_MS = 30L * 1000
    private const val MAX_BACKOFF_DELAY_MS = 5L * 60 * 60 * 1000
    private const val MAX_BACKOFF_EXPONENT = 10
    private const val MAX_RUN_ATTEMPTS = 5
}
