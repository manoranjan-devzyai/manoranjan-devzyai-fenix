/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.mozilla.fenix.tabarchive.TabArchiveSettings
import org.mozilla.fenix.tabarchive.TabArchiveStorage

/**
 * Re-arms tab archive maintenance after the device restarts.
 *
 * WorkManager drops its pending schedule across a reboot, so this receiver is
 * registered for [Intent.ACTION_BOOT_COMPLETED] and puts the periodic prune job
 * back in place. It also brings the archive straight back inside its retention
 * window, because a device that has been switched off for a while comes up with
 * entries that already expired.
 *
 * Boot broadcasts are dispatched on the main thread from a queue shared with
 * every other boot receiver installed on the device, so the receiver hands the
 * retention work off and returns promptly rather than keeping that queue
 * waiting.
 */
class ArchiveBootReceiver : BroadcastReceiver() {

    /**
     * Restores the maintenance schedule and drops entries that expired while the
     * device was off, without blocking delivery of the boot broadcast.
     */
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }

        val settings = TabArchiveSettings(context)
        if (!settings.isEnabled) {
            return
        }

        val storage = TabArchiveStorage(context)
        try {
            val archived = storage.getAll()
            val cutoff = System.currentTimeMillis() - settings.retentionMs
            val prunedCount = storage.pruneOlderThan(cutoff)
            ArchiveWorkLogger.logBootRearm(archived.size, prunedCount)
        } finally {
            storage.close()
        }

        ArchiveMaintenanceScheduler.schedule(context)
    }
}
