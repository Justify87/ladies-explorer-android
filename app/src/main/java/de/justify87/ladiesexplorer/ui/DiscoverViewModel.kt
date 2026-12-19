package de.justify87.ladiesexplorer.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.justify87.ladiesexplorer.LadiesApplication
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

/** Entdecken: Raster, Swipe, Entscheidungen, Einstellungen mit Ergebniswirkung; besitzt die geteilte Pipeline. */
class DiscoverViewModel(app: Application) : AndroidViewModel(app) {
    internal val controller = DiscoveryController(
        (app as LadiesApplication).coreStore, app.homeRepository,
        app.discoveryRepository.also { it.reset() }, viewModelScope,
    )
    private val c = controller
    val discoverState: StateFlow<DiscoverUiState> = c.discoverFlow
    val mapState: StateFlow<MapUiState> = c.map.state
    internal fun cancelRenderedMapResolution() = c.map.cancelRendered()
    internal fun setLocationPreparationActive(active: Boolean) = c.map.setLocationPreparationActive(active)

    private val core = c.core
    private val home = c.home
    private val _discoverState = c.discoverFlow
    private val _searchUiState = c.searchFlow
    private val map get() = c.map
    private val swipeSession get() = c.swipeSession
    private val savedSearch get() = c.savedSearch
    private val hasProfileEditor get() = c.hasProfileEditor

    internal fun setProfileActionSurface(surface: ProfileActionSurface) {
        _discoverState.update { state ->
            if (state.actionSurface == surface) state
            else state.copy(actionSurface = surface,
                gridUndo = if (surface == ProfileActionSurface.GRID) state.gridUndo else null)
        }
    }

    internal fun reconcileSwipeProjection(token: SwipeActionToken) {
        val state = _discoverState.value
        val card = state.cards.firstOrNull() ?: return
        if (!c.swipeVisible || state.busy || state.loading || _searchUiState.value.profileOpen ||
            state.activeRunId != token.runId || state.swipeSessionId != token.session ||
            card.listingId != token.listingId || card.personId != token.ownerId ||
            card.preference == token.preference && card.favorite == token.favorite) return
        c.invalidateSwipeProfilesLocally(token.listingId)
        c.refreshDiscovery()
    }

    internal fun loadMoreDiscovery(cursor: DiscoveryCursor) {
        val state = _discoverState.value
        val search = _searchUiState.value
        if (state.activeRunId != null || search.response != null || state.nextCursor != cursor ||
            state.loadingMore || !discoveryIdle(state, search)) return
        val epoch = c.discoveryEpoch
        _discoverState.update {
            it.copy(loadingMore = true, error = null)
        }
        viewModelScope.launch {
            try {
                val page = core.discoveryCards(cursor = cursor)
                if (epoch == c.discoveryEpoch) {
                    _discoverState.update {
                        val membership = (it.localCards + page.cards).distinctBy { card -> card.personId }
                        val cards = swipeSession.queue(membership, active = false)
                        c.localWindow = maxOf(c.localWindow, membership.size)
                        it.copy(cards = cards, localCards = membership, nextCursor = page.nextCursor, loadingMore = false)
                    }
                    map.refresh()
                }
            } catch (cancellation: CancellationException) {
                if (epoch == c.discoveryEpoch) _discoverState.update { it.copy(loadingMore = false) }
                throw cancellation
            } catch (failure: Exception) {
                if (epoch == c.discoveryEpoch) {
                    _discoverState.update {
                        it.copy(loadingMore = false, error = failure.message ?: "Weitere Profile konnten nicht geladen werden")
                    }
                }
            }
        }
    }

    internal fun refreshRenderedGrid() {
        if (discoveryIdle(_discoverState.value, _searchUiState.value)) c.refreshDiscovery()
    }

    internal fun refreshSwipe(token: SwipeDeckToken) {
        if (!c.admittedDeck(token)) return
        c.invalidateSwipeActions(invalidateProfiles = true)
        c.refreshDiscovery()
    }

    internal fun resetSwipe(token: SwipeDeckToken) {
        if (!c.admittedDeck(token)) return
        swipeSession.reset()
        c.invalidateSwipeActions(invalidateProfiles = true)
        _discoverState.update { it.copy(canUndoSwipe = false, swipeRestore = null,
            swipePresentationRevision = it.swipePresentationRevision + 1) }
        c.refreshDiscovery()
    }

    internal fun setReplayLikes(token: SwipeDeckToken, replay: Boolean) {
        if (!c.admittedDeck(token)) return
        applyReplayLikes(replay)
    }

    internal fun setSettingsReplayLikes(replay: Boolean) {
        if (hasProfileEditor || c.swipeVisible || home.state.value.loading ||
            !discoveryIdle(_discoverState.value, _searchUiState.value)) return
        applyReplayLikes(replay)
    }

    internal fun setSettingsGlobalVisibility(value: GlobalResultVisibility) {
        if (hasProfileEditor || c.swipeVisible || home.state.value.loading ||
            !discoveryIdle(_discoverState.value, _searchUiState.value) ||
            _discoverState.value.globalVisibility == value) return
        c.invalidateSwipeActions(clearMergeNotice = false)
        core.setGlobalResultVisibility(value)
        // Old results must not become actionable under the newly confirmed policy.
        if (_searchUiState.value.response != null) {
            _searchUiState.update { it.copy(activeProjectionPending = true, activeProjectionError = null) }
        }
        _discoverState.update { it.copy(globalVisibility = value) }
        c.refreshDiscovery()
    }

