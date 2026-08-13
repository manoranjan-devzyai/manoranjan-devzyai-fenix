/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.core.view.MenuProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch
import org.mozilla.fenix.BrowserDirection
import org.mozilla.fenix.HomeActivity
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.tabarchive.TabArchiveManager

/**
 * Screen listing the tabs that were archived after a period of inactivity.
 *
 * The list is driven entirely by [ArchiveListViewModel]; the fragment only
 * inflates the views, wires the interactor chain and forwards toolbar actions.
 */
class ArchiveListFragment : Fragment(), MenuProvider {

    private val viewModel: ArchiveListViewModel by viewModels()

    private var interactor: ArchiveListInteractor? = null
    private var emptyStateBinder: ArchiveEmptyStateBinder? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_archive_list, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().addMenuProvider(this, viewLifecycleOwner, Lifecycle.State.RESUMED)

        val controller = DefaultArchiveListController(
            archiveManager = TabArchiveManager.getInstance(requireContext()),
            archiveCache = viewModel.archiveCache,
            telemetry = viewModel.telemetry,
            scope = viewLifecycleOwner.lifecycleScope,
            openToBrowser = ::openToBrowser,
            onArchiveChanged = viewModel::refresh,
            onSearchQueryChanged = viewModel::setSearchQuery,
        )
        val listInteractor = ArchiveListInteractor(controller).also { interactor = it }
        val adapter = ArchiveListAdapter(listInteractor)

        view.findViewById<RecyclerView>(R.id.archive_list).apply {
            layoutManager = LinearLayoutManager(requireContext())
            this.adapter = adapter
        }

        emptyStateBinder = ArchiveEmptyStateBinder(
            emptyStateView = view.findViewById(R.id.archive_empty_view),
            viewLifecycleOwner = viewLifecycleOwner,
            entries = viewModel.entries,
        )

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.entries.collect { entries ->
                    adapter.submitList(entries)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.tab_archive_list_title))
    }

    override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.tab_archive_menu, menu)
    }

    override fun onMenuItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.tab_archive_clear_all -> {
                interactor?.onClearAllClicked()
                true
            }
            // Remaining entries belong to the library menu provider.
            else -> false
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        view?.findViewById<RecyclerView>(R.id.archive_list)?.adapter = null
        emptyStateBinder = null
        interactor = null
    }

    /** Opens a restored tab in the browser, leaving the archive screen. */
    private fun openToBrowser(url: String) {
        (activity as HomeActivity).openToBrowserAndLoad(
            searchTermOrURL = url,
            newTab = true,
            from = BrowserDirection.FromHome,
        )
    }
}
