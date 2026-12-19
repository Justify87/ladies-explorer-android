package de.justify87.ladiesexplorer.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.justify87.ladiesexplorer.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Suche: Entwurf, letzte Suche, Quellsuche und Verfügbarkeitsprüfung. */
class SearchViewModel(private val c: DiscoveryController) : ViewModel() {
    private var draftEdited = false
    private var loadingSavedSearch = false
    private var searchRun: Job? = null
    private var searchControl: RequestControl? = null
    private var searchTicket = 0L
    private var filterJob: Job? = null
    val searchUiState: StateFlow<SearchUiState> = c.searchFlow
    internal val savedSearch get() = c.savedSearch
    private val core = c.core
    private val home = c.home
    private val _discoverState = c.discoverFlow
    private val _searchUiState = c.searchFlow
    private val map get() = c.map
    private val swipeSession get() = c.swipeSession
    private val hasProfileEditor get() = c.hasProfileEditor

    init {
        c.onSourceSearchFinished = { refreshAfterSourceSearch() }
        c.cancelSearchWork = { invalidateActiveSearch() }
        viewModelScope.launch {
            loadLastSearchDraft(_searchUiState, core::loadLastSearch) {
                !draftEdited && searchRun == null && _searchUiState.value.response == null
            }
        }
        refreshSearchDefinitions()
    }

    private fun invalidateActiveSearch() {
        val run = searchRun ?: return
        if (run.isCancelled) return
        searchControl?.cancel()
        run.cancel()
    }

    private fun searchAccepted(): Boolean = searchRun?.isCancelled == false

    internal fun cancelActiveSearch() {
        val search = _searchUiState.value
        if (searchRun == null || !search.isSearching || search.searchCancelling) return
        invalidateActiveSearch()
        _searchUiState.update { it.copy(searchCancelling = true) }
    }

    internal fun editSearchDraft(change: (SearchDraft) -> SearchDraft) {
        val current = _searchUiState.value
        if (!searchEditable(current, savedSearch.state.value)) return
        val draft = SearchDraft.from(current)
        val next = change(draft)
        if (draft == next) return
        draftEdited = true
        _searchUiState.update { it.applyDraftChange(next.applyTo(it)) }
    }

    /** Check swipe admission against live state, not the last Compose frame. */
    internal fun runSwipeAvailability(runId: Long?, mode: AvailabilityMode) {
        val search = _searchUiState.value
        val discovery = _discoverState.value
        if (hasProfileEditor || !c.swipeVisible || search.profileOpen ||
            discovery.busy || discovery.loading || search.isSearching ||
            discovery.activeRunId != runId || search.response?.searchRunId != runId) return
        runAvailability(mode)
    }

    internal fun runDiscoveryAvailability(mode: AvailabilityMode) {
        val search = _searchUiState.value
        if (hasProfileEditor || !search.lastSearchReady ||
            !discoveryIdle(_discoverState.value, search) || search.isSearching) return
        runAvailability(mode)
    }

    private fun runAvailability(mode: AvailabilityMode) {
        val state = _searchUiState.value
        val active = state.response
        val draft = SearchDraft.from(state)
        val query = (active?.query ?: draft.request()).withAvailabilityMode(mode)
        startSearch(query, active?.local ?: draft.local)
    }

    internal fun submitSearch(draft: SearchDraft) {
        if (draft.city.isBlank()) return
        startSearch(draft.request(), draft.local)
    }

    internal fun runSavedSearch(info: SavedSearchInfo) {
        if (!info.definitionSupported || loadingSavedSearch || hasProfileEditor || searchRun != null ||
            !_searchUiState.value.lastSearchReady || _searchUiState.value.isSearching ||
            savedSearch.state.value.busy || home.state.value.loading || _discoverState.value.busy) return
        loadingSavedSearch = true
        draftEdited = true
        viewModelScope.launch {
            try {
                val definition = core.loadSavedSearch(info.searchId)
                val draft = SearchDraft.from(definition.query, definition.local)
                if (draft.city.isBlank() || hasProfileEditor || searchRun != null ||
                    !_searchUiState.value.lastSearchReady || _searchUiState.value.isSearching ||
                    savedSearch.state.value.busy || home.state.value.loading || _discoverState.value.busy) return@launch
                _searchUiState.update { it.applyDraftChange(draft.applyTo(it)) }
                startSearch(draft.request(), draft.local, savedSearchId = info.searchId)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                _searchUiState.update { it.copy(error = failure.message ?: "Gespeicherte Suche konnte nicht geladen werden") }
            } finally {
                loadingSavedSearch = false
            }
        }
    }

    fun refreshSearchDefinitions() {
        savedSearch.refresh()
        refreshFilterCatalog()
    }

    // Searches may persist before delivery fails or is revoked; reconcile local state after drain.
    private fun refreshAfterSourceSearch(
        invalidateProfileWindow: Boolean = true,
        background: Boolean = false,
    ) {
        if (invalidateProfileWindow && c.swipeVisible) c.invalidateSwipeProfilesLocally()
        c.refreshDiscoveryAfter(null, background = background)
        home.refresh()
        refreshFilterCatalog()
    }

