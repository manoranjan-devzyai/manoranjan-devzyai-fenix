/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.migration

import android.util.Log

/**
 * The result of applying a single schema migration step.
 *
 * @property version The schema version the step was migrating to.
 * @property succeeded Whether the step completed without a database error.
 * @property durationMs Wall clock time the step took.
 * @property failureKind Simple name of the failure, or null when the step succeeded.
 */
data class MigrationStepOutcome(
    val version: ArchiveSchemaVersion,
    val succeeded: Boolean,
    val durationMs: Long,
    val failureKind: String? = null,
)

/**
 * Buffers migration step outcomes and hands them to a sink as one batch.
 *
 * Steps of a single upgrade may be driven from different threads, so the buffer
 * is both guarded and bounded: once full, the oldest outcome is dropped instead
 * of growing the buffer, because a torn upgrade is diagnosed from its last steps.
 */
class ArchiveMigrationTelemetry(
    private val maxBufferSize: Int = DEFAULT_MAX_BUFFER,
    private val sink: (List<MigrationStepOutcome>) -> Unit = { outcomes ->
        outcomes.forEach { Log.d(TAG, it.toString()) }
    },
) {

    private val buffer = ArrayDeque<MigrationStepOutcome>()
    private val lock = Any()

    init {
        require(maxBufferSize > 0) { "maxBufferSize must be positive" }
    }

    /** Records the outcome of one step, dropping the oldest once the buffer is full. */
    fun record(outcome: MigrationStepOutcome) {
        synchronized(lock) {
            while (buffer.size >= maxBufferSize) {
                buffer.removeFirst()
            }
            buffer.addLast(outcome)
        }
    }

    /** Hands every buffered outcome to the sink and empties the buffer. */
    fun flush() {
        val batch: List<MigrationStepOutcome>
        synchronized(lock) {
            if (buffer.isEmpty()) {
                return
            }
            batch = buffer.toList()
            buffer.clear()
        }
        sink(batch)
    }

    /** A copy of the outcomes recorded so far but not yet flushed. */
    fun snapshot(): List<MigrationStepOutcome> = synchronized(lock) { buffer.toList() }

    companion object {
        private const val TAG = "ArchiveMigration"
        private const val DEFAULT_MAX_BUFFER = 16
    }
}
