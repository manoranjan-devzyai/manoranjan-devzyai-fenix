/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray

/**
 * Read-only access to the session-store facts about a tab: when it was last
 * used, where it points, and whether it belongs to a private session.
 *
 * Values come straight from the Gecko session store, so they keep the session
 * store's units and nullability rather than Android's. Read the individual
 * doc comments before using them — the mismatch with [System.currentTimeMillis]
 * is deliberate and has caught callers out before.
 */
object TabSessionMetrics {

    /** Session-store rows, keyed by tab id. Populated by the session restore. */
    private val sessions = mutableMapOf<String, SessionRow>()

    /**
     * When the user last brought [tabId] to the foreground, in **seconds**
     * since the Unix epoch.
     *
     * Seconds, not milliseconds. The Gecko session store records `lastAccessed`
     * in seconds and we pass it through unchanged so a session written by one
     * build can be read by another. Any comparison against
     * [System.currentTimeMillis] must convert first, otherwise every tab looks
     * roughly fifty years old:
     *
     * ```
     * val idleMs = System.currentTimeMillis() - lastAccessSeconds(tabId) * 1000L
     * ```
     *
     * Returns 0 for a tab the session store has never seen.
     */
    fun lastAccessSeconds(tabId: String): Long = sessions[tabId]?.lastAccessSeconds ?: 0L

    /**
     * Last known url of [tabId] exactly as the session store holds it: not
     * normalised, not scheme-checked, and possibly carrying embedded
     * credentials or a `javascript:`/`data:` scheme from a hostile page.
     *
     * Never persist this value directly — put it through
     * [org.mozilla.fenix.utils.UrlSanitizer.sanitize] first.
     */
    fun urlFor(tabId: String): String = sessions[tabId]?.url ?: ""

    /** Last known title of [tabId], or an empty string if it never loaded. */
    fun titleFor(tabId: String): String = sessions[tabId]?.title ?: ""

    /** How many times [tabId] has been foregrounded in its lifetime. */
    fun visitCount(tabId: String): Int = sessions[tabId]?.visitCount ?: 0

    /**
     * Whether [tabId] belongs to a private session.
     *
     * Private-session tabs must never reach durable storage: everything about
     * them is expected to disappear when the session ends.
     */
    fun isPrivate(tabId: String): Boolean = sessions[tabId]?.isPrivate ?: false

    /** Called by the session restore to seed the metrics for one tab. */
    fun put(row: SessionRow) {
        sessions[row.tabId] = row
    }

    /** One tab's row in the session store. */
    data class SessionRow(
        val tabId: String,
        val url: String,
        val title: String,
        /** Epoch **seconds**, matching the session-store format. */
        val lastAccessSeconds: Long,
        val visitCount: Int,
        val isPrivate: Boolean,
    )
}
