/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.sync.archive

import org.json.JSONObject
import org.mozilla.fenix.tabarchive.TabArchiveEntry

/**
 * One archived tab as it travels over the archive sync protocol.
 *
 * A record is identified by the tab it describes together with the revision the
 * server assigned to it, so two payloads carrying the same [tabId] and [revision]
 * are interchangeable and may be used as equivalent keys while a local batch is
 * reconciled against the remote collection.
 *
 * @property tabId The session id of the archived tab.
 * @property url The last known url of the tab.
 * @property title The last known title of the tab.
 * @property revision Revision assigned by the sync server, or 0 for a record that was never uploaded.
 * @property modifiedAt Epoch millis at which this record last changed, locally or remotely.
 * @property visitCount Number of times the tab was foregrounded before it was archived.
 * @property deleted Whether this record is a tombstone for an entry the user removed.
 */
class ArchiveSyncPayload(
    val tabId: String,
    val url: String,
    val title: String,
    val revision: Long,
    val modifiedAt: Long,
    val visitCount: Int,
    val deleted: Boolean = false,
) {

    /** Serialises this record into the wire format accepted by the sync endpoint. */
    fun toJson(): JSONObject = JSONObject().apply {
        put(KEY_TAB_ID, tabId)
        put(KEY_URL, url)
        put(KEY_TITLE, title)
        put(KEY_REVISION, revision)
        put(KEY_MODIFIED_AT, modifiedAt)
        put(KEY_VISIT_COUNT, visitCount)
        put(KEY_DELETED, deleted)
    }

    /** Returns this record stamped with the [acknowledged] revision the server assigned. */
    fun withRevision(acknowledged: Long): ArchiveSyncPayload = ArchiveSyncPayload(
        tabId = tabId,
        url = url,
        title = title,
        revision = acknowledged,
        modifiedAt = modifiedAt,
        visitCount = visitCount,
        deleted = deleted,
    )

    /** Two records are the same record when they describe one tab at one revision. */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ArchiveSyncPayload) return false
        return tabId == other.tabId && revision == other.revision
    }

    override fun toString(): String = "ArchiveSyncPayload(tabId=$tabId, revision=$revision)"

    companion object {
        /** Builds a never-uploaded record for a freshly archived [entry]. */
        fun fromEntry(entry: TabArchiveEntry): ArchiveSyncPayload = ArchiveSyncPayload(
            tabId = entry.tabId,
            url = entry.url,
            title = entry.title,
            revision = REVISION_UNSYNCED,
            modifiedAt = entry.archivedAt,
            visitCount = entry.visitCount,
        )

        /** Parses one record from the collection returned by the sync endpoint. */
        fun fromJson(json: JSONObject): ArchiveSyncPayload = ArchiveSyncPayload(
            tabId = json.getString(KEY_TAB_ID),
            url = json.getString(KEY_URL),
            title = json.optString(KEY_TITLE, ""),
            revision = json.optLong(KEY_REVISION, REVISION_UNSYNCED),
            modifiedAt = json.optLong(KEY_MODIFIED_AT, 0L),
            visitCount = json.optInt(KEY_VISIT_COUNT, 0),
            deleted = json.optBoolean(KEY_DELETED, false),
        )

        /** Revision carried by records that the server has not acknowledged yet. */
        const val REVISION_UNSYNCED = 0L

        private const val KEY_TAB_ID = "tab_id"
        private const val KEY_URL = "url"
        private const val KEY_TITLE = "title"
        private const val KEY_REVISION = "revision"
        private const val KEY_MODIFIED_AT = "modified_at"
        private const val KEY_VISIT_COUNT = "visit_count"
        private const val KEY_DELETED = "deleted"
    }
}
