/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.ui

import android.net.Uri
import android.text.format.DateUtils
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import org.mozilla.fenix.R
import org.mozilla.fenix.tabarchive.TabArchiveEntry

/**
 * Renders a single archived tab: its title, the host it was loaded from, how
 * long ago it was archived, and a button that restores it into the session.
 */
class ArchiveItemViewHolder(
    view: View,
    private val interactor: ArchiveListInteractor,
) : RecyclerView.ViewHolder(view) {

    private val titleView: TextView = view.findViewById(R.id.archive_item_title)
    private val hostView: TextView = view.findViewById(R.id.archive_item_host)
    private val archivedAtView: TextView = view.findViewById(R.id.archive_item_archived_at)
    private val restoreButton: ImageButton = view.findViewById(R.id.archive_item_restore)

    private var entry: TabArchiveEntry? = null

    init {
        itemView.setOnClickListener {
            entry?.let(interactor::onEntryClicked)
        }
        restoreButton.apply {
            contentDescription = view.context.getString(R.string.tab_archive_restore_item)
            setOnClickListener {
                entry?.let(interactor::onRestoreClicked)
            }
        }
    }

    /**
     * Binds [item] to this view, falling back to the url when the archived tab
     * never reported a title.
     */
    fun bind(item: TabArchiveEntry) {
        entry = item

        titleView.text = item.title.ifEmpty { item.url }
        hostView.text = hostOf(item.url)
        archivedAtView.text = DateUtils.getRelativeTimeSpanString(
            item.archivedAt,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
        )
    }

    /** Returns the host of [url], or the whole url when it has no authority. */
    private fun hostOf(url: String): String =
        Uri.parse(url).host?.removePrefix(WWW_PREFIX) ?: url

    companion object {
        /** Layout inflated for every row, also used as the adapter view type. */
        val LAYOUT_ID = R.layout.tab_archive_list_item

        private const val WWW_PREFIX = "www."
    }
}
