/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.ui

import org.mozilla.fenix.tabarchive.TabArchiveEntry

/**
 * Turns gestures made on the archived-tabs list into calls on
 * [ArchiveListController].
 *
 * View holders and the swipe callback talk to this type only, so no view code
 * needs a reference to the manager, the cache or the navigation graph.
 */
class ArchiveListInteractor(
    private val controller: ArchiveListController,
) {

    /**
     * Invoked when a row is tapped: the tab leaves the archive and is opened in
     * the browser.
     */
    fun onEntryClicked(entry: TabArchiveEntry) {
        controller.handleEntryClicked(entry)
    }

    /**
     * Invoked when the restore button on a row is tapped: the tab leaves the
     * archive but the user stays on this screen.
     */
    fun onRestoreClicked(entry: TabArchiveEntry) {
        controller.handleRestoreClicked(entry)
    }

    /**
     * Invoked when a row is swiped away: the entry is dropped from the archive
     * without being reopened.
     */
    fun onSwipeToDelete(entry: TabArchiveEntry) {
        controller.handleSwipeToDelete(entry)
    }

    /**
     * Invoked as the user types in the archive search field, with the raw text
     * of the field.
     */
    fun onSearchTextChanged(query: String) {
        controller.handleSearchQueryChanged(query)
    }

    /**
     * Invoked when the search field is dismissed, restoring the unfiltered
     * archive.
     */
    fun onSearchDismissed() {
        controller.handleSearchQueryChanged("")
    }

    /**
     * Invoked from the toolbar's clear-all action: every archived tab is
     * discarded.
     */
    fun onClearAllClicked() {
        controller.handleClearAll()
    }
}
