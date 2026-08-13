/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.library.archiveexport

/**
 * The reason an archive export or import could not be completed.
 */
enum class ArchiveExportFailureReason {
    /** The archive holds no entries, so there is nothing to write. */
    EmptyArchive,

    /** The export directory does not exist and could not be created. */
    TargetUnavailable,

    /** Reading or writing the bundle failed at the file system level. */
    IoError,

    /** The bundle was readable but did not match the expected schema. */
    MalformedBundle,
}

/**
 * The outcome of an archive export or import.
 */
sealed class ArchiveExportResult {

    /**
     * The bundle was processed to completion.
     *
     * @property entryCount Number of entries that were exported or imported.
     * @property skippedCount Number of records that were left out of the result.
     * @property targetPath Absolute path of the bundle or directory that was written.
     */
    data class Success(
        val entryCount: Int,
        val skippedCount: Int,
        val targetPath: String,
    ) : ArchiveExportResult()

    /**
     * The operation stopped before any usable result was produced.
     *
     * @property reason Why the operation stopped.
     */
    data class Failure(
        val reason: ArchiveExportFailureReason,
    ) : ArchiveExportResult()
}

/**
 * Renders this result as a single line for display in a snackbar.
 */
fun ArchiveExportResult.toSummaryLine(): String = when (this) {
    is ArchiveExportResult.Success ->
        "$entryCount entries written to $targetPath, $skippedCount skipped"
    is ArchiveExportResult.Failure -> when (reason) {
        ArchiveExportFailureReason.EmptyArchive -> "There are no archived tabs to export"
        ArchiveExportFailureReason.TargetUnavailable -> "The export folder is unavailable"
        ArchiveExportFailureReason.IoError -> "The archive bundle could not be read or written"
        ArchiveExportFailureReason.MalformedBundle -> "The archive bundle is not in a known format"
    }
}
