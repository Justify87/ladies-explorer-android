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

/** Suche: Entwurf, Vorschau, Standard, Quellsuche und Verfügbarkeitsprüfung. */
class SearchViewModel(private val c: DiscoveryController) : ViewModel() {
    private var defaultSearchDraft = SearchDraft()
    private var searchRun: Job? = null
    private var searchControl: RequestControl? = null
    private var searchTicket = 0L
    private var previewControl: RequestControl? = null
    private var previewJob: Job? = null
    private var filterJob: Job? = null
    private val previewOwner = SearchPreviewOwner()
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
        c.cancelSearchWork = { clearPreview(); invalidateActiveSearch() }
        viewModelScope.launch {
            try {
                core.loadDefaultSearch()?.let { definition ->
                    defaultSearchDraft = SearchDraft.from(definition.query, definition.local)
                    _searchUiState.update { defaultSearchDraft.applyTo(it) }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                _searchUiState.update {
                    it.copy(defaultStatus = "Suchstandard konnte nicht geladen werden: ${failure.message.orEmpty()}")
                }
            } finally {
                _searchUiState.update { it.copy(defaultReady = true) }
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
        if (searchRun == null || !search.loading || search.searchCancelling) return
        invalidateActiveSearch()
        _searchUiState.update { it.copy(searchCancelling = true) }
    }

    private fun cancelPreview() {
        previewControl?.cancel()
        previewControl = null
        previewJob?.cancel()
        previewJob = null
        _searchUiState.update { it.copy(previewLoading = false) }
    }

    internal fun beginPreview(lease: SearchPreviewLease) {
        if (searchPreviewTarget(_searchUiState.value, savedSearch.state.value) != lease.target) return
        previewOwner.replace(lease)
        schedulePreview()
    }

    internal fun endPreview(lease: SearchPreviewLease) {
        if (previewOwner.release(lease)) clearPreview()
    }

    internal fun clearPreview() {
        previewOwner.clear()
        cancelPreview()
        _searchUiState.update { it.copy(preview = null, previewError = null, previewTarget = null,
            previewEditorSession = null) }
    }

    private fun schedulePreview() {
        cancelPreview()
        val lease = previewOwner.current
        val target = lease?.target?.takeIf { it == searchPreviewTarget(_searchUiState.value, savedSearch.state.value) }
        val input = target?.draft?.request()
        _searchUiState.update { it.copy(preview = null, previewError = null, previewTarget = input,
            previewEditorSession = target?.editorSession) }
        if (lease == null || input == null || input.city.isBlank()) return
        val control = RequestControl()
        previewControl = control
        _searchUiState.update { it.copy(previewLoading = true) }
        previewJob = viewModelScope.launch {
            fun current() = isActive && previewOwner.accepts(lease) &&
                searchPreviewTarget(_searchUiState.value, savedSearch.state.value) == lease.target
            try {
                delay(350)
                if (!current()) return@launch
                val result = core.preview(input, control)
                if (current()) _searchUiState.update { it.copy(preview = result, previewLoading = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (current()) _searchUiState.update {
                    it.copy(previewLoading = false, previewError = failure.message ?: "Vorschau nicht verfügbar")
                }
            } finally {
                if (isActive) {
                    previewControl = null
                    previewJob = null
                    _searchUiState.update { it.copy(previewLoading = false) }
                }
            }
        }
    }

    internal fun editSearchDraft(change: (SearchDraft) -> SearchDraft) {
        val current = _searchUiState.value
        if (!searchEditable(current, savedSearch.state.value)) return
        val draft = SearchDraft.from(current)
        val next = change(draft)
        if (draft == next) return
        _searchUiState.update { it.applyDraftChange(next.applyTo(it)).copy(defaultStatus = null) }
    }

    internal fun resetSearchDraft() = editSearchDraft { defaultSearchDraft }

    internal fun saveSearchDefault() {
        val renderedDraft = SearchDraft.from(_searchUiState.value)
        if (!searchEditable(_searchUiState.value, savedSearch.state.value) || renderedDraft.city.isBlank()) return
        _searchUiState.update { it.copy(defaultSaving = true, defaultStatus = null) }
        viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    val definition = core.saveDefaultSearch(renderedDraft.request(), renderedDraft.local)
                    defaultSearchDraft = SearchDraft.from(definition.query, definition.local)
                    _searchUiState.update { it.copy(defaultStatus = "Suchstandard gespeichert.") }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                _searchUiState.update {
                    it.copy(defaultStatus = "Suchstandard konnte nicht gespeichert werden: ${failure.message.orEmpty()}")
                }
            } finally {
                _searchUiState.update { it.copy(defaultSaving = false) }
            }
        }
    }

    /** Check swipe admission against live state, not the last Compose frame. */
    internal fun runSwipeAvailability(runId: Long?, mode: AvailabilityMode) {
        val search = _searchUiState.value
        val discovery = _discoverState.value
        if (hasProfileEditor || !c.swipeVisible || search.profileOpen ||
            discovery.busy || discovery.loading || search.loading ||
            discovery.activeRunId != runId || search.response?.searchRunId != runId) return
        runAvailability(mode)
    }

    internal fun runDiscoveryAvailability(mode: AvailabilityMode) {
        val search = _searchUiState.value
        if (hasProfileEditor || !search.defaultReady || search.defaultSaving ||
            !discoveryIdle(_discoverState.value, search)) return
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

    fun refreshSearchDefinitions() {
        savedSearch.refresh()
        refreshFilterCatalog()
    }

    // Searches may persist before delivery fails or is revoked; reconcile local state after drain.
    private fun refreshAfterSourceSearch(invalidateProfileWindow: Boolean = true) {
        if (invalidateProfileWindow && c.swipeVisible) c.invalidateSwipeProfilesLocally()
        c.refreshDiscovery()
        home.refresh()
        refreshFilterCatalog()
    }

    private fun refreshFilterCatalog() {
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            refreshSearchFilters(_searchUiState, { isActive }, core::sourceFilterCatalog, core::frequentFilters)
        }
    }

    private fun startSearch(request: SearchRequest, local: LocalVisibility) {
        if (hasProfileEditor || searchRun != null ||!_searchUiState.value.defaultReady || _searchUiState.value.defaultSaving || _searchUiState.value.loading || savedSearch.state.value.busy || home.state.value.loading || _discoverState.value.busy) return
        c.invalidateSwipeActions(invalidateProfiles = true)
        cancelPreview()
        val control = RequestControl()
        val ticket = ++searchTicket
        searchControl = control
        c.invalidateProfileRequest()
        _searchUiState.update { it.beginRun(ticket) }
        val run = viewModelScope.launch(start = CoroutineStart.LAZY) {
            var acceptedRun = false
            try {
                val result = core.search(request, local, control)
                if (!searchAccepted()) return@launch
                val visibility = _discoverState.value.visibility
                val cards = core.activeSearchCards(result.searchRunId, result.local, visibility)
                if (!searchAccepted()) return@launch
                swipeSession.reset()
                c.discoveryEpoch++
                _discoverState.update {
                    it.copy(cards = swipeSession.queue(cards, it.visibility), localCards = emptyList(), canUndoSwipe = false, gridUndo = null, swipeRestore = null,
                        swipePresentationRevision = it.swipePresentationRevision + 1, nextCursor = null, activeRunId = result.searchRunId,
                        loading = false, loadingMore = false,
                        savedLoadingMore = false, savedRecentLoadingMore = false, error = null)
                }
                _searchUiState.update { it.acceptRun(result, cards) }
                map.refresh()
                acceptedRun = true
            } catch (cancellation: CancellationException) {
                if (searchAccepted()) _searchUiState.update { it.endRun() }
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
                _searchUiState.update { it.copy(loading = false, searchCancelling = false) }
                savedSearch.refresh()
                // Preserve source policy for an accepted replacement run.
                refreshAfterSourceSearch(invalidateProfileWindow = !acceptedRun)
                if (acceptedRun) clearPreview() else schedulePreview()
            }
        }
        searchRun = run
        run.start()
    }

    override fun onCleared() {
        clearPreview()
        invalidateActiveSearch()
        super.onCleared()
    }
}
