package de.justify87.ladiesexplorer.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.justify87.ladiesexplorer.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Gespeichert: Fenster, Sortierung, Statusprüfung und Entscheidungen auf Personen. */
class SavedViewModel(private val c: DiscoveryController) : ViewModel() {
    private var savedStatusControl: RequestControl? = null
    private var savedStatusAttemptId = 0L
    private val core = c.core
    private val home = c.home
    private val _discoverState = c.discoverFlow
    private val _searchUiState = c.searchFlow
    private val map get() = c.map
    private val swipeSession get() = c.swipeSession
    private val savedSearch get() = c.savedSearch
    private val hasProfileEditor get() = c.hasProfileEditor

    internal fun selectSavedKind(kind: SavedPersonKind) {
        if (_discoverState.value.savedKind == kind) return
        _discoverState.update { it.copy(savedKind = kind, savedPage = null, savedRecent = null) }
        c.refreshDiscovery()
    }

    internal fun selectSavedSort(sort: SavedPersonSort) {
        if (_discoverState.value.savedSort == sort) return
        _discoverState.update { it.copy(savedSort = sort, savedPage = null, savedRecent = null) }
        c.refreshDiscovery()
    }

    internal fun refreshRenderedSavedPeople() = c.refreshDiscovery()

    internal fun loadMoreSavedPeople(recent: Boolean) {
        val state = _discoverState.value
        val page = (if (recent) state.savedRecent else state.savedPage)
        if (page == null || !page.hasMore || state.savedLoadingMore || state.savedRecentLoadingMore ||
            !discoveryIdle(state, _searchUiState.value)) return
        val kind = state.savedKind
        val sort = state.savedSort
        val epoch = c.discoveryEpoch
        c.savedWindows.requestMore(kind, sort, recent, page.rows.size)
        val limits = c.savedWindows.limits(kind, sort)
        _discoverState.update {
            it.copy(savedLoadingMore = !recent, savedRecentLoadingMore = recent, savedError = null)
        }
        viewModelScope.launch {
            try {
                val next = core.savedPeopleWindow(kind, sort, limits)
                if (epoch == c.discoveryEpoch) {
                    _discoverState.update {
                        it.copy(savedPage = next.regular, savedRecent = next.recent,
                            savedLoadingMore = false, savedRecentLoadingMore = false)
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                if (epoch == c.discoveryEpoch) {
                    _discoverState.update {
                        it.copy(savedError = failure.message ?: "Weitere Profile konnten nicht geladen werden")
                    }
                }
            } finally {
                if (epoch == c.discoveryEpoch) _discoverState.update {
                    it.copy(savedLoadingMore = false, savedRecentLoadingMore = false)
                }
            }
        }
    }

    internal fun checkAllSavedStatus() {
        if (discoveryIdle(_discoverState.value, _searchUiState.value)) checkSavedStatus(null)
    }

    internal fun checkSingleSavedStatus(row: SavedPersonRow) {
        if (!discoveryIdle(_discoverState.value, _searchUiState.value)) return
        checkSavedStatus(row.card?.listingId ?: return)
    }

    fun cancelSavedStatus() {
        val control = savedStatusControl ?: return
        val progress = _discoverState.value.savedStatusProgress ?: return
        if (!progress.running || progress.cancelled) return
        control.cancel()
        _discoverState.update { state ->
            state.copy(savedStatusProgress = state.savedStatusProgress?.copy(cancelled = true))
        }
    }

    private fun checkSavedStatus(listingId: Long?) {
        val state = _discoverState.value
        if (state.busy || state.loading || _searchUiState.value.loading ||
            _searchUiState.value.actionBusy || savedStatusControl != null) return
        val control = RequestControl()
        savedStatusControl = control
        val attemptId = ++savedStatusAttemptId
        _discoverState.update { it.copy(savedStatusProgress = SavedStatusProgress(attemptId = attemptId)) }
        c.mutateDiscovery("Statusprüfung fehlgeschlagen", write = {
            try {
                val targets = if (listingId == null) core.savedStatusTargets() else listOf(listingId)
                runSavedStatusBatch(
                    targets = targets,
                    cancelled = { _discoverState.value.savedStatusProgress?.cancelled == true },
                    check = { core.checkSavedStatus(it, control) },
                    publish = { total, done, failed, lastError ->
                        _discoverState.update { current ->
                            current.copy(savedStatusProgress = current.savedStatusProgress?.copy(
                                total = total, done = done, failed = failed, lastError = lastError))
                        }
                    },
                )
            } catch (cancel: CancellationException) {
                // Coroutine cancellation bypasses writeAndProject's normal reconciliation.
                savedSearch.refreshProjection()
                throw cancel
            } finally {
                savedStatusControl = null
                _discoverState.update { current ->
                    current.copy(savedStatusProgress = current.savedStatusProgress?.copy(running = false))
                }
            }
        }, afterWrite = { map.refresh() }, recoverWriteFailure = { map.refresh() })
    }

    internal fun choosePreference(row: SavedPersonRow, preference: Preference) {
        if (!discoveryIdle(_discoverState.value, _searchUiState.value) || row.preference == preference) return
        c.mutateDiscovery("Entscheidung nicht gespeichert", write = {
            val listing = row.card?.listingId
            if (listing != null) core.setSwipePreference(listing, row.preference, preference)
            else core.setPersonPreference(row.personId, preference)
        })
    }

    internal fun toggleFavorite(row: SavedPersonRow) {
        if (!discoveryIdle(_discoverState.value, _searchUiState.value)) return
        c.mutateDiscovery("Favorit konnte nicht geändert werden", write = {
            val listing = row.card?.listingId
            if (listing != null) core.setListingFavorite(listing, !row.favorite)
            else core.setPersonFavorite(row.personId, !row.favorite)
        }, afterWrite = { map.refresh() }, recoverWriteFailure = { map.refresh() })
    }

    override fun onCleared() {
        savedStatusControl?.cancel()
        super.onCleared()
    }
}