    private fun refreshFilterCatalog() {
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            refreshSearchFilters(_searchUiState, { isActive }, core::sourceFilterCatalog)
        }
    }

    private fun startSearch(
        request: SearchRequest,
        local: LocalVisibility,
        savedSearchId: String? = null,
    ) {
        if (hasProfileEditor || searchRun != null || !_searchUiState.value.lastSearchReady ||
            _searchUiState.value.isSearching || savedSearch.state.value.busy ||
            home.state.value.loading || _discoverState.value.busy) return
        draftEdited = true
        c.invalidateSwipeActions(invalidateProfiles = true)
        val control = RequestControl()
        val ticket = ++searchTicket
        searchControl = control
        c.invalidateProfileRequest()
        _searchUiState.update { it.beginRun(ticket) }
        val run = viewModelScope.launch(start = CoroutineStart.LAZY) {
            var acceptedRun = false
            var firstPresented = false
            suspend fun resetWithFirstPage(step: SearchPageStep, openDiscovery: Boolean) {
                val visibility = _discoverState.value.visibility
                val cards = core.activeSearchCards(step.response.searchRunId, step.response.local, visibility)
                if (openDiscovery && !searchAccepted()) {
                    throw CancellationException("Search cancelled before presenting page 1")
                }
                if (_discoverState.value.busy || _searchUiState.value.activeProjectionPending ||
                    visibility != _discoverState.value.visibility) {
                    swipeSession.reset()
                    _discoverState.update {
                        it.copy(cards = emptyList(), localCards = emptyList(),
                            canUndoSwipe = false, gridUndo = null, swipeRestore = null,
                            swipePresentationRevision = it.swipePresentationRevision + 1,
                            nextCursor = null, activeRunId = step.response.searchRunId,
                            loadingMore = false, savedLoadingMore = false,
                            savedRecentLoadingMore = false, error = null)
                    }
                    _searchUiState.update {
                        it.acceptPageStep(step, cards = null, openDiscovery = openDiscovery)
                            .copy(activeCards = emptyList(), activeProjectionPending = true, activeProjectionError = null)
                    }
                    firstPresented = true
                    acceptedRun = true
                    c.refreshDiscovery()
                    return
                }
                swipeSession.reset()
                c.discoveryEpoch++
                _discoverState.update {
                    it.copy(cards = swipeSession.queue(cards, it.visibility), localCards = emptyList(),
                        canUndoSwipe = false, gridUndo = null, swipeRestore = null,
                        swipePresentationRevision = it.swipePresentationRevision + 1,
                        nextCursor = null, activeRunId = step.response.searchRunId,
                        loading = false, loadingMore = false,
                        savedLoadingMore = false, savedRecentLoadingMore = false, error = null)
                }
                _searchUiState.update { it.acceptPageStep(step, cards, openDiscovery = openDiscovery) }
                firstPresented = true
                acceptedRun = true
                map.refresh()
            }
            suspend fun appendPageCards(step: SearchPageStep) {
                if (_discoverState.value.busy || _searchUiState.value.activeProjectionPending) {
                    _searchUiState.update { it.acceptPageStep(step, cards = null) }
                    c.refreshDiscoveryAfter(null, background = !_searchUiState.value.activeProjectionPending)
                    return
                }
                val visibility = _discoverState.value.visibility
                val cards = core.activeSearchCards(step.response.searchRunId, step.response.local, visibility)
                if (_discoverState.value.busy || _searchUiState.value.activeProjectionPending ||
                    visibility != _discoverState.value.visibility) {
                    _searchUiState.update { it.acceptPageStep(step, cards = null) }
                    c.refreshDiscoveryAfter(null, background = !_searchUiState.value.activeProjectionPending)
                    return
                }
                // Keep swipeSession state intact so the active card and order stay stable.
                _discoverState.update { it.copy(cards = swipeSession.queue(cards, it.visibility)) }
                _searchUiState.update { it.acceptPageStep(step, cards) }
                map.refresh()
            }
            try {
                val session = core.startSearchSession(request, local, control, savedSearchId)
                runPagedSearch(
                    session = session,
                    accepted = ::searchAccepted,
                    onFirstPage = { step ->
                        resetWithFirstPage(step, openDiscovery = true)
                        withContext(NonCancellable) {
                            persistLastSearch(step.response.query, step.response.local, core::saveLastSearch)
                        }
                    },
                    onNextPage = { step -> appendPageCards(step) },
                    onPartial = { step ->
                        if (!firstPresented) resetWithFirstPage(step, openDiscovery = false)
                        else appendPageCards(step)
                        acceptedRun = true
                    },
                    onFirstPageError = { failure ->
                        if (searchAccepted()) {
                            _searchUiState.update {
                                it.endRun(failure.message ?: "Online-Suche fehlgeschlagen")
                            }
                        }
                    },
                    onPageError = { failure ->
                        _searchUiState.update {
                            it.copy(loading = false, loadingPages = false, searchCancelling = false,
                                error = failure.message ?: "Weitere Seiten konnten nicht geladen werden")
                        }
                    },
                )
            } catch (cancellation: CancellationException) {
                if (!firstPresented && searchAccepted()) _searchUiState.update { it.endRun() }
                throw cancellation
            } catch (failure: Exception) {
                if (searchAccepted()) {
                    _searchUiState.update {
                        it.endRun(failure.message ?: "Online-Suche fehlgeschlagen")
                    }
                }
            } finally {
                // Free the slot only after the native call has returned, then reconcile.
                searchRun = null
                searchControl = null
                _searchUiState.update { it.copy(loading = false, loadingPages = false, searchCancelling = false) }
                savedSearch.refresh()
                // Keep the already-shown cards smooth when reconciling a committed run.
                refreshAfterSourceSearch(invalidateProfileWindow = !acceptedRun, background = acceptedRun)
            }
        }
        searchRun = run
        run.start()
    }

    override fun onCleared() {
        invalidateActiveSearch()
        super.onCleared()
    }
}
