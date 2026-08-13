/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.migration

/**
 * The on-disk schema version of the tab archive database.
 *
 * Versions are dense and monotonically increasing: every shipped schema owns
 * exactly one number, and a higher number always describes a newer shape of
 * `archived_tabs`.
 *
 * @property value The raw version held in the SQLite `user_version` header.
 */
@JvmInline
value class ArchiveSchemaVersion(val value: Int) : Comparable<ArchiveSchemaVersion> {

    /** Orders versions by their raw number. */
    override fun compareTo(other: ArchiveSchemaVersion): Int = value.compareTo(other.value)

    /** The version immediately after this one. */
    fun next(): ArchiveSchemaVersion = ArchiveSchemaVersion(value + 1)

    /** Whether a database at this version still needs work to reach [other]. */
    fun isBehind(other: ArchiveSchemaVersion): Boolean = this < other

    /** A short human readable description of this schema, used in migration logs. */
    fun label(): String = LABELS[value] ?: UNKNOWN_LABEL

    companion object {
        /** The initial schema shipped with [org.mozilla.fenix.tabarchive.TabArchiveStorage]. */
        val V1 = ArchiveSchemaVersion(1)

        /** Adds the `host` and `sync_state` columns to `archived_tabs`. */
        val V2 = ArchiveSchemaVersion(2)

        /** The schema this build expects to read and write. */
        val CURRENT = V2

        /** Every schema this build understands, oldest first. */
        val KNOWN = listOf(V1, V2)

        /** The known version matching a raw stored number, or null if unrecognised. */
        fun fromStored(value: Int): ArchiveSchemaVersion? = KNOWN.firstOrNull { it.value == value }

        private val LABELS = mapOf(
            V1.value to "v1 (archived tabs)",
            V2.value to "v2 (host and sync state)",
        )
        private const val UNKNOWN_LABEL = "unknown schema"
    }
}
