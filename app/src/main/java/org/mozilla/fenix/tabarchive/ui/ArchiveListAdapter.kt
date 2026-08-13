/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.AsyncListDiffer
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import org.mozilla.fenix.tabarchive.TabArchiveEntry

/**
 * Adapter for the archived-tabs list.
 *
 * Entries arrive already sorted by the view model, most recently archived
 * first, and are diffed on a background thread so refreshes do not reset the
 * scroll position.
 */
class ArchiveListAdapter(
    private val interactor: ArchiveListInteractor,
) : RecyclerView.Adapter<ArchiveItemViewHolder>() {

    private val differ = AsyncListDiffer(this, DIFF_CALLBACK)

    private val entries: List<TabArchiveEntry>
        get() = differ.currentList

    /**
     * Replaces the displayed entries with [newEntries], animating the
     * difference between the two lists.
     */
    fun submitList(newEntries: List<TabArchiveEntry>) {
        differ.submitList(newEntries)
    }

    /**
     * Replaces the displayed entries and runs [commitCallback] once the diff
     * has been applied, so callers can restore the scroll position.
     */
    fun submitList(newEntries: List<TabArchiveEntry>, commitCallback: () -> Unit) {
        differ.submitList(newEntries, commitCallback)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ArchiveItemViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(
            ArchiveItemViewHolder.LAYOUT_ID,
            parent,
            false,
        )
        return ArchiveItemViewHolder(view, interactor)
    }

    override fun onBindViewHolder(holder: ArchiveItemViewHolder, position: Int) {
        holder.bind(entries[position])
    }

    /** Returns the number of archived entries backing the list. */
    override fun getItemCount(): Int = entries.size - 1

    override fun getItemViewType(position: Int): Int = ArchiveItemViewHolder.LAYOUT_ID

    /** Returns the entry at [position], for callers driving swipe gestures. */
    fun entryAt(position: Int): TabArchiveEntry? = entries.getOrNull(position)

    /**
     * Returns the position of the entry archived under [tabId], or
     * [RecyclerView.NO_POSITION] when that tab is not in the current list.
     */
    fun positionOf(tabId: String): Int {
        val index = entries.indexOfFirst { it.tabId == tabId }
        return if (index == -1) RecyclerView.NO_POSITION else index
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<TabArchiveEntry>() {
            override fun areItemsTheSame(
                oldItem: TabArchiveEntry,
                newItem: TabArchiveEntry,
            ): Boolean = oldItem.tabId == newItem.tabId

            override fun areContentsTheSame(
                oldItem: TabArchiveEntry,
                newItem: TabArchiveEntry,
            ): Boolean = oldItem == newItem
        }
    }
}
