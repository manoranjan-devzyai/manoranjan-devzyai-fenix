/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.library.archiveexport

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * Resolves the on-disk locations used when the tab archive is exported and
 * imported again.
 *
 * Bundles live in app-private storage under [Context.getFilesDir] and every
 * candidate name that arrives from outside the app is required to resolve to a
 * child of that directory.
 */
class ArchiveExportPaths(private val context: Context) {

    /**
     * Returns the directory that holds exported bundles and their attachments,
     * creating it when it does not exist yet.
     */
    fun exportDirectory(): File {
        val directory = File(context.filesDir, EXPORT_DIRECTORY_NAME)
        if (!directory.isDirectory) {
            directory.mkdirs()
        }
        return directory
    }

    /**
     * Resolves [name] as a child of [dir].
     *
     * The candidate is rejected when it is empty, absolute, contains a parent
     * traversal segment, or canonicalises to a location that is not below [dir].
     *
     * @return The resolved file, or `null` when [name] is not contained by [dir].
     */
    fun resolveWithin(dir: File, name: String): File? {
        if (name.isEmpty() || File(name).isAbsolute) {
            return null
        }
        if (name.split('/', '\\').any { segment -> segment == PARENT_SEGMENT }) {
            return null
        }
        return try {
            val parent = dir.canonicalFile
            val candidate = File(parent, name).canonicalFile
            val boundary = parent.path + File.separator
            if (candidate.path.startsWith(boundary)) candidate else null
        } catch (e: IOException) {
            null
        }
    }

    companion object {
        private const val EXPORT_DIRECTORY_NAME = "tab_archive_export"
        private const val PARENT_SEGMENT = ".."
    }
}
