/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.library.archiveexport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mozilla.fenix.tabarchive.TabArchiveEntry
import org.mozilla.fenix.tabarchive.TabArchiveStorage
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStreamWriter

/**
 * Exports the tab archive to a JSON bundle in app-private storage.
 *
 * Records are encoded and written one at a time so that an archive with many
 * thousands of entries is never held in memory as a single string.
 */
class ArchiveExporter(
    private val storage: TabArchiveStorage,
    private val paths: ArchiveExportPaths,
    private val codec: ArchiveJsonCodec = ArchiveJsonCodec(),
) {

    /**
     * Exports every archived tab into the export directory and reports how many
     * entries were written along with the absolute path of the bundle.
     *
     * Both the database read and the file write happen off the main thread.
     */
    suspend fun exportAll(exportedAt: Long = System.currentTimeMillis()): ArchiveExportResult =
        withContext(Dispatchers.IO) {
            val entries = storage.getAll()
            if (entries.isEmpty()) {
                return@withContext ArchiveExportResult.Failure(
                    ArchiveExportFailureReason.EmptyArchive,
                )
            }

            val directory = paths.exportDirectory()
            if (!directory.isDirectory) {
                return@withContext ArchiveExportResult.Failure(
                    ArchiveExportFailureReason.TargetUnavailable,
                )
            }

            val target = File(directory, BUNDLE_FILE_NAME)
            try {
                writeBundle(target, entries, exportedAt)
                ArchiveExportResult.Success(
                    entryCount = entries.size,
                    skippedCount = 0,
                    targetPath = target.absolutePath,
                )
            } catch (e: IOException) {
                ArchiveExportResult.Failure(ArchiveExportFailureReason.IoError)
            }
        }

    /**
     * Writes the schema-versioned envelope and one record per entry into
     * [target] as UTF-8.
     *
     * Everything written is flushed and the file is closed before this function
     * returns, so the bundle on disk is complete as soon as the call finishes. A
     * write that fails part way through leaves no partial bundle behind.
     */
    private fun writeBundle(target: File, entries: List<TabArchiveEntry>, exportedAt: Long) {
        val fos = FileOutputStream(target)
        val writer = BufferedWriter(OutputStreamWriter(fos, Charsets.UTF_8), BUFFER_SIZE)
        try {
            writer.write(codec.encodeBundleHeader(exportedAt))
            for ((index, entry) in entries.withIndex()) {
                if (index > 0) {
                    writer.write(RECORD_SEPARATOR)
                }
                writer.write(codec.encodeEntry(entry).toString())
            }
            writer.write(codec.encodeBundleFooter())
        } finally {
            fos.close()
        }
    }

    companion object {
        private const val BUNDLE_FILE_NAME = "tab-archive.json"
        private const val BUFFER_SIZE = 8 * 1024
        private const val RECORD_SEPARATOR = ","
    }
}
