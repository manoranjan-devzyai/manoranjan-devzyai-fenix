/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.ui

import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.mozilla.fenix.R
import org.mozilla.fenix.tabarchive.TabArchiveEntry

/**
 * Shows the archive empty state — illustration plus explanatory copy — while
 * the archive holds no entries, and hides it as soon as one arrives.
 *
 * Collection is scoped to the view lifecycle and runs on the main dispatcher,
 * and the view references are released when the view is destroyed.
 */
class ArchiveEmptyStateBinder(
    emptyStateView: View,
    viewLifecycleOwner: LifecycleOwner,
    entries: StateFlow<List<TabArchiveEntry>>,
) : DefaultLifecycleObserver {

    private var container: View? = emptyStateView
    private var message: TextView? = emptyStateView.findViewById(R.id.archive_empty_message)
    private var illustration: ImageView? = emptyStateView.findViewById(R.id.archive_empty_illustration)

    init {
        viewLifecycleOwner.lifecycle.addObserver(this)
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                entries.collect { archived ->
                    render(isEmpty = archived.isEmpty())
                }
            }
        }
    }

    override fun onDestroy(owner: LifecycleOwner) {
        illustration = null
        message = null
        container = null
    }

    private fun render(isEmpty: Boolean) {
        container?.isVisible = isEmpty
        illustration?.setImageResource(R.drawable.ic_tab_archive_empty)
        message?.setText(R.string.tab_archive_empty_message)
    }
}
