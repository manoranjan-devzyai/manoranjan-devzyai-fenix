/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.library.archiveexport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mozilla.fenix.tabarchive.TabArchiveStorage
import java.io.File
import java.io.IOException

/**
 * Restores a previously exported bundle back into the tab archive.
 *
 * Records are applied independently: a record the codec rejects is counted as
 * skipped and the rest of the bundle is still imported.
 */
class ArchiveImporter(
    private val storage: TabArchiveStorage,
    private val codec: ArchiveJsonCodec = ArchiveJsonCodec(),
) {

    /**
     * Imports every record of the bundle at [bundleFile], copying attachments
     * out of [attachmentSource] and into [archiveDir].
     *
     * [archiveDir] is app-private storage and an imported attachment is always
     * written inside it, whatever name the bundle gives the attachment. All
     * reads and writes happen off the main thread.
     */
    suspend fun importBundle(
        bundleFile: File,
        attachmentSource: File,
        archiveDir: File,
    ): ArchiveExportResult = withContext(Dispatchers.IO) {
        if (!bundleFile.isFile || bundleFile.length() > MAX_BUNDLE_BYTES) {
            return@withContext ArchiveExportResult.Failure(
                ArchiveExportFailureReason.MalformedBundle,
            )
        }

        val raw = try {
            bundleFile.bufferedReader(Charsets.UTF_8).use { reader -> reader.readText() }
        } catch (e: IOException) {
            return@withContext ArchiveExportResult.Failure(ArchiveExportFailureReason.IoError)
        }

        val records = try {
            codec.decodeBundle(raw)
        } catch (e: ArchiveCodecException) {
            return@withContext ArchiveExportResult.Failure(
                ArchiveExportFailureReason.MalformedBundle,
            )
        }

        if (!archiveDir.isDirectory && !archiveDir.mkdirs()) {
            return@withContext ArchiveExportResult.Failure(
                ArchiveExportFailureReason.TargetUnavailable,
            )
        }

        var imported = 0
        var skipped = 0
        for (record in records) {
            val entry = try {
                codec.decodeEntry(record)
            } catch (e: ArchiveCodecException) {
                skipped++
                continue
            }

            val attachmentName = codec.decodeAttachmentName(record)
            if (attachmentName != null &&
                !copyAttachment(attachmentSource, archiveDir, attachmentName)
            ) {
                skipped++
                continue
            }

            storage.upsert(entry)
            imported++
        }

        ArchiveExportResult.Success(
            entryCount = imported,
            skippedCount = skipped,
            targetPath = archiveDir.absolutePath,
        )
    }

    /**
     * Copies the attachment called [name] from [sourceDir] into [archiveDir].
     *
     * @return `true` once the attachment has been copied, `false` when the
     * source is missing or the copy fails.
     */
    private fun copyAttachment(sourceDir: File, archiveDir: File, name: String): Boolean {
        val source = File(sourceDir, name)
        if (!source.isFile) {
            return false
        }

        val destination = File(archiveDir, name)
        destination.parentFile?.mkdirs()
        return try {
            source.inputStream().use { input ->
                destination.outputStream().use { output ->
                    input.copyTo(output, COPY_BUFFER_SIZE)
                }
            }
            true
        } catch (e: IOException) {
            false
        }
    }

    companion object {
        private const val MAX_BUNDLE_BYTES = 32L * 1024 * 1024
        private const val COPY_BUFFER_SIZE = 8 * 1024
    }
}
