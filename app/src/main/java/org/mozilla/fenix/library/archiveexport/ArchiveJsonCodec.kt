/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.library.archiveexport

import org.json.JSONException
import org.json.JSONObject
import org.mozilla.fenix.tabarchive.TabArchiveEntry

/**
 * Raised when a bundle or one of its records cannot be decoded.
 */
class ArchiveCodecException(message: String) : Exception(message)

/**
 * Translates between [TabArchiveEntry] values and the JSON bundle format used
 * by archive export and import.
 *
 * Decoding is total: any input that does not match the expected schema fails
 * with [ArchiveCodecException] instead of leaking a [JSONException] or
 * producing a partially populated entry.
 */
class ArchiveJsonCodec {

    /** Encodes a single archived tab as a bundle record. */
    fun encodeEntry(entry: TabArchiveEntry): JSONObject = JSONObject().apply {
        put(KEY_TAB_ID, entry.tabId)
        put(KEY_URL, entry.url)
        put(KEY_TITLE, entry.title)
        put(KEY_ARCHIVED_AT, entry.archivedAt)
        put(KEY_LAST_ACCESS, entry.lastAccess)
        put(KEY_VISIT_COUNT, entry.visitCount)
    }

    /**
     * Returns the bundle envelope up to and including the opening bracket of the
     * record array, for callers that stream records one at a time.
     */
    fun encodeBundleHeader(exportedAt: Long): String =
        "{" +
            JSONObject.quote(KEY_SCHEMA_VERSION) + ":" + SCHEMA_VERSION + "," +
            JSONObject.quote(KEY_EXPORTED_AT) + ":" + exportedAt + "," +
            JSONObject.quote(KEY_RECORDS) + ":["

    /** Returns the fragment that closes a streamed bundle after its last record. */
    fun encodeBundleFooter(): String = "]}"

    /**
     * Parses [raw] as a bundle and returns its records in bundle order.
     *
     * @throws ArchiveCodecException When [raw] is not a JSON object, carries a
     * missing or unsupported schema version, or holds a record array with a
     * non-object element.
     */
    fun decodeBundle(raw: String): List<JSONObject> {
        val root = try {
            JSONObject(raw)
        } catch (e: JSONException) {
            throw ArchiveCodecException("Bundle is not a JSON object")
        }
        val version = root.opt(KEY_SCHEMA_VERSION)
        if (version !is Number || version.toInt() != SCHEMA_VERSION) {
            throw ArchiveCodecException("Unsupported bundle schema version: $version")
        }
        val records = root.optJSONArray(KEY_RECORDS)
            ?: throw ArchiveCodecException("Bundle is missing its record array")
        return (0 until records.length()).map { index ->
            records.optJSONObject(index)
                ?: throw ArchiveCodecException("Record $index is not a JSON object")
        }
    }

    /**
     * Decodes a single bundle record.
     *
     * @throws ArchiveCodecException When a field is absent or has a type other
     * than the one the schema declares.
     */
    fun decodeEntry(record: JSONObject): TabArchiveEntry = TabArchiveEntry(
        tabId = requireString(record, KEY_TAB_ID),
        url = requireString(record, KEY_URL),
        title = requireString(record, KEY_TITLE),
        archivedAt = requireNumber(record, KEY_ARCHIVED_AT).toLong(),
        lastAccess = requireNumber(record, KEY_LAST_ACCESS).toLong(),
        visitCount = requireNumber(record, KEY_VISIT_COUNT).toInt(),
    )

    /**
     * Returns the name of the attachment a record refers to, or `null` when the
     * record carries no attachment.
     */
    fun decodeAttachmentName(record: JSONObject): String? {
        val value = record.opt(KEY_ATTACHMENT_NAME)
        return if (value is String && value.isNotEmpty()) value else null
    }

    private fun requireString(record: JSONObject, key: String): String {
        val value = record.opt(key)
        if (value !is String) {
            throw ArchiveCodecException("Expected a string for '$key'")
        }
        return value
    }

    private fun requireNumber(record: JSONObject, key: String): Number {
        val value = record.opt(key)
        if (value !is Number) {
            throw ArchiveCodecException("Expected a number for '$key'")
        }
        return value
    }

    companion object {
        private const val SCHEMA_VERSION = 1
        private const val KEY_SCHEMA_VERSION = "schemaVersion"
        private const val KEY_EXPORTED_AT = "exportedAt"
        private const val KEY_RECORDS = "records"
        private const val KEY_TAB_ID = "tabId"
        private const val KEY_URL = "url"
        private const val KEY_TITLE = "title"
        private const val KEY_ARCHIVED_AT = "archivedAt"
        private const val KEY_LAST_ACCESS = "lastAccess"
        private const val KEY_VISIT_COUNT = "visitCount"
        private const val KEY_ATTACHMENT_NAME = "attachmentName"
    }
}