    private fun applyReplayLikes(replay: Boolean) {
        if (swipeSession.replayLikes == replay) return
        c.invalidateSwipeActions()
        swipeSession.replayLikes = replay
        core.setReplayLikes(replay)
        _discoverState.update { it.copy(replayLikes = replay) }
        c.refreshDiscovery()
    }

    internal fun skipCard(token: SwipeCardToken, presentation: SwipePresentation?) {
        val card = c.admittedTraversal(token) ?: return
        val position = presentationForDecision(_discoverState.value.swipeRestore, presentation, token)
        c.invalidateSwipeActions()
        swipeSession.visit(SwipeStep(card.listingId, card.personId, presentation = position))
        _discoverState.update {
            it.copy(cards = swipeSession.queue(discoveryMembership(it, _searchUiState.value), active = it.activeRunId != null),
                canUndoSwipe = true, swipeRestore = null)
        }
        val state = _discoverState.value
        if (state.cards.size < 10) state.nextCursor?.let(::loadMoreDiscovery)
    }

    internal fun undoSwipe(token: SwipeDeckToken) {
        if (!c.admittedDeck(token)) return
        val step = swipeSession.last ?: return
        c.mutateDiscovery("Undo fehlgeschlagen", write = {
            undoSwipeStep(step, core::setSwipePreference, { core.profileIdentity(it).personId }, swipeSession::undo)
        }, afterWrite = {
            // Undo prefers local data; a never-loaded skip may still need a source read.
            _discoverState.update { it.copy(localProfileReloadIds = it.localProfileReloadIds + step.listingId) }
        })
    }

    internal fun consumeSwipePresentation(token: SwipeDeckToken, position: SwipePresentation) {
        val state = _discoverState.value
        val card = state.cardToken() ?: return
        if (!c.swipeVisible || _searchUiState.value.profileOpen || state.deckToken() != token ||
            state.swipeRestore != position || !position.matches(card)) return
        swipeSession.consumePresentation(position)
        _discoverState.update { it.copy(swipeRestore = null) }
    }

    internal fun chooseGridPreference(card: DiscoveryCard, target: Preference) {
        val state = _discoverState.value
        if (hasProfileEditor || !discoveryIdle(state, _searchUiState.value) || card.preference == target) return
        val runId = state.activeRunId
        c.mutateDiscovery("Entscheidung konnte nicht gespeichert werden", write = {
            val before = core.setSwipePreference(card.listingId, card.preference, target)
            _discoverState.update {
                if (it.actionSurface == ProfileActionSurface.GRID && it.activeRunId == runId)
                    it.copy(gridUndo = GridUndoReceipt(runId, card.listingId, card.personId, before, target))
                else it
            }
        }, retainGridUndo = true)
    }

    internal fun undoGridPreference() {
        val receipt = _discoverState.value.gridUndo
        if (receipt == null || hasProfileEditor || !discoveryIdle(_discoverState.value, _searchUiState.value)) return
        c.mutateDiscovery("Undo fehlgeschlagen", write = {
            undoSwipeStep(receipt.step(), core::setSwipePreference, { core.profileIdentity(it).personId }) {
                _discoverState.update { state -> state.copy(gridUndo = null) }
            }
        }, onWriteFailure = {
            _discoverState.update { it.copy(gridUndo = null) }
        }, retainGridUndo = true)
    }

    internal fun openGridProfile(card: DiscoveryCard): Boolean = openDiscoverySwipe(card.listingId, card.personId)

    private fun openDiscoverySwipe(listingId: Long, ownerId: Long): Boolean {
        val state = _discoverState.value
        val search = _searchUiState.value
        if (hasProfileEditor || state.busy || state.loading || search.loading || search.actionBusy ||
            search.profileOpen || savedSearch.state.value.blockingNavigation ||
            state.activeRunId != search.response?.searchRunId) return false
        val membership = discoveryMembership(state, search)
        if (!swipeSession.focus(membership, listingId, ownerId)) return false
        setProfileActionSurface(ProfileActionSurface.NONE)
        c.invalidateSwipeActions()
        _discoverState.update {
            val queue = swipeSession.queue(membership, active = state.activeRunId != null)
            it.copy(cards = queue, swipeRestore = null,
                swipePresentationRevision = it.swipePresentationRevision + 1,
                localProfileReloadIds = it.localProfileReloadIds + swipeReadWindow(queue).map { card -> card.listingId })
        }
        return true
    }

    internal fun openMapProfile(profile: MapProfile): Boolean {
        if (!mapProfileOpenable(map.state.value, _discoverState.value, _searchUiState.value)) return false
        return openDiscoverySwipe(profile.listingId, profile.personId)
    }

    init {
        home.refresh()
        c.refreshDiscovery()
    }

    override fun onCleared() {
        savedSearch.cancelCheck()
        map.cancelResolution()
        super.onCleared()
    }
}
