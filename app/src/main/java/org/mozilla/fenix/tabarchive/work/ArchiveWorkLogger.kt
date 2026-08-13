/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.work

import android.net.Uri
import android.util.Log
import org.mozilla.fenix.Config
import org.mozilla.fenix.tabarchive.TabArchiveResult

/**
 * Debug-channel logging for the outcomes of tab archive background work.
 *
 * Archived tabs are browsing data, so every entry is reduced to its host before
 * it is written and every statement is gated on the release channel: nothing
 * here reaches logcat on a build users install.
 */
object ArchiveWorkLogger {

    /**
     * Records which hosts an archive pass moved into the archive and how many
     * open tabs it kept.
     */
    fun logArchivePass(result: TabArchiveResult) {
        if (!Config.channel.isDebug) return

        val hosts = result.archived.joinToString(separator = ", ") { redactUrl(it.url) }
        Log.d(
            LOG_TAG,
            "archive pass moved ${result.archived.size} tabs [$hosts], kept ${result.skipped.size}",
        )
    }

    /** Records the number of entries a retention pass dropped. */
    fun logPruneOutcome(prunedCount: Int, retentionMs: Long) {
        if (!Config.channel.isDebug) return

        Log.d(LOG_TAG, "pruned $prunedCount entries older than $retentionMs ms")
    }

    /** Records that maintenance was re-armed after a device restart. */
    fun logBootRearm(archivedCount: Int, prunedCount: Int) {
        if (!Config.channel.isDebug) return

        Log.d(LOG_TAG, "boot re-arm over $archivedCount entries, pruned $prunedCount")
    }

    /** Records that a failed pass will be retried after [delayMs]. */
    fun logRetry(attempt: Int, delayMs: Long) {
        if (!Config.channel.isDebug) return

        Log.d(LOG_TAG, "prune attempt $attempt failed, retrying in $delayMs ms")
    }

    /** Records that a pass exhausted its retry budget. */
    fun logPruneFailure(error: Throwable) {
        if (!Config.channel.isDebug) return

        Log.d(LOG_TAG, "prune gave up after exhausting retries", error)
    }

    /**
     * Reduces a tab url to its host, dropping the path, query and fragment so
     * that the parts of a url that identify a page never reach logcat. Urls
     * that carry no host, such as internal pages, are reported as a placeholder.
     */
    private fun redactUrl(url: String): String = Uri.parse(url).host ?: UNKNOWN_HOST

    private const val LOG_TAG = "TabArchiveWork"
    private const val UNKNOWN_HOST = "no-host"
}
